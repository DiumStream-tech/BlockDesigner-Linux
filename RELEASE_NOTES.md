# BlockDesigner Linux Fork — Release notes

## 1.0.1 — Auto-updater patch

- Fix Linux process launching for updater helper commands by using the JVM `FORK` process launch mechanism.
- Keep the portable app image and user settings in place during the update.
- Reject invalid update archives that do not contain the Linux application launcher.

## 1.0.0 — Initial Linux release

## Linux port status

This fork targets Linux desktop distributions and is not an official release of the original project. The in-app updater checks this fork only.

This repository is an unofficial Linux port of [doolecg/BlockDesigner](https://github.com/doolecg/BlockDesigner), based on upstream BlockDesigner 0.4.28.

## Linux adaptations

- Linux-native LWJGL libraries and JavaFX packaging.
- Linux app image, portable `.tar.gz` archive and Debian package builds.
- XDG-based settings and data directories.
- Linux Minecraft instance discovery and file association support.
- Automatic update checks and portable app-image replacement using releases from this fork.

The updater only replaces a writable portable Linux app image. Debian packages installed through a package manager remain managed by that package manager.

This is a porting work in progress. Consult the repository README and release assets for the current supported build targets and known limitations.
