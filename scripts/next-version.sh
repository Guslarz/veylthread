#!/usr/bin/env bash
set -euo pipefail

bump=${1:?Choose patch, minor, or major.}
version_script="$(dirname -- "${BASH_SOURCE[0]}")/version.sh"
tags=$(git tag --list 'v*' --sort=-version:refname)
latest=v0.0.0
while IFS= read -r tag; do
    if [[ -n "$tag" ]] && "$version_script" "$tag" >/dev/null 2>&1; then
        latest=$tag
        break
    fi
done <<< "$tags"

IFS=. read -r major minor patch <<< "${latest#v}"
case "$bump" in
    patch) next="v$major.$minor.$((patch + 1))" ;;
    minor) next="v$major.$((minor + 1)).0" ;;
    major) next="v$((major + 1)).0.0" ;;
    *) echo "Choose patch, minor, or major." >&2; exit 1 ;;
esac

"$version_script" "$next" >/dev/null
printf '%s\n' "$next"
