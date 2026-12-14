#!/usr/bin/env bash
set -euo pipefail

tag=${1:-$(git describe --exact-match --tags HEAD)}
semver='^v(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$'
if [[ ! $tag =~ $semver ]]; then
    echo "Expected vMAJOR.MINOR.PATCH with no leading zeroes." >&2
    exit 1
fi
major=${BASH_REMATCH[1]}
minor=${BASH_REMATCH[2]}
patch=${BASH_REMATCH[3]}
code=$((major * 1000000 + minor * 1000 + patch + 1))
if (( code > 2100000000 )); then
    echo "The version exceeds Android's versionCode limit." >&2
    exit 1
fi
printf 'version=%s\nversion_code=%s\n' "${tag#v}" "$code"
