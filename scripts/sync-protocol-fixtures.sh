#!/usr/bin/env bash
# Copies protocol/fixtures from the desktop repository (the owner of the wire protocol) into
# this repository. Run it when the desktop side changes the protocol, then update the Kotlin
# models and tests in the same commit.
#
#   scripts/sync-protocol-fixtures.sh            # desktop repo main
#   scripts/sync-protocol-fixtures.sh v1.2.0     # a tag or commit of the desktop repo
#   DESKTOP_REPO=../SwitchTether scripts/sync-protocol-fixtures.sh   # a local checkout
#   scripts/sync-protocol-fixtures.sh --check    # only report differences (exit 1 if any)
set -euo pipefail

check=false
ref=main
ref_given=false
for a in "$@"; do
  case "$a" in
    --check) check=true ;;
    *) ref="$a"; ref_given=true ;;
  esac
done

root="$(cd "$(dirname "$0")/.." && pwd)"
src="${DESKTOP_REPO:-https://github.com/TIANLI0/SwitchTether.git}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

if [ -d "$src/protocol/fixtures" ] && ! $ref_given; then
  fixtures="$src/protocol/fixtures"
else
  git clone --quiet --filter=blob:none --no-checkout "$src" "$tmp/desktop"
  git -C "$tmp/desktop" sparse-checkout set protocol/fixtures
  git -C "$tmp/desktop" checkout --quiet "$ref"
  fixtures="$tmp/desktop/protocol/fixtures"
fi

if $check; then
  if diff -r "$fixtures" "$root/protocol/fixtures"; then
    echo "protocol/fixtures matches the desktop repository ($ref)."
  else
    echo "protocol/fixtures differs from the desktop repository ($ref): run scripts/sync-protocol-fixtures.sh" >&2
    exit 1
  fi
else
  rm -rf "$root/protocol/fixtures"
  mkdir -p "$root/protocol"
  cp -R "$fixtures" "$root/protocol/fixtures"
  git -C "$root" status --short -- protocol/fixtures
fi
