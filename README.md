# Veylthread

Veylthread turns an Android phone into a touchpad and keyboard for a Linux computer on the same local network. The server uses Linux `uinput` to create a virtual mouse and keyboard and needs write access to `/dev/uinput`. Prebuilt Linux server packages target ARM64 and ARMv7. The installation guide uses Raspberry Pi OS Desktop as an example.

- [Installation, pairing, and usage](docs/user/install.md)
- [Server platform and packages](docs/spec/server-platform.md)
- [Contributing and publishing releases](CONTRIBUTING.md)
- [First release scope and acceptance criteria](docs/spec/mvp.md)
- [Client–server protocol](docs/spec/protocol-v1.md)

Planned work is tracked in [GitHub Issues](https://github.com/Guslarz/veylthread/issues).
