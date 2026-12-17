# Automatic updates

The desktop application checks the latest published release in `DiumStream-tech/BlockDesigner-Linux`. This page describes the Linux fork updater. Plugin updates are separate and use each plugin's own public GitHub release repository.

## Desktop application updates

- The update check uses `GET https://api.github.com/repos/DiumStream-tech/BlockDesigner-Linux/releases/latest`. The repository must be public and the release must be published (not a draft or pre-release).
- The release tag is the application version, with an optional leading `v`. Only a numerically newer version is offered.
- The release must attach `BlockDesigner-<version>-linux-x64.tar.gz` for x86_64 or `BlockDesigner-<version>-linux-arm64.tar.gz` for ARM64.
- The download is checked against the GitHub asset size and SHA-256 digest when GitHub provides one. The updater rejects archive paths that escape the extraction directory.
- The in-app installer replaces only a writable portable `jpackage` app image. It waits for the application process to exit, stages the new image, swaps it into place, and starts the new launcher. Settings and plugins stay under the user's XDG configuration directory.
- Debian package installations and development runs are not overwritten by the updater; use the package manager or install a new build manually.

See [Publishing a Linux release](../RELEASING-LINUX.md) for the exact build and asset naming required by the updater.

## Plugin updates

Each plugin can independently declare an `updates` GitHub repository in its manifest. BlockDesigner checks the repository's latest published release, downloads the matching `.jar`, verifies its size and checksum when available, validates the plugin id and API level, and installs it. Plugin updates are unrelated to the desktop application's updater target.
