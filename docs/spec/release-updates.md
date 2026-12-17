# Updates from GitHub Releases

[Issue #32](https://github.com/Guslarz/veylthread/issues/32)

Android and the Linux server check the latest stable release of `Guslarz/veylthread` through the public GitHub Releases API over HTTPS. A tag must follow the release workflow's `vMAJOR.MINOR.PATCH` format and be numerically newer than the installed release. Development builds skip automatic updates. Clients select the exact asset for their platform from that release and verify its SHA-256 digest from GitHub before using it. Missing release assets, unavailable metadata and failed downloads can be retried on a subsequent check.

## Android

The app checks when it enters the foreground, at most once per hour per running app instance. **Settings → About** shows the installed version, offers a manual check and shows an install button with the newer version when one is available. Touchpad sensitivity appears in its own **Touchpad** section. The user authorizes Veylthread as an installation source if Android requires it, then starts the download and confirms the update in Android's installer. Android enforces package and signing-key compatibility. The in-place update preserves the app's settings, shortcuts and pairings.

## Linux

The archive installer enables a systemd timer for daily checks. The privileged update service selects the archive for the installed binary's target (ARM64 or ARMv7). It stages only the server executable, validates its reported version and atomically replaces the installed executable. If the running service fails to restart or exits immediately after restart, the updater restores the prior executable and attempts to restart it. An inactive service stays inactive. Configuration, systemd overrides, identity and pairings are preserved. An installation made before the timer shipped needs one manual update using the new archive.

## Acceptance criteria

- Both platforms ignore equal, older, malformed and development versions. Numeric comparison handles transitions such as 0.9.9 to 0.10.0.
- A release with an absent platform asset or invalid digest leaves the installed version intact. A corrupt download fails before installation.
- On Android, open **Settings → About** and verify that it shows the installed version. Tap **Check for updates** and verify that a newer release offers an install button and that the current release reports it is up to date. Confirm installation using an APK signed by the same key and verify the installed version and saved data. Cancel the installer and verify the old app still works.
- On ARM64 and ARMv7, run the packaged installer and start the update service against a newer release. Verify the selected binary, service restart and unchanged configuration and pairings. Verify rollback on restart failure and check the timer's next scheduled run.
