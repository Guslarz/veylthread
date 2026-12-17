# Installing Veylthread

You need a phone running Android 10 or later and a Linux computer on the same local network. Android 17 will ask for access to nearby devices. The server can connect to the router over Ethernet. A guest network with client isolation may block the connection.

The Linux kernel must provide `uinput`, and the account that runs the server needs write access to `/dev/uinput` to create the virtual mouse and keyboard. The bundled installer requires administrator access, systemd, udev, and `avahi-daemon`. The server uses Avahi over the system D-Bus to advertise itself on the local network. To pair from the server list, sign in to a desktop session that can display notifications for the configured user.

## Download the files

Open **Releases** in the Veylthread repository. Download the APK, the appropriate server archive, and `SHA256SUMS` from the same release. Run `uname -m` on the Linux host and use the matching prebuilt archive.

| `uname -m` | Prebuilt architecture | Archive suffix |
| --- | --- | --- |
| `aarch64` | ARM64 | `linux-arm64.tar.gz` |
| `armv7l` | ARMv7 | `linux-armv7.tar.gz` |

In the download directory, run `sha256sum -c --ignore-missing SHA256SUMS` to verify the files.

The same files are available in GitHub Packages. On a computer with ORAS installed, run `oras pull ghcr.io/OWNER/REPOSITORY:TAG` with the owner, the lowercase repository name, and the release tag. Private packages require authentication.

## Example installation on Raspberry Pi OS Desktop

This example uses a Raspberry Pi 5 running 64-bit Raspberry Pi OS Desktop and the ARM64 archive. Replace `VERSION` with the release version without the leading `v`. If you downloaded the ARMv7 archive, replace `arm64` with `armv7` in both commands.

```sh
tar -xzf veylthread-server-VERSION-linux-arm64.tar.gz
cd veylthread-server-VERSION-linux-arm64
sudo apt install avahi-daemon
sudo ./install.sh
```

Run the installer with `sudo` from the account used on the Linux desktop. Pairing notifications appear in that account's desktop session. If you install from a root shell, set `VEYLTHREAD_DESKTOP_USER` to the desktop account. If the host has a firewall, allow mDNS on UDP port 5353 and connections from the local network to the server's TCP port, which defaults to 47717. For text entry, select the **Polish** layout with the default variant in the desktop keyboard settings.

## Install and pair on Android

1. Open the APK on your phone. If prompted, allow the app you used to open it, such as Files, to install from that source. If the device installer restricts installation from files, enable USB debugging and use `adb install path/to/app.apk`.
2. Open Veylthread and grant local network permission if prompted. Select the server from the list. A notification on the Linux desktop shows a six-digit code. Enter it within one minute and tap **Pair and connect**. If the code expires, tap **Request code**. Each code can authorize one pairing.

The progress bar on the connection screen shows that discovery is running. Tap **Stop search** to stop it or **Find servers** to start again. You can select servers from the list while discovery runs.

### Connect by address

On the phone, tap **Connect by address**. Enter the Linux host's IP address or hostname. If the server uses a different port, include it, for example `192.168.1.25:48000`. On the Linux host, run `sudo veylthread-server pairing-code` to get the long code. If the server uses a custom configuration, pass the same path with `--config`. Enter the code on the phone and tap **Connect**. The code grants remote input access, so transfer it directly to the phone and keep it private.

## Control the desktop

- **Touchpad**. Swipe with one finger to move the pointer. Tap with one finger to left-click or two fingers to right-click. Swipe vertically with two fingers to scroll. To drag, hold one finger down before moving it, then lift it to release.
- **Keyboard → Live**. Type with the Android keyboard in the active field on the Linux desktop. Live supports printable ASCII, Polish letters, tabs, and newlines with the **Polish** desktop keyboard layout. Use the arrow keys, Esc, Tab, Enter, and Backspace buttons on the phone. For Ctrl+A, select **Ctrl** and type `a`. The modifier clears after the key is sent. If you dismiss the Android keyboard, tap **Show keyboard** to reopen it.
- **Keyboard → Manual**. Select keys on the full QWERTY keyboard, then tap **Send** to press them together on the desktop or **Save** to store the combination.
- **Keyboard → Shortcuts**. Tap a saved combination to run it. Use **Add shortcut** to create one and **Move up**, **Move down**, or **Remove** to manage the list. The order is saved on the phone.

Open **Settings → Touchpad** and adjust **Sensitivity** to change how far the pointer moves with each swipe or drag. The default is 100%. The app saves the setting and applies it to the next gesture.

If you lock the phone or switch apps while connected, Veylthread reconnects to the same server when you return. After tapping **Disconnect**, use **Connect** or select the server marked **Paired** to connect again. If automatic reconnection fails, select the paired server to use its current address. For a manually configured server whose address changed, open **Connection → Connect by address**, then enter the new address and the long code again.

## Updates and troubleshooting

On Android, open **Settings → About** to see the installed version. The app checks automatically when you open it. You can also tap **Check for updates**. When the app finds a newer release, tap **Install Veylthread** with the displayed version. If Android asks you to allow installs from Veylthread, grant permission, return to the app and tap **Install Veylthread** again. Confirm the update in Android's installer. Saved pairings and shortcuts carry over.

On Linux, the bundled installer enables a daily update check through `veylthread-update.timer`. It downloads the matching executable from GitHub Releases and restarts the running Veylthread service when a new release is installed. This briefly interrupts remote control. The server identity and saved pairings carry over. To run a check immediately or see its result:

```sh
sudo systemctl start veylthread-update.service
journalctl -u veylthread-update.service -n 30 --no-pager
```

For an older Linux installation, run `sudo ./install.sh` from the new server archive once, using the same desktop account, to activate the timer. Install the new signed APK once on Android to activate its update checks. You can also use those manual steps for later releases.

If **Send** is unavailable in Manual or Shortcuts while connected, update the server to a release that supports key combinations.

Android installs `com.guslarz.veylthread` as a separate app alongside the older `io.veylthread.android` app. Select the server and pair the new app. The same applies to the debug variants, whose package IDs end in `.debug`.

If the server list stays empty while discovery runs, check Android's local network permission and the status of Avahi and Veylthread on the Linux host. A server bound to `127.0.0.1` accepts local connections, including through ADB port forwarding. Automatic discovery needs a listening address and a DNS-SD advertisement on the shared network.

If the code does not appear, sign in to the desktop account used during installation and request another code from the app. That session must provide the `org.freedesktop.Notifications` service. On a Wayland desktop running Labwc, you can use `mako-notifier` if no notification service is running.

```sh
systemctl status avahi-daemon veylthread
journalctl -u veylthread -b --no-pager
ls -l /dev/uinput
```

You can change the listening address or port in `/etc/veylthread/listen.conf`. Setting `VEYLTHREAD_LISTEN=192.168.1.25:47717` makes the server listen only on that address and port. Run `sudo systemctl restart veylthread` to apply the change. To invalidate all pairings, stop the service, move `/etc/veylthread/server.json` to a private backup location, and run the installer again. Pair the phone with the new server identity.
