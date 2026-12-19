#!/usr/bin/env bash
# Pushes this deploy/ tree and the env examples to a VM and (re)starts its stack.
# Run from the repository root on your machine:
#   deploy/deploy.sh core  opc@129.159.18.63 ~/.ssh/core.key
#   deploy/deploy.sh edge  opc@68.233.96.36  ~/.ssh/edge.key
# Add --bootstrap on the first run to prepare the VM (Docker, swap, firewall, env files).
# Existing .env* files on the VM are never overwritten.
set -euo pipefail

role="${1:?usage: deploy.sh core|edge user@host key [--bootstrap]}"
target="${2:?user@host}"
key="${3:?path to ssh key}"
bootstrap="${4:-}"
remote="~/caratloop"
ssh_opts=(-i "$key" -o StrictHostKeyChecking=accept-new -o BatchMode=yes)

echo "== copying deploy tree to $target:$remote"
ssh "${ssh_opts[@]}" "$target" "mkdir -p $remote/deploy/$role"
scp -q "${ssh_opts[@]}" .env.backend.example .env.frontend.example .env.erp.example "$target:$remote/"
scp -q "${ssh_opts[@]}" deploy/bootstrap.sh deploy/backup.sh deploy/healthwatch.py "$target:$remote/deploy/"
[[ "$role" == edge ]] && scp -q "${ssh_opts[@]}" scripts/erp-seed-first-company.sql "$target:$remote/"
# The VM's Caddyfile may carry site blocks added by hand (another app on the
# same box). Never overwrite such a file: keep a copy and stop, so the extra
# blocks can move to deploy/$role/sites/*.caddy, which this script never touches.
remote_sum=$(ssh "${ssh_opts[@]}" "$target" "sha256sum $remote/deploy/$role/Caddyfile 2>/dev/null | cut -d' ' -f1" || true)
local_sum=$(sha256sum "deploy/$role/Caddyfile" | cut -d' ' -f1)
known_sums=$(git log --format=%H -- "deploy/$role/Caddyfile" 2>/dev/null \
    | while read -r c; do git show "$c:deploy/$role/Caddyfile" 2>/dev/null | sha256sum | cut -d' ' -f1; done || true)
if [[ -n "$remote_sum" && "$remote_sum" != "$local_sum" ]] && ! grep -qx "$remote_sum" <<<"$known_sums"; then
    backup="Caddyfile.local-$(date +%Y%m%d%H%M%S)"
    ssh "${ssh_opts[@]}" "$target" "mkdir -p $remote/deploy/$role/sites && cp $remote/deploy/$role/Caddyfile $remote/deploy/$role/$backup"
    echo "!! $target:$remote/deploy/$role/Caddyfile was edited on the VM (saved as $backup)." >&2
    echo "!! Move the extra site blocks into $remote/deploy/$role/sites/<app>.caddy, then delete the" >&2
    echo "!! edited Caddyfile (or replace it with the repository's) and deploy again. Nothing was restarted." >&2
    exit 1
fi
ssh "${ssh_opts[@]}" "$target" "mkdir -p $remote/deploy/$role/sites"
scp -q "${ssh_opts[@]}" "deploy/$role/docker-compose.yml" "deploy/$role/Caddyfile" "deploy/$role/env.example" "$target:$remote/deploy/$role/"

if [[ "$bootstrap" == "--bootstrap" ]]; then
    echo "== bootstrapping ($role)"
    ssh -t "${ssh_opts[@]}" "$target" "bash $remote/deploy/bootstrap.sh $role"
fi

echo "== pulling images and starting the stack"
ssh "${ssh_opts[@]}" "$target" "cd $remote/deploy/$role && sudo docker compose pull -q && sudo docker compose up -d && sudo docker compose ps"
