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

The [v1 protocol](protocol-v1.md) defines the contract between the client and server. The [Keyboard modes specification](protocol-v1.md#android-keyboard-modes) describes the current Keyboard screen behavior and its acceptance criteria.

## Separation of client logic from the UI

After the change from [issue #1](https://github.com/Guslarz/veylthread/issues/1), the acceptance criteria above and the v1 protocol contract still apply. Compose handles rendering, Android events, and forwarding user commands. The session logic, pairing storage, protocol encoding, and input processing can be tested independently of the UI.

The Gradle group is `com.guslarz.veylthread`. Kotlin packages are organized by feature under `com.guslarz.veylthread.android`, and the Go module path is `guslarz.com/veylthread/server`. The release APK uses the ID `com.guslarz.veylthread`, and the debug APK uses `com.guslarz.veylthread.debug`. Moving from an earlier APK with the ID `io.veylthread.android` or `io.veylthread.android.debug` requires pairing again. Updating between versions with the same ID and signing key preserves saved pairing information.

1. In the JVM tests, use test doubles for pairing storage and transport. Verify that invalid data is rejected, the client enters the connected state and saves the address and pairing code only after receiving `ready`, the client can reconnect with saved details, and disconnecting stops the active session.
2. In the JVM tests, pass sample keyboard and touchpad input to the input logic. Verify Polish characters, deletion, and one-shot modifiers. Check command types and ranges for taps, movement, scrolling, and dragging, including button release when a gesture is interrupted.
3. In the JVM tests, verify input message names and fields, UTF-8 encoding, and the 4096-byte limit including the LF. Run the server tests, Android JVM tests, lint, and builds. For device acceptance, use the existing pairing, gesture, keyboard, and reconnection scenarios.
4. Check the package IDs of both APK variants and the launcher activity name in the merged manifests.
