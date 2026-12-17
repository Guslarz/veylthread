#!/usr/bin/env bash
set -euo pipefail

if (( EUID != 0 )); then
    echo "Run the installer as root." >&2
    exit 1
fi

exec 9>/usr/local/bin/.veylthread-install.lock
flock 9

package_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
if ! getent group veylthread >/dev/null; then
    groupadd --system veylthread
fi
desktop_user=${VEYLTHREAD_DESKTOP_USER:-${SUDO_USER:-}}
if [[ ! $desktop_user =~ ^[a-zA-Z_][a-zA-Z0-9_-]*$ ]] ||
    ! desktop_uid=$(id -u "$desktop_user") || (( desktop_uid == 0 )); then
    echo "Run the installer using sudo from the Pi desktop account, or set VEYLTHREAD_DESKTOP_USER." >&2
    exit 1
fi
if ! command -v avahi-daemon >/dev/null; then
    echo "Install the avahi-daemon package before running the installer." >&2
    exit 1
fi

install -d -m 0755 /etc/systemd/system/veylthread.service.d
printf '[Service]\nUser=%s\n' "$desktop_user" > /etc/systemd/system/veylthread.service.d/desktop-user.conf

install -d -o root -g veylthread -m 0750 /etc/veylthread
install -m 0755 "$package_dir/veylthread-server" /usr/local/bin/veylthread-server
install -m 0644 "$package_dir"/veylthread{.service,-update.service,-update.timer} /etc/systemd/system/
install -m 0644 "$package_dir/70-veylthread.rules" /etc/udev/rules.d/
printf '%s\n' uinput > /etc/modules-load.d/veylthread.conf

if [[ ! -e /etc/veylthread/server.json ]]; then
    /usr/local/bin/veylthread-server init
fi
chown root:veylthread /etc/veylthread/server.json
chmod 0640 /etc/veylthread/server.json
if [[ ! -e /etc/veylthread/listen.conf ]]; then
    printf '%s\n' 'VEYLTHREAD_LISTEN=:47717' > /etc/veylthread/listen.conf
fi

udevadm control --reload
modprobe uinput
udevadm trigger --action=add --subsystem-match=misc --sysname-match=uinput
udevadm settle
systemctl daemon-reload
systemctl enable veylthread.service
systemctl restart veylthread.service
systemctl enable --now veylthread-update.timer
