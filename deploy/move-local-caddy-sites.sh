#!/usr/bin/env bash
# Runs on the VM, from the stack folder, with the repository's Caddyfile at $1.
# Moves hand-added sites from the VM's Caddyfile into sites/local.caddy, checks
# that Caddy accepts the repository Caddyfile plus that file, and only then
# moves the edited Caddyfile aside (kept as Caddyfile.local-<time>) so the next
# deploy installs the repository's. On any failure nothing is left changed.
set -euo pipefail
repo_caddyfile="$1"
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
[[ -f Caddyfile ]] || { echo "no Caddyfile here; nothing to move"; exit 0; }
mkdir -p sites
rc=0
python3 "$here/migrate_local_caddy.py" Caddyfile sites/local.caddy || rc=$?
# 3: every other site is already in the sites folder; just check and move aside.
[[ $rc == 0 || $rc == 3 ]] || exit "$rc"
if ! sudo docker run --rm --env-file .env \
        -v "$repo_caddyfile:/etc/caddy/Caddyfile:ro" -v "$PWD/sites:/etc/caddy/sites:ro" \
        caddy:2-alpine caddy adapt --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null; then
    [[ $rc == 0 ]] && rm -f sites/local.caddy
    echo "Caddy rejected the result; nothing was changed" >&2
    exit 1
fi
mv Caddyfile "Caddyfile.local-$(date +%Y%m%d%H%M%S)"
echo "checked with Caddy; the edited Caddyfile was moved aside"
