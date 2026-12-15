# Installing Veylthread

You need a phone running Android 10 or later, a Raspberry Pi running Raspberry Pi OS Desktop, and a shared local network. Android 17 will ask for access to nearby devices. The Pi can connect to the router over Ethernet. A guest network with client isolation may block the connection.

## Download the files

Open **Releases** in the Veylthread repository. Download the APK, the appropriate server archive, and `SHA256SUMS` from the same release. On the Pi, `uname -m` typically returns `aarch64` for ARM64 or `armv7l` for ARMv7. For a Raspberry Pi 5 running 64-bit Raspberry Pi OS, select ARM64. In the download directory, run `sha256sum -c --ignore-missing SHA256SUMS` to verify the files.

The same files are available in GitHub Packages. On a computer with ORAS installed, run `oras pull ghcr.io/OWNER/REPOSITORY:TAG` with the owner, the lowercase repository name, and the release tag. Private packages require authentication.

## Raspberry Pi

Replace `VERSION` with the release version without the leading `v`. Replace `arm64` with `armv7` if needed.

```sh
tar -xzf veylthread-server-VERSION-linux-arm64.tar.gz
cd veylthread-server-VERSION-linux-arm64
sudo ./install.sh
hostname -I
sudo veylthread-server pairing-code
```

The pairing code grants remote input access. Transfer it directly to the phone and keep it private. The server listens on TCP port 47717. If the Pi has a firewall, allow connections to that port from the local network. For text entry, select the **Polish** layout with the default variant in the desktop keyboard settings.

## Android

1. Open the APK on your phone. If prompted, allow the app you used to open it, such as Files, to install from that source. If the device installer restricts installation from files, enable USB debugging and use `adb install path/to/app.apk`.
2. In Veylthread, enter the Pi's address from the `hostname -I` output and paste the pairing code. Tap **Connect**. Grant local network permission if prompted.
3. On the **Touchpad** screen, swipe to move the pointer, tap with one or two fingers to click, and swipe with two fingers to scroll. To drag, hold a finger down before moving it.
4. On the **Keyboard** screen, tap the text field. The app sends letters, numbers, basic punctuation, and Polish characters to the active field on the Pi. To send Ctrl+A, for example, select **Ctrl** and type `a`. The modifier clears after a key press or shortcut.
5. When you return to the app, tap **Connect** to resume control. If the Pi's address changed, open **Connection** and enter the new address and the pairing code.

## Updates and troubleshooting

Run the installer from the new server archive. It preserves the server identity in `/etc/veylthread/server.json`. On the phone, open the new APK signed with the same key. The app stores pairing information locally.

If the client reports that it cannot connect, check the address, Android's local network permission, and the service status on the Pi.

```sh
systemctl status veylthread
journalctl -u veylthread -b --no-pager
ls -l /dev/uinput
```

You can change the listening address or port in `/etc/veylthread/listen.conf`. Setting `VEYLTHREAD_LISTEN=192.168.1.25:47717` makes the server listen only on that address and port. Run `sudo systemctl restart veylthread` to apply the change. To replace the pairing code, stop the service, move `/etc/veylthread/server.json` to a private backup location, and run the installer again. Pair the phone with the new code.
