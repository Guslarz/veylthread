# Veylthread product specification

Veylthread sends pointer and keyboard input from an Android phone to a Linux host on the same local network.

## Components and requirements

| Component | Responsibility and requirements |
| --- | --- |
| Android client | Runs on Android 10 or later. Discovers servers, manages pairing, and translates touchpad gestures and keyboard actions into input commands. On Android 17, the user must grant local network access. |
| Linux server | Authenticates clients and turns their commands into virtual mouse and keyboard events. The kernel must provide `uinput`, and the service account needs write access to `/dev/uinput`. |
| Local network | Carries input over TLS 1.3 on TCP port 47717 by default. Automatic discovery uses DNS-SD through Avahi. Pairing from the server list requires a desktop session that can display the code for the configured user. |

See the [server platform specification](server-platform.md) for packaged installation requirements and supported archive architectures, the [protocol specification](protocol-v1.md) for message formats, and the [installation guide](../user/install.md) for setup.

## Connection and pairing

The Android app discovers servers on the local network and offers a manual connection by hostname or IP address. Users pair a discovered server with a six-digit code shown in a desktop notification. Each code expires after 60 seconds and can authorize one pairing. Manual setup uses the long code printed by the server's command-line tool.

The phone remembers the server's identity and verifies its certificate on later connections. A paired server can be rediscovered at its current address and port and selected without a new code. The app closes its input session when it goes to the background and [reconnects automatically](protocol-v1.md#android-foreground-reconnection) on return to the same activity if it was connected. Tapping **Disconnect** cancels automatic reconnection. The server supports one active input session at a time and releases held buttons on disconnect. See the [discovery and pairing contract](protocol-v1.md#discovery-and-pairing) and the [detailed pairing checks](protocol-v1.md#acceptance-criteria-for-issue-6).

## Input

- **Touchpad** supports relative pointer movement, one-finger left-click, two-finger right-click, vertical two-finger [scrolling](protocol-v1.md#android-touchpad-scrolling), and press-and-hold dragging. Lifting the finger or interrupting the gesture ends a drag. [Touchpad sensitivity](input-settings.md) scales pointer movement during swipes and drags from 50% to 200% and is saved on the phone.
- **Keyboard → Live** sends supported text as the user types with the Android keyboard, including edits during composition. It provides buttons for common keys and one-shot Ctrl, Alt, and Shift modifiers. See [text input](protocol-v1.md#text-input) for the character set and Linux keyboard layout.
- **Keyboard → Manual** provides a QWERTY keyboard with navigation, function, and modifier keys. Users select keys and send them together or save the combination.
- **Keyboard → Shortcuts** lets users run, add, reorder, and remove saved combinations. Shortcut order persists across app restarts. Sending combinations requires server support. See [Android keyboard modes](protocol-v1.md#android-keyboard-modes) for the detailed behavior and checks.

## Persistent state and upgrades

The bundled installer stores the server identity in `/etc/veylthread/server.json` and uses `/var/lib/veylthread` for saved pairing credentials. The app stores pairing information and shortcuts on the phone. Installing an updated server archive preserves the server identity and pairings. Updating the Android app with the same application ID and signing key preserves its local data. Replacing the server certificate invalidates existing pairings.

## Device acceptance checks

Use a Linux desktop with a working notification service and an Android phone on the same local network. The reference setup is a Raspberry Pi 5 running Raspberry Pi OS Desktop and a phone running Android 17.

1. Install the server and APK. Grant local network permission on Android when prompted. Verify that search can be stopped and restarted. Select a server from the list, reject an incorrect or expired code, then request a fresh code and pair. Verify that a second phone cannot reuse the consumed code.
2. Connect from a second paired phone while the first phone controls the desktop. Verify that the server reports a busy session and the first phone retains control. Close the first session and verify that the second phone can connect.
3. Move the pointer, left-click, right-click, scroll up and down, and drag a window. Verify that scrolling neither moves the pointer nor produces a click. Interrupt a drag by switching screens or losing the connection. Reconnect as needed and verify that the left button is released.
4. With the **Polish** layout active on the Linux desktop, type `Zażółć gęślą jaźń! 123` in Live. Test deletion, arrow keys, Tab, Enter, and Ctrl+A. In Manual, send Ctrl+A, save it, and run it from Shortcuts. Add and reorder another shortcut, restart the app, and verify that the list and its order persist.
5. Restart the server and reconnect without a code. Change the server's address or port and verify that discovery can reconnect using the existing pairing. With discovery responses delayed, verify that an endpoint presenting a different certificate does not appear as the saved server. Test **Connect by address** separately with the long code, including rejection of an invalid token.
6. Lock and unlock the phone, then switch to another app and return. Verify that control resumes automatically in both cases. Tap **Disconnect**, repeat, and verify that the app stays disconnected.
7. Change **Touchpad sensitivity** in **Settings**. Verify that the next swipe and drag use the new sensitivity, two-finger scrolling behaves as before, and the setting persists after restarting the app.
8. Install an updated server archive and an APK with the same application ID and signing key. Verify that pairing and shortcuts persist and that pointer and keyboard input still work.
