# First Veylthread release

An Android phone controls a Raspberry Pi desktop on the same IP network. The acceptance test setup uses a Raspberry Pi 5 running Raspberry Pi OS Desktop and a phone running Android 17.

## Behavior

- The user enters an IP address or hostname and a code copied from the Pi. The phone verifies the server's identity and saves the configuration after successful pairing. The server accepts one active session at a time.
- The touchpad moves the pointer. A one-finger tap clicks the left button and a two-finger tap clicks the right button. A two-finger swipe scrolls vertically. Holding one finger down before moving starts a drag that ends when the finger is lifted.
- The keyboard uses the system keyboard with an extra key bar and toggleable modifiers. On the Pi, select the **Polish** layout (XKB `pl`, default variant). Supported text includes printable ASCII, Polish letters, newlines, and tabs. The phone flags unsupported characters.
- Losing the connection, putting the app to sleep, or switching screens during a drag releases held buttons. After a disconnect, **Connect** uses the saved configuration.
- The server runs as a dedicated system user and uses a virtual input device. Installation includes a systemd service, a udev rule, and a script that sets permissions.

## Acceptance criteria

1. Pair the phone with the Pi. Verify that changing the certificate fingerprint or the secret causes the connection to be rejected. A second connection with a valid code reports that the server is busy.
2. Test all gestures on the desktop. Interrupt the connection during a drag and verify that it can be resumed without a stuck button.
3. In a text editor, type `Zażółć gęślą jaźń! 123`, delete one character, and test the arrow keys, Tab, Enter, and Ctrl+A.
4. Restart the server, reconnect the paired phone, and repeat the test. Install a newer APK signed with the same key and verify that pairing persists.
5. Run `verify` for the pull request. After the release is approved, download the APK and the server archive from the same tag and compare their SHA-256 checksums against the release checksum file.

The [v1 protocol](protocol-v1.md) defines the contract between the client and server.
