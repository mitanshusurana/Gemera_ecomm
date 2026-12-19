#!/usr/bin/env bash
# Prepares an Oracle Linux 9 VM for one of the compose stacks in this directory.
# Idempotent: safe to run again. Usage, on the VM, from ~/caratloop:
#   bash deploy/bootstrap.sh core|edge
#
# - Docker Engine + compose plugin (installs if missing)
# - a 4 GB swap file (the free-tier box shows ~500 MB of RAM)
# - firewalld: only ssh, 80 and 443 reach the host; every old published port is closed
# - env files created from the examples with generated secrets where one is blank
set -euo pipefail

role="${1:?usage: bootstrap.sh core|edge}"
[[ "$role" == core || "$role" == edge ]] || { echo "role must be core or edge" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="$(cd "$here/.." && pwd)"
ROOT_DIR="$repo"
stack="$here/$role"

say() { printf '\n== %s\n' "$*"; }
rand() { openssl rand -hex "${1:-32}"; }
# URL-encode a string with Python (always present on Oracle Linux).
urlenc() { python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=""))' "$1"; }
# set_if_blank FILE KEY VALUE: fill KEY only when it is missing or empty.
set_if_blank() {
    local f="$1" k="$2" v="$3"
    if grep -qE "^${k}=.*[^[:space:]]" "$f"; then return; fi
    if grep -qE "^${k}=" "$f"; then
        python3 - "$f" "$k" "$v" <<'PY'
import sys, re
f, k, v = sys.argv[1:]
s = open(f, encoding="utf-8").read()
s = re.sub(rf"(?m)^{re.escape(k)}=.*$", lambda m: f"{k}={v}", s, count=1)
open(f, "w", encoding="utf-8", newline="\n").write(s)
PY
    else
        printf '%s=%s\n' "$k" "$v" >> "$f"
    fi
    echo "   $k: generated"
}

say "Docker"
if ! command -v docker >/dev/null; then
    sudo dnf -y install dnf-plugins-core
    sudo dnf config-manager --add-repo https://download.docker.com/linux/rhel/docker-ce.repo
    sudo dnf -y install docker-ce docker-ce-cli containerd.io docker-compose-plugin
fi
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER" || true
docker compose version >/dev/null 2>&1 || sudo docker compose version
echo "   $(sudo docker --version)"

say "Swap"
# "Some swap exists" is not enough: the edge VM shipped with a 500 MB swap
# file, so the 4 GB one was never created or switched on, and that VM ran on
# 500 MB of swap until November 2026 (it is the one that froze under memory
# pressure in October). Under 2 GB in total, make sure /swapfile exists, is
# on, and comes back after a reboot.
swap_mb=$(free -m | awk '/^Swap:/ {print $2}')
if (( ${swap_mb:-0} < 2000 )); then
    if [[ ! -f /swapfile ]]; then
        sudo fallocate -l 4G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile
    fi
    sudo swapon /swapfile 2>/dev/null || true
    grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi
# Low swappiness keeps the JVM and Node heaps resident and evicts page cache
# first; with the default (60) the store API was swapped out while 250 MB of
# cache sat idle and every request took half a minute.
sudo sysctl -qw vm.swappiness=10 vm.vfs_cache_pressure=200 vm.overcommit_memory=1
printf 'vm.swappiness=10
vm.vfs_cache_pressure=200
vm.overcommit_memory=1
' | sudo tee /etc/sysctl.d/90-caratloop.conf >/dev/null
swapon --show

say "Crash kernel"
# Oracle Linux reserves 448 MB of a 1 GB VM for kdump (crashkernel=...), which is
# why `free` shows ~500 MB. Nothing here needs crash dumps; removing the
# reservation nearly doubles usable memory. Takes effect at the next reboot.
if grep -q "crashkernel=" /proc/cmdline; then
    sudo systemctl disable --now kdump >/dev/null 2>&1 || true
    args="$(sudo grubby --info=DEFAULT | grep -o 'crashkernel=[^ "]*' | head -1)"
    [[ -n "$args" ]] && sudo grubby --update-kernel=ALL --remove-args="$args"
    sudo grubby --update-kernel=ALL --remove-args="crash_kexec_post_notifiers" || true
    echo "   crashkernel reservation removed from the boot arguments: REBOOT to reclaim the memory"
else
    echo "   none reserved"
fi
# dnf-makecache (the hourly package-cache refresh) grew to ~520 MB on the 1 GB
# edge VM, triggered the OOM killer four times in a day and finally froze the
# box (2026-10-10). Nothing here needs a warm package cache.
sudo systemctl disable --now dnf-makecache.timer >/dev/null 2>&1 || true
sudo systemctl mask dnf-makecache.timer dnf-makecache.service >/dev/null 2>&1 || true
# Keep the journal across reboots so a freeze can be diagnosed afterwards.
sudo mkdir -p /var/log/journal && sudo systemctl restart systemd-journald
# Performance Co-Pilot agents (pmcd, pmlogger, pmie) cost ~40 MB and are not used.
sudo systemctl disable --now pmcd pmlogger pmie pmie_farm pmlogger_farm >/dev/null 2>&1 || true

say "Firewall (ssh, 80, 443 only)"
sudo systemctl enable --now firewalld >/dev/null
for p in $(sudo firewall-cmd --list-ports); do sudo firewall-cmd --permanent --remove-port="$p" >/dev/null; done
sudo firewall-cmd --permanent --add-service=http --add-service=https --add-service=ssh >/dev/null
sudo firewall-cmd --reload >/dev/null
echo "   services: $(sudo firewall-cmd --list-services)  ports: $(sudo firewall-cmd --list-ports || true)"

say "Env files in $stack"
cd "$stack"
[[ -f .env ]] || { cp env.example .env; echo "   .env created from example: EDIT THE HOST NAMES"; }
if [[ "$role" == core ]]; then
    [[ -f .env.backend ]] || { cp "$repo/.env.backend.example" .env.backend; echo "   .env.backend created from example"; }
    db="$(rand 24)"
    set_if_blank .env.backend POSTGRES_PASSWORD "$db"
    set_if_blank .env.backend SPRING_DATASOURCE_PASSWORD "$(grep -E '^POSTGRES_PASSWORD=' .env.backend | cut -d= -f2-)"
    set_if_blank .env.backend JWT_SECRET "$(rand 32)"
    set_if_blank .env.backend ADMIN_PASSWORD "$(rand 12)"
    set_if_blank .env.backend ERP_API_KEY "$(rand 32)"
    # Key the scheduled cloud teams send as X-Automation-Key (docs/AUTOMATION.md).
    set_if_blank .env.backend AUTOMATION_API_KEY "$(rand 32)"
    # Values the example ships as placeholders must be replaced by hand.
    if grep -qE '^(POSTGRES_PASSWORD|SPRING_DATASOURCE_PASSWORD|JWT_SECRET|ADMIN_PASSWORD)=CHANGE_ME' .env.backend; then
        python3 - <<'PY'
import re, secrets
f = ".env.backend"; s = open(f, encoding="utf-8").read()
db = secrets.token_hex(24)
s = re.sub(r"(?m)^POSTGRES_PASSWORD=CHANGE_ME.*$", f"POSTGRES_PASSWORD={db}", s)
s = re.sub(r"(?m)^SPRING_DATASOURCE_PASSWORD=CHANGE_ME.*$", f"SPRING_DATASOURCE_PASSWORD={db}", s)
s = re.sub(r"(?m)^JWT_SECRET=CHANGE_ME.*$", f"JWT_SECRET={secrets.token_hex(32)}", s)
s = re.sub(r"(?m)^ADMIN_PASSWORD=CHANGE_ME.*$", f"ADMIN_PASSWORD={secrets.token_hex(12)}", s)
open(f, "w", encoding="utf-8", newline="\n").write(s)
print("   replaced CHANGE_ME placeholders")
PY
    fi
    echo "   still to fill by hand in .env.backend: MAIL_*, R2_*, RAZORPAY_* (optional), CORS/URL hosts, ERP_BASE_URL"
else
    [[ -f .env.frontend ]] || { cp "$repo/.env.frontend.example" .env.frontend; echo "   .env.frontend created from example"; }
    [[ -f .env.erp ]] || { cp "$repo/.env.erp.example" .env.erp; echo "   .env.erp created from example"; }
    pw="$(grep -E '^ERP_POSTGRES_PASSWORD=' .env | cut -d= -f2-)"
    if [[ -z "$pw" ]]; then pw="$(rand 24)"; set_if_blank .env ERP_POSTGRES_PASSWORD "$pw"; fi
    set_if_blank .env ERP_POSTGRES_PASSWORD_URLENC "$(urlenc "$pw")"
    # The ERP compose in the repo root reads these two from .env.erp; keep them in step.
    set_if_blank .env.erp POSTGRES_PASSWORD "$pw"
    set_if_blank .env.erp POSTGRES_PASSWORD_URLENC "$(urlenc "$pw")"
    set_if_blank .env.erp JWT_SECRET "$(rand 32)"
    set_if_blank .env.erp ADMIN_EMAIL "admin@caratloop.com"
    set_if_blank .env.erp ADMIN_PASSWORD "$(rand 12)"
    set_if_blank .env.erp ECOMMERCE_API_KEY "$(rand 32)"
    echo "   still to fill by hand: .env.frontend API_URL/SSR_API_URL/NG_ALLOWED_HOSTS/RAZORPAY_KEY; .env.erp ECOMMERCE_API_KEY must equal ERP_API_KEY on the core VM"
fi
chmod 600 .env .env.* 2>/dev/null || true

say "Nightly backup (02:30 IST, see deploy/backup.sh)"
chmod +x "$here/backup.sh"
command -v rsync >/dev/null || sudo dnf -y -q install rsync >/dev/null 2>&1 || true
# BACKUP_PEER mirrors the dumps to the other VM; set it in ~/caratloop/backup.env
# as  BACKUP_PEER=opc@<other-ip>  and put that host's ~/.ssh/backup_peer.pub into
# this user's authorized_keys there (bootstrap prints the key below).
[[ -f "$HOME/.ssh/backup_peer" ]] || ssh-keygen -q -t ed25519 -N "" -C "caratloop-backup-$(hostname)" -f "$HOME/.ssh/backup_peer"
[[ -f "$ROOT_DIR/backup.env" ]] || printf '# BACKUP_PEER=opc@<other-vm-ip>\n# KEEP_DAYS=14\n' > "$ROOT_DIR/backup.env"
# crond runs on the VM clock (UTC); 21:00 UTC is 02:30 IST. The earlier "30 2" fired at 08:00 IST.
cron_line="0 21 * * * . $ROOT_DIR/backup.env 2>/dev/null; . $ROOT_DIR/alerts.env 2>/dev/null; export BACKUP_PEER KEEP_DAYS BACKUP_PASSPHRASE SMTP_HOST SMTP_PORT SMTP_USER SMTP_PASS SMTP_FROM ALERT_TO; TZ=Asia/Kolkata bash $here/backup.sh >> $ROOT_DIR/backup.cron.log 2>&1"
( crontab -l 2>/dev/null | grep -v 'deploy/backup.sh' || true; echo "$cron_line" ) | crontab -
echo "   cron: $(crontab -l | grep -c 'deploy/backup.sh') entry; mirror key (add to the other VM's authorized_keys):"
echo "   $(cat "$HOME/.ssh/backup_peer.pub")"

say "Health alerts (every 5 min, see deploy/healthwatch.py)"
chmod +x "$here/healthwatch.py" 2>/dev/null || true
# alerts.env: SMTP + recipient. On the core VM it is derived from the store
# API's env once; the edge VM copies it from the core VM over the backup key,
# so both machines can mail an alert about the other.
# backup.env names the other VM (BACKUP_PEER); the cron sources it, so must we.
[[ -f "$ROOT_DIR/backup.env" ]] && . "$ROOT_DIR/backup.env"
if [[ ! -f "$ROOT_DIR/alerts.env" ]]; then
    if [[ "$role" == core && -f "$stack/.env.backend" ]]; then
        python3 - "$stack/.env.backend" "$ROOT_DIR/alerts.env" <<'PY'
import sys, re
src, dst = sys.argv[1:]
kv = {}
# Split on LF only: the live .env.backend had "MAIL_PASSWORD=<CR><password>" and
# universal newlines turned the CR into a line break, so the password read as empty.
for line in open(src, encoding="utf-8", errors="replace", newline="\n"):
    m = re.match(r"\s*([A-Z_]+)\s*=\s*(.*)$", line.replace("\r", "").rstrip("\n"))
    if m: kv[m.group(1)] = m.group(2).strip()
out = {
    "ALERT_TO": kv.get("ADMIN_EMAIL", ""),
    "SMTP_HOST": kv.get("MAIL_HOST", ""), "SMTP_PORT": kv.get("MAIL_PORT", "587"),
    "SMTP_USER": kv.get("MAIL_USERNAME", ""), "SMTP_PASS": kv.get("MAIL_PASSWORD", ""),
    "SMTP_FROM": kv.get("MAIL_FROM", kv.get("MAIL_USERNAME", "")),
    "BACKUP_PASSPHRASE": "",
}
open(dst, "w", encoding="utf-8").write("".join(f"{k}={v}\n" for k, v in out.items()))
PY
        chmod 600 "$ROOT_DIR/alerts.env"
        echo "   alerts.env derived from .env.backend (set BACKUP_PASSPHRASE to e-mail encrypted backup copies)"
    elif [[ -n "${BACKUP_PEER:-}" && -f "$HOME/.ssh/backup_peer" ]]; then
        scp -q -i "$HOME/.ssh/backup_peer" -o BatchMode=yes -o StrictHostKeyChecking=accept-new "$BACKUP_PEER:caratloop/alerts.env" "$ROOT_DIR/alerts.env" \
            && chmod 600 "$ROOT_DIR/alerts.env" && echo "   alerts.env copied from $BACKUP_PEER" \
            || echo "   alerts.env not copied; create it by hand (see deploy/healthwatch.py)"
    else
        echo "   alerts.env missing: create it by hand (see deploy/healthwatch.py)"
    fi
fi
hw_line="*/5 * * * * python3 $here/healthwatch.py >> $ROOT_DIR/healthwatch.cron.log 2>&1"
( crontab -l 2>/dev/null | grep -v 'deploy/healthwatch.py' || true; echo "$hw_line" ) | crontab -
echo "   cron: $(crontab -l | grep -c 'deploy/healthwatch.py') healthwatch entry"

say "Done. Next: edit the env files, then  docker compose pull && docker compose up -d  in $stack"
