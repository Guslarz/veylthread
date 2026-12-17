# Server platform and packages

The Veylthread server runs on Linux. It creates a virtual keyboard and mouse through the kernel's `uinput` interface. The server process needs write access to `/dev/uinput` at the default device path. When listening on the local network, the server uses Avahi over the system D-Bus for DNS-SD discovery. Pairing from the server list requires a desktop session that can display notifications for the configured desktop user.

The release workflow builds Linux server archives for ARM64 (`linux-arm64`) and ARMv7 (`linux-armv7`). The bundled installer requires systemd, udev, administrator access, and `avahi-daemon`. Raspberry Pi OS Desktop is the platform used in the installation example.

## Acceptance criteria

1. The README and the installation guide describe a Linux host with `uinput` support and the required device access.
2. The documented prebuilt architectures and archive suffixes match the targets in `scripts/build-server.sh`. The installation guide explains how to identify a matching archive on the server host.
3. The guide states the bundled installer's prerequisites and provides commands for a Raspberry Pi running Raspberry Pi OS Desktop. Pairing, usage, and troubleshooting instructions refer to the Linux host where they apply across distributions.
