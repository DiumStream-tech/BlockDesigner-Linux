# Getting started on Linux

BlockDesigner is a desktop editor for planning Minecraft builds outside the game. This page covers the Linux packages, first launch, settings and updates.

## Download and install

Get builds from the [BlockDesigner-Linux releases page](https://github.com/DiumStream-tech/BlockDesigner-Linux/releases).

- **Debian / Ubuntu:** install the `.deb` with your package manager. The package creates an application-menu entry and associates `.bdproj` files.
- **Portable:** extract the architecture-matching `.tar.gz` archive and run `BlockDesigner/bin/BlockDesigner`. The archive contains its own Java runtime.

For automatic in-app updates, keep the portable application directory in a location writable by your user. Package-manager installations should be updated through the package manager.

## First launch

Pick the Minecraft version whose textures and models BlockDesigner should use. You can also pick a modded instance from Prism Launcher, CurseForge, Modrinth or the official launcher, so modded blocks and resource packs are loaded too.

The textures come from your own Minecraft installation. Nothing from Minecraft is shipped with the app.

## Settings and plugins

Settings and plugins live under `$XDG_CONFIG_HOME/BlockDesigner`, or `~/.config/BlockDesigner` when `XDG_CONFIG_HOME` is not set. You can back up, restore or reset your settings under **Settings > General > Your settings**.

## Updates

The app checks the latest published release in `DiumStream-tech/BlockDesigner-Linux`. For a writable portable installation, **Install and restart** downloads the matching Linux archive, verifies its size and SHA-256 digest when supplied by GitHub, extracts it and replaces the application folder after the app closes. Settings remain in the XDG configuration directory.

## Next

- [Building like in Minecraft](Building-Like-In-Minecraft)
- [Controls and keybinds](Controls-And-Keybinds)
- [Troubleshooting](Troubleshooting-And-FAQ)
