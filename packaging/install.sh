#!/usr/bin/env bash
set -euo pipefail

if (( EUID != 0 )); then
    echo "Run the installer as root." >&2
    exit 1
fi

package_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
if ! getent group veylthread >/dev/null; then
    groupadd --system veylthread
fi
if ! id -u veylthread >/dev/null 2>&1; then
    useradd --system --gid veylthread --no-create-home --shell /usr/sbin/nologin veylthread
fi

install -d -o root -g veylthread -m 0750 /etc/veylthread
install -m 0755 "$package_dir/veylthread-server" /usr/local/bin/veylthread-server
install -m 0644 "$package_dir/veylthread.service" /etc/systemd/system/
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
