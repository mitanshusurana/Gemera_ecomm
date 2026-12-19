#!/usr/bin/env python3
"""Moves hand-added site blocks out of a VM's Caddyfile into sites/local.caddy.

Run on the VM from the stack folder (e.g. ~/caratloop/deploy/core):

    python3 migrate_local_caddy.py Caddyfile sites/local.caddy

Blocks that belong to the stack's own Caddyfile are dropped from the copy: the
global options block, and sites addressed as {$API_HOST} / {$ADMIN_HOST} or by
the host names those variables hold in .env. Everything else (other apps' sites,
snippets, imports) is written to the output file, in order, as it was. Exits 2
without writing when there is nothing to move, a block mixes the stack's host
with another, or the output file already exists. Only the standard library.
"""
import os
import re
import sys

PLACEHOLDER = re.compile(r"\{[^\s{}]+\}")  # {$VAR}, {env.X}, {host} ...


def env_hosts(env_path):
    names = {"API_HOST", "ADMIN_HOST"}
    hosts = set()
    if os.path.exists(env_path):
        for line in open(env_path, encoding="utf-8"):
            key, _, value = line.strip().partition("=")
            if key in names and value.strip():
                hosts.add(value.strip().strip('"').strip("'").lower())
    return hosts


def strip_comment(line):
    # "#" starts a comment at line start or after whitespace (Caddyfile rule).
    m = re.search(r"(^|\s)#", line)
    return line[: m.start()] if m else line


def blocks(text):
    """Top-level units: (address text or None for loose lines, [lines])."""
    out, depth, current, address = [], 0, [], None
    for line in text.splitlines(keepends=True):
        code = PLACEHOLDER.sub("", strip_comment(line))
        opens, closes = code.count("{"), code.count("}")
        if depth == 0:
            if opens > closes:
                address = strip_comment(line).strip()
                address = address[: address.rfind("{")].strip() if address.endswith("{") else address
                current = [line]
                depth = opens - closes
                continue
            out.append((None, [line]))
            continue
        current.append(line)
        depth += opens - closes
        if depth <= 0:
            out.append((address, current))
            depth, current, address = 0, [], None
    if depth != 0:
        raise SystemExit("unbalanced braces in Caddyfile; not touching it")
    return out


def host_of(address):
    a = address.lower()
    a = re.sub(r"^[a-z]+://", "", a)
    return re.sub(r":\d+$", "", a).rstrip("/")


def main():
    src, dst = sys.argv[1], sys.argv[2]
    if os.path.exists(dst):
        print(f"{dst} already exists; not overwriting it", file=sys.stderr)
        return 2
    own = {"{$api_host}", "{$admin_host}"} | env_hosts(os.path.join(os.path.dirname(src) or ".", ".env"))
    # Sites already defined in the sites folder (moved by hand earlier) are
    # not copied again: Caddy refuses a site defined twice.
    present = set()
    sites_dir = os.path.dirname(dst) or "."
    for name in sorted(os.listdir(sites_dir)) if os.path.isdir(sites_dir) else []:
        if not name.endswith(".caddy"):
            continue
        found = []
        for address, _ in blocks(open(os.path.join(sites_dir, name), encoding="utf-8").read()):
            if address:
                found += [host_of(h) for h in re.split(r"[,\s]+", address) if h]
        present.update(found)
        print(f"already in {os.path.join(sites_dir, name)}: {', '.join(found) or '(no sites)'}")
    kept, moved, skipped = [], [], []
    for address, lines in blocks(open(src, encoding="utf-8").read()):
        if address is None:
            text = "".join(lines)
            if text.strip() and not text.strip().startswith("#") and "/etc/caddy/sites/" not in text:
                kept.append(text)
            continue
        if address == "":  # global options
            continue
        hosts = [host_of(h) for h in re.split(r"[,\s]+", address) if h]
        mine = [h in own for h in hosts]
        if all(mine):
            continue
        if any(mine):
            print(f"block '{address}' mixes this stack's host with others; move it by hand", file=sys.stderr)
            return 2
        if all(h in present for h in hosts):
            skipped.append(address)
            continue
        if any(h in present for h in hosts):
            print(f"block '{address}' is partly defined in the sites folder already; merge it by hand", file=sys.stderr)
            return 2
        moved.append(address)
        kept.append("".join(lines))
    if skipped:
        print("already defined in the sites folder, not copied: " + ", ".join(skipped))
    if not moved and not any(k.strip() for k in kept):
        print("nothing left to move")
        return 3
    os.makedirs(os.path.dirname(dst) or ".", exist_ok=True)
    with open(dst, "w", encoding="utf-8", newline="\n") as f:
        f.write("# Moved here from the hand-edited Caddyfile by deploy/migrate_local_caddy.py.\n")
        f.write("\n".join(k.rstrip("\n") + "\n" for k in kept))
    print("moved sites: " + (", ".join(moved) if moved else "(none; other top-level lines only)"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
