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

## Android

1. Open the APK on your phone. If prompted, allow the app you used to open it, such as Files, to install from that source. If the device installer restricts installation from files, enable USB debugging and use `adb install path/to/app.apk`.
2. Open Veylthread and grant local network permission if prompted. Select the server from the list. A notification on the Linux desktop shows a six-digit code. Enter it within one minute and tap **Pair and connect**. If the code expires, tap **Request code**. Each code can authorize one pairing.
3. On the **Touchpad** screen, swipe to move the pointer, tap with one or two fingers to click, and swipe with two fingers to scroll. To drag, hold a finger down before moving it.
4. On the **Keyboard** screen, choose a mode.
   - **Live** opens the Android keyboard. As you type, characters appear in the active field on the Linux desktop. If you dismiss the keyboard, tap **Show keyboard** to reopen it.
   - **Manual** opens a QWERTY keyboard in landscape. Select keys such as **Ctrl** and **A**, then tap **Send** to press them together on the Linux desktop or **Save** to store the combination.
   - **Shortcuts** lists saved shortcuts. Tap a shortcut to run it. **Add shortcut** opens the keyboard so you can select keys. Use **Move up**, **Move down**, and **Remove** to manage the list.
5. If you lock the phone or switch apps while connected, Veylthread reconnects to the same server when you return. After tapping **Disconnect**, use **Connect** or select the server marked **Paired** to connect again. If automatic reconnection fails, select the paired server to use its current address.

To adjust how far the pointer moves with each swipe or drag, open **Settings** and change **Touchpad sensitivity**. The default is 100%. The app saves the setting automatically and applies it to your next gesture.

The progress bar on the connection screen shows that discovery is running. Tap **Stop search** to stop it or **Find servers** to start again. You can select servers from the list while discovery runs.

To connect manually, tap **Connect by address** and enter the server address. Run `sudo veylthread-server pairing-code` on the Linux host to get the long code for this mode. If the server uses a custom configuration, pass the same path with `--config`. This code grants remote input access. Transfer it directly to the phone and keep it private.

## Updates and troubleshooting

Update the server to send key combinations from **Manual** and **Shortcuts**. Run the installer from the new server archive. It preserves the server identity in `/etc/veylthread/server.json`. On the phone, open the new APK signed with the same key. Pairings are stored on the Linux host in `/var/lib/veylthread` and in the app.

Android installs `com.guslarz.veylthread` as a separate app alongside the older `io.veylthread.android` app. Select the server and pair the new app. The same applies to the debug variants, whose package IDs end in `.debug`.

If the server list stays empty while discovery runs, check Android's local network permission and the status of Avahi and Veylthread on the Linux host. A server bound to `127.0.0.1` accepts local connections, including through ADB port forwarding. Automatic discovery needs a listening address and a DNS-SD advertisement on the shared network.

If the code does not appear, sign in to the desktop account used during installation and request another code from the app. That session must provide the `org.freedesktop.Notifications` service. On a Wayland desktop running Labwc, you can use `mako-notifier` if no notification service is running.

```sh
systemctl status avahi-daemon veylthread
journalctl -u veylthread -b --no-pager
ls -l /dev/uinput
```

You can change the listening address or port in `/etc/veylthread/listen.conf`. Setting `VEYLTHREAD_LISTEN=192.168.1.25:47717` makes the server listen only on that address and port. Run `sudo systemctl restart veylthread` to apply the change. To invalidate all pairings, stop the service, move `/etc/veylthread/server.json` to a private backup location, and run the installer again. Pair the phone with the new server identity.
