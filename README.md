# Veylthread

Veylthread turns an Android phone into a touchpad and keyboard for a Linux computer on the same local network.

- Find servers automatically and pair with a six-digit code shown on the Linux desktop. Reconnect to a paired server even if its network address changes. The app reconnects to the same server when you return after switching apps or locking the phone. Manual connection by address is also available.
- Move the pointer, left- or right-click, scroll vertically with two fingers, and drag from the touchpad. Adjust sensitivity to control how far the pointer moves with each gesture.
- Type with the Android keyboard in **Live**, send key combinations from the full **Manual** keyboard, and save frequently used combinations in **Shortcuts**.

The app requires Android 10 or later. The Linux server uses `uinput` to create a virtual mouse and keyboard. Prebuilt server archives are available for ARM64 and ARMv7. The installation guide walks through setup on Raspberry Pi OS Desktop.

- [Download release files](https://github.com/Guslarz/veylthread/releases)
- [Installation, pairing, and usage](docs/user/install.md)
- [Server platform and packages](docs/spec/server-platform.md)
- [Contributing and publishing releases](CONTRIBUTING.md)
- [System specification](docs/spec/system.md)
- [Client–server protocol](docs/spec/protocol-v1.md)

Planned work is tracked in [GitHub Issues](https://github.com/Guslarz/veylthread/issues).
