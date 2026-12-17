package io.blockdesigner.app.update;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Properties;
import java.util.function.DoubleConsumer;

/** Checks the Linux fork's latest GitHub release and safely replaces a writable portable app image. */
public final class Updater {
    public static final String REPO = "DiumStream-tech/BlockDesigner-Linux";
    public static final String RELEASES_PAGE = "https://github.com/" + REPO + "/releases";
    private static final URI LATEST = URI.create("https://api.github.com/repos/" + REPO + "/releases/latest");
    private static final ObjectMapper JSON = new ObjectMapper();

    public enum Mode { PORTABLE, DEV }

    public record Asset(String name, URI url, long size, String sha256) { }

    public record Release(String version, String name, String notes, URI page, Asset portable) {
        public Asset assetFor(Mode mode) { return mode == Mode.PORTABLE ? portable : null; }
    }

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public static String currentVersion() {
        try (InputStream in = Updater.class.getResourceAsStream("/io/blockdesigner/app/version.properties")) {
            if (in == null) return System.getProperty("jpackage.app-version", "0.0.0");
            Properties p = new Properties();
            p.load(in);
            return p.getProperty("version", "0.0.0").strip();
        } catch (IOException e) {
            return "0.0.0";
        }
    }

    /** The updater only replaces a writable jpackage app image; package-manager installations stay manager-owned. */
    public static Mode mode() {
        Path root = appRoot();
        Path parent = root == null ? null : root.getParent();
        return root != null && parent != null && Files.isDirectory(root) && Files.isWritable(root) && Files.isWritable(parent)
                ? Mode.PORTABLE : Mode.DEV;
    }

    /** Root directory of the jpackage app image (the parent of bin/). */
    public static Path appRoot() {
        String launcher = System.getProperty("jpackage.app-path");
        if (launcher == null || launcher.isBlank()) return null;
        Path path = Path.of(launcher).toAbsolutePath().normalize();
        Path parent = path.getParent();
        if (parent != null && parent.getFileName() != null && parent.getFileName().toString().equals("bin"))
            return parent.getParent();
        return parent;
    }

    /** Launcher inside the current app image. */
    public static Path appLauncher() {
        Path root = appRoot();
        return root == null ? null : root.resolve("bin/BlockDesigner");
    }

    public static String linuxArch() {
        String arch = System.getProperty("os.arch", "").toLowerCase(java.util.Locale.ROOT);
        if (arch.equals("aarch64") || arch.equals("arm64")) return "arm64";
        if (arch.equals("x86_64") || arch.equals("amd64")) return "x64";
        throw new IllegalStateException("Unsupported Linux architecture: " + arch);
    }

    public static int compareVersions(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(i < x.length ? x[i] : 0, i < y.length ? y[i] : 0);
            if (c != 0) return c;
        }
        return 0;
    }

    private static int[] parts(String v) {
        String s = v.strip();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        s = s.split("[-+]", 2)[0];
        String[] bits = s.split("\\.");
        int[] out = new int[bits.length];
        for (int i = 0; i < bits.length; i++) {
            String digits = bits[i].replaceAll("\\D.*", "");
            out[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits);
        }
        return out;
    }

    public Release latest() throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(LATEST)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "BlockDesigner-Linux/" + currentVersion())
                .timeout(Duration.ofSeconds(20)).build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() == 404) throw new IOException("No published Linux releases are available yet.");
        if (res.statusCode() != 200) throw new IOException("GitHub answered " + res.statusCode() + ".");
        return parseRelease(JSON.readTree(res.body()));
    }

    static Release parseRelease(JsonNode n) {
        String tag = n.path("tag_name").asText("");
        String version = tag.replaceFirst("^[vV]", "");
        Asset portable = null;
        String wanted = ("BlockDesigner-" + version + "-linux-" + linuxArch() + ".tar.gz")
                .toLowerCase(java.util.Locale.ROOT);
        for (JsonNode a : n.path("assets")) {
            String name = a.path("name").asText("");
            String download = a.path("browser_download_url").asText("");
            if (!name.toLowerCase(java.util.Locale.ROOT).equals(wanted) || !download.startsWith("https://")) continue;
            String digest = a.path("digest").asText("");
            String sha256 = digest.regionMatches(true, 0, "sha256:", 0, 7) ? digest.substring(7) : null;
            portable = new Asset(name, URI.create(download), a.path("size").asLong(-1), sha256);
            break;
        }
        return new Release(version, n.path("name").asText(tag), n.path("body").asText(""),
                URI.create(n.path("html_url").asText(RELEASES_PAGE)), portable);
    }

    public Path download(Asset asset, Path dir, DoubleConsumer progress) throws IOException, InterruptedException {
        Files.createDirectories(dir);
        Path target = dir.resolve(asset.name());
        Path part = dir.resolve(asset.name() + ".part");
        HttpRequest req = HttpRequest.newBuilder(asset.url()).header("User-Agent", "BlockDesigner-Linux/" + currentVersion()).build();
        HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) throw new IOException("Download failed: GitHub answered " + res.statusCode() + ".");
        long total = asset.size() > 0 ? asset.size() : res.headers().firstValueAsLong("Content-Length").orElse(-1);
        MessageDigest sha = sha256();
        long done = 0;
        try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(part)) {
            byte[] buf = new byte[1 << 16];
            for (int r; (r = in.read(buf)) > 0;) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                out.write(buf, 0, r);
                sha.update(buf, 0, r);
                done += r;
                if (total > 0) progress.accept(Math.min(1, done / (double) total));
            }
        } catch (IOException | InterruptedException e) {
            Files.deleteIfExists(part);
            throw e;
        }
        if (asset.size() > 0 && done != asset.size()) {
            Files.deleteIfExists(part);
            throw new IOException("The download was incomplete (" + done + " of " + asset.size() + " bytes).");
        }
        if (asset.sha256() != null && !asset.sha256().equalsIgnoreCase(HexFormat.of().formatHex(sha.digest()))) {
            Files.deleteIfExists(part);
            throw new IOException("The download checksum does not match the GitHub release. Nothing was installed.");
        }
        return Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is unavailable", e); }
    }

    public static Path workDir() {
        return Path.of(System.getProperty("java.io.tmpdir"), "BlockDesigner-Linux-update");
    }

    public static Path attemptDir() throws IOException {
        return Files.createTempDirectory(Files.createDirectories(workDir()), "attempt-");
    }

    public Path fetchReady(Asset asset, Mode mode) throws IOException, InterruptedException {
        Path dir = attemptDir();
        Path file = download(asset, dir, p -> { });
        if (mode != Mode.PORTABLE) return file;
        Path unpacked = dir.resolve("unpacked");
        unpackTarGz(file, unpacked);
        Files.deleteIfExists(file);
        Path app = unpacked.resolve("BlockDesigner");
        if (!Files.isRegularFile(app.resolve("bin/BlockDesigner")))
            throw new IOException("The Linux archive does not contain BlockDesigner/bin/BlockDesigner.");
        return unpacked;
    }

    /** Extracts a gzip-compressed tar archive after rejecting absolute paths and parent traversal. */
    public static void unpackTarGz(Path archive, Path destination) throws IOException, InterruptedException {
        Files.createDirectories(destination);
        Process list = new ProcessBuilder("tar", "-tzf", archive.toAbsolutePath().toString()).redirectErrorStream(true).start();
        String listing = new String(list.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (list.waitFor() != 0) throw new IOException("Could not inspect the Linux update archive: " + listing.strip());
        Path root = destination.toAbsolutePath().normalize();
        for (String item : listing.split("\\R")) {
            if (item.isBlank()) continue;
            Path entry = Path.of(item);
            if (entry.isAbsolute() || !root.resolve(entry).normalize().startsWith(root))
                throw new IOException("Unsafe path in update archive: " + item);
        }
        // jpackage app images contain relative symlinks (notably under lib/runtime/legal). Allow only links
        // whose resolved target remains inside the extracted app image; reject hard links and device nodes.
        Process verbose = new ProcessBuilder("tar", "-tvzf", archive.toAbsolutePath().toString()).redirectErrorStream(true).start();
        String details = new String(verbose.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (verbose.waitFor() != 0) throw new IOException("Could not validate Linux update archive entries: " + details.strip());
        for (String line : details.split("\\R")) {
            if (line.isBlank()) continue;
            char kind = line.charAt(0);
            if (kind == '-' || kind == 'd') continue;
            if (kind != 'l' || !line.contains(" -> "))
                throw new IOException("Unsupported special entry in Linux update archive: " + line);
            String[] link = line.split(" -> ", 2);
            String[] fields = link[0].trim().split("\\s+");
            String member = fields[fields.length - 1];
            Path memberPath = Path.of(member);
            Path targetPath = Path.of(link[1]);
            Path linkPath = root.resolve(memberPath).normalize();
            Path resolvedTarget = linkPath.getParent().resolve(targetPath).normalize();
            if (targetPath.isAbsolute() || !linkPath.startsWith(root) || !resolvedTarget.startsWith(root))
                throw new IOException("Unsafe symbolic link in Linux update archive: " + line);
        }
        Process extract = new ProcessBuilder("tar", "--no-same-owner", "--no-same-permissions", "-xzf", archive.toAbsolutePath().toString(), "-C", root.toString())
                .redirectErrorStream(true).start();
        String errors = new String(extract.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (extract.waitFor() != 0) throw new IOException("Could not extract the Linux update archive: " + errors.strip());

        // A valid update must contain the jpackage app image and its Linux launcher.
        // An empty or unrelated tar.gz can be syntactically valid, so tar's exit code alone is not enough.
        Path launcher = root.resolve("BlockDesigner/bin/BlockDesigner");
        if (!Files.isRegularFile(launcher)) {
            throw new IOException("The Linux update archive does not contain BlockDesigner/bin/BlockDesigner.");
        }
    }

    public static void launchInstaller(Mode mode, Path downloaded) throws IOException {
        Path root = appRoot();
        if (mode != Mode.PORTABLE || root == null) throw new IOException("This copy is not a writable portable Linux app image.");
        Path newRoot = downloaded.resolve("BlockDesigner").toAbsolutePath().normalize();
        if (!Files.isRegularFile(newRoot.resolve("bin/BlockDesigner")))
            throw new IOException("The downloaded update has no Linux BlockDesigner launcher.");
        Path parent = root.getParent();
        if (parent == null || !Files.isWritable(parent)) throw new IOException("No write permission for the installation folder: " + parent);

        Path helper = Files.createTempFile("blockdesigner-linux-update-", ".sh");
        String script = """
                #!/bin/sh
                set -eu
                pid="$1"; root="$2"; fresh="$3"; work="$4"
                parent=$(dirname "$root")
                base=$(basename "$root")
                stage="$parent/.${base}.update.$$"
                backup="$parent/.${base}.backup.$$"
                while kill -0 "$pid" 2>/dev/null; do sleep 0.25; done
                rm -rf "$stage" "$backup"
                mkdir -p "$stage"
                if ! cp -a "$fresh/." "$stage/"; then
                    rm -rf "$stage"
                    exit 1
                fi
                if ! mv "$root" "$backup"; then
                    rm -rf "$stage"
                    exit 1
                fi
                if mv "$stage" "$root"; then
                    rm -f "$0"
                    nohup "$root/bin/BlockDesigner" >/dev/null 2>&1 &
                    rm -rf "$backup" "$work"
                else
                    mv "$backup" "$root"
                    rm -rf "$stage"
                    exit 1
                fi
                """;
        Files.writeString(helper, script, java.nio.charset.StandardCharsets.UTF_8);
        helper.toFile().setExecutable(true, true);
        new ProcessBuilder("/bin/sh", helper.toString(), Long.toString(ProcessHandle.current().pid()),
                root.toString(), newRoot.toString(), downloaded.getParent().toAbsolutePath().toString())
                .directory(helper.getParent().toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    public static String describe(Exception e) {
        if (e instanceof java.nio.file.FileSystemException f) {
            String why = f.getReason() != null ? f.getReason() : "file system error";
            return "could not write " + f.getFile() + " (" + why + "). Check the folder permissions and try again.";
        }
        String m = e.getMessage();
        return m == null || m.isBlank() ? e.getClass().getSimpleName() : m;
    }
}
