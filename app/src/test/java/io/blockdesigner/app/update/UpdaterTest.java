package io.blockdesigner.app.update;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;
import java.io.OutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UpdaterTest {
    @Test
    void comparesVersionsNumerically() {
        assertThat(Updater.compareVersions("0.4.0", "0.3.0")).isPositive();
        assertThat(Updater.compareVersions("0.10.0", "0.9.9")).isPositive();
        assertThat(Updater.compareVersions("v0.3.0", "0.3.0")).isZero();
        assertThat(Updater.compareVersions("0.3", "0.3.0")).isZero();
        assertThat(Updater.compareVersions("0.3.0-SNAPSHOT", "0.3.0")).isZero();
        assertThat(Updater.compareVersions("0.3.0", "0.3.1")).isNegative();
    }

    @Test
    void picksTheLinuxArchiveForCurrentArchitecture() throws IOException {
        String arch = Updater.linuxArch();
        String payload = """
                {"tag_name":"v0.4.29","name":"BlockDesigner Linux 0.4.29","body":"Linux notes",
                 "html_url":"https://github.com/DiumStream-tech/BlockDesigner-Linux/releases/tag/0.4.29",
                 "assets":[
                  {"name":"BlockDesigner-0.4.29-linux-%s.tar.gz","size":30,"digest":"sha256:cafe",
                   "browser_download_url":"https://example.invalid/linux.tar.gz"}]}
                """.formatted(arch);
        var json = new ObjectMapper().readTree(payload);
        Updater.Release release = Updater.parseRelease(json);
        assertThat(release.version()).isEqualTo("0.4.29");
        assertThat(release.assetFor(Updater.Mode.PORTABLE)).isNotNull();
        assertThat(release.assetFor(Updater.Mode.PORTABLE).name()).endsWith("-linux-" + arch + ".tar.gz");
        assertThat(release.assetFor(Updater.Mode.PORTABLE).sha256()).isEqualTo("cafe");
        assertThat(release.assetFor(Updater.Mode.DEV)).isNull();
    }

    @Test
    void ignoresReleaseAssetsForOtherPlatformsAndArchitectures() throws IOException {
        String otherArch = Updater.linuxArch().equals("x64") ? "arm64" : "x64";
        String payload = """
                {"tag_name":"v0.4.29","assets":[
                  {"name":"BlockDesigner-0.4.29-portable.zip","browser_download_url":"https://example.invalid/windows.zip"},
                  {"name":"BlockDesigner-0.4.29-linux-%s.tar.gz","browser_download_url":"https://example.invalid/other-arch.tar.gz"}]}
                """.formatted(otherArch);
        assertThat(Updater.parseRelease(new ObjectMapper().readTree(payload)).portable()).isNull();
    }

    @Test
    void rejectsAnArchiveWithoutTheAppImage(@TempDir Path dir) throws Exception {
        Path archive = dir.resolve("empty.tar.gz");
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(archive))) { }
        assertThatThrownBy(() -> Updater.unpackTarGz(archive, dir.resolve("out")))
                .isInstanceOf(IOException.class);
    }


    @Test
    void acceptsSafeRelativeSymlinksUsedByJpackage(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("source");
        Path app = source.resolve("BlockDesigner");
        Files.createDirectories(app.resolve("bin"));
        Files.createDirectories(app.resolve("lib/runtime/legal/java.base"));
        Files.createDirectories(app.resolve("lib/runtime/legal/jdk.naming.dns"));
        Files.writeString(app.resolve("bin/BlockDesigner"), "launcher");
        Files.writeString(app.resolve("lib/runtime/legal/java.base/LICENSE"), "license");
        Files.createSymbolicLink(app.resolve("lib/runtime/legal/jdk.naming.dns/LICENSE"),
                Path.of("../java.base/LICENSE"));

        Path archive = dir.resolve("safe.tar.gz");
        Process tar = new ProcessBuilder("tar", "-czf", archive.toString(), "-C", source.toString(), "BlockDesigner")
                .redirectErrorStream(true).start();
        String output = new String(tar.getInputStream().readAllBytes());
        assertThat(tar.waitFor()).as(output).isZero();

        Path destination = dir.resolve("out");
        Updater.unpackTarGz(archive, destination);
        Path link = destination.resolve("BlockDesigner/lib/runtime/legal/jdk.naming.dns/LICENSE");
        assertThat(Files.isSymbolicLink(link)).isTrue();
        assertThat(Files.readString(link)).isEqualTo("license");
    }

    @Test
    void rejectsSymlinksEscapingTheApplicationImage(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("source");
        Path app = source.resolve("BlockDesigner");
        Files.createDirectories(app.resolve("bin"));
        Files.createDirectories(app.resolve("lib"));
        Files.writeString(app.resolve("bin/BlockDesigner"), "launcher");
        Files.createSymbolicLink(app.resolve("lib/outside"), Path.of("../../../../etc/passwd"));

        Path archive = dir.resolve("unsafe.tar.gz");
        Process tar = new ProcessBuilder("tar", "-czf", archive.toString(), "-C", source.toString(), "BlockDesigner")
                .redirectErrorStream(true).start();
        String output = new String(tar.getInputStream().readAllBytes());
        assertThat(tar.waitFor()).as(output).isZero();

        assertThatThrownBy(() -> Updater.unpackTarGz(archive, dir.resolve("out")))
                .isInstanceOf(IOException.class).hasMessageContaining("Unsafe symbolic link");
    }

    @Test
    void currentVersionLooksLikeASemanticVersion() {
        assertThat(Updater.currentVersion()).matches("\\d+\\.\\d+\\.\\d+");
    }
}
