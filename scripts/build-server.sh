#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
version=${1:-dev}
if [[ ! $version =~ ^(dev|[0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
    echo "Expected a version from scripts/version.sh." >&2
    exit 1
fi
mkdir -p "$root/dist"
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT

for arch in arm64 armv7; do
    package="veylthread-server-$version-linux-$arch"
    mkdir "$stage/$package"
    goarch=$arch
    if [[ $arch == armv7 ]]; then goarch=arm; fi
    (
        cd "$root/server"
        CGO_ENABLED=0 GOOS=linux GOARCH=$goarch GOARM=7 go build -trimpath \
            -ldflags "-X main.version=$version" -o "$stage/$package/veylthread-server" .
    )
    install -m 0755 "$root/packaging/install.sh" "$stage/$package/"
    install -m 0644 "$root"/packaging/{veylthread.service,veylthread-update.service,veylthread-update.timer,70-veylthread.rules} "$stage/$package/"
    tar -czf "$root/dist/$package.tar.gz" -C "$stage" "$package"
done
