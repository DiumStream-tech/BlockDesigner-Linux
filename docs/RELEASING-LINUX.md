# Publishing a Linux release

The in-app updater checks the latest **published** GitHub Release in `DiumStream-tech/BlockDesigner-Linux`. It expects a portable Linux app-image archive whose filename matches the application version and CPU architecture exactly.

1. Update `version` in the root `build.gradle.kts` to the new semantic version (for example `0.4.29`).
2. Build on a Linux host with JDK 26: `./build.sh portable`.
3. Confirm the archive exists in `dist/` and contains `BlockDesigner/bin/BlockDesigner`. The expected filename is `BlockDesigner-<version>-linux-x64.tar.gz` on x86_64, or `BlockDesigner-<version>-linux-arm64.tar.gz` on ARM64.
4. Create a GitHub Release in this fork with a matching tag such as `v<version>`, and attach the generated `.tar.gz` file. Publish it as a normal release (not a draft or prerelease) for the `/releases/latest` API endpoint.
5. The updater downloads only the asset matching the running machine's architecture. It checks the advertised file size and, when provided by GitHub, the SHA-256 digest before installing.

The updater replaces only writable portable app images. Debian packages and development runs must be updated manually. User data is stored separately under the XDG config directory and is not removed by the update.

Do not publish an asset with an older or mismatched version in the filename. The release tag is the version presented to the application, and the archive's embedded `version.properties` is generated from the same Gradle version.
