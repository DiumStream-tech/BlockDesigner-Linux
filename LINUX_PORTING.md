# Linux port notes

This repository is an unofficial Linux fork of [doolecg/BlockDesigner](https://github.com/doolecg/BlockDesigner). It keeps the original project attribution and MIT license while maintaining Linux-specific build, runtime, packaging and update adaptations here.

## Linux adaptations

- Java 26 toolchain and Linux-native LWJGL classifiers selected for the host architecture.
- Linux `jpackage` app image, portable `.tar.gz` and Debian `.deb` tasks.
- Linux file association metadata for `.bdproj` projects.
- XDG configuration directory for settings and plugins.
- Linux Minecraft instance discovery and GNOME / GTK theme preference detection.
- A Linux `build.sh` entry point and GitHub Actions workflow for Linux build artifacts.
- Automatic update checks against this fork's latest GitHub release. The updater selects the matching `-linux-x64.tar.gz` or `-linux-arm64.tar.gz` asset, validates download size and GitHub's SHA-256 digest when supplied, validates paths and in-image relative symlinks before extraction, and swaps a writable portable app image after the running process exits.

## Update behavior and limitations

The in-app updater updates only a writable portable app image. A Debian package installed by the package manager remains managed by that package manager and must be updated through it. A development run can check for updates and open the release page, but cannot replace its own source tree.

The upstream updater and packaging are not reused. This fork has a Linux-native self-update flow and Linux-specific packaging.

## Build and verification

Use JDK 26 on Linux:

```bash
./build.sh test
./build.sh portable
./build.sh deb
```

A successful script syntax check is not a substitute for compiling the project or running the tests on the target distribution. Record actual test and packaging results in release notes.
