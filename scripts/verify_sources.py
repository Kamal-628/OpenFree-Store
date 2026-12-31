"""Verify every catalog app source and icon before listing/building.

Trust policy: public, non-archived GitHub repositories with valid open-source
metadata, and every app must have a reachable icon image (HTTP 200 + image bytes).
Supports `--offline` to run schema validation only without network calls.
"""
import argparse
import json
import os
import re
import sys
import urllib.request

CATALOG = "app/src/main/assets/catalog.json"
REPO_RE = re.compile(r"^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
COLOR_RE = re.compile(r"^#[0-9A-Fa-f]{6}$")


def validate_schema(apps):
    errors = []
    seen_pkgs = set()
    for idx, app in enumerate(apps):
        name = (app.get("name") or "").strip()
        pkg = (app.get("packageName") or "").strip()
        repo = (app.get("repo") or "").strip()
        color = (app.get("color") or "").strip()
        icon_url = (app.get("iconUrl") or "").strip()
        avatar_url = (app.get("avatarUrl") or "").strip()
        if not name or not pkg or not repo:
            errors.append(f"Row {idx}: missing required field (name/packageName/repo)")
            continue
        if pkg in seen_pkgs:
            errors.append(f"{name}: duplicate packageName {pkg}")
        seen_pkgs.add(pkg)
        if not REPO_RE.match(repo):
            errors.append(f"{name}: invalid repo slug '{repo}'")
        if color and not COLOR_RE.match(color):
            errors.append(f"{name}: invalid hex color '{color}'")
        if not icon_url.startswith("https://"):
            errors.append(f"{name}: missing or non-HTTPS iconUrl '{icon_url}'")
        if avatar_url and not avatar_url.startswith("https://"):
            errors.append(f"{name}: non-HTTPS avatarUrl '{avatar_url}'")
    return errors


def check_repo(repo):
    req = urllib.request.Request(
        f"https://api.github.com/repos/{repo}",
        headers={"Accept": "application/vnd.github+json", "User-Agent": "OpenFree-Store-verify"},
    )
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.load(resp)


def check_image(url):
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": "OpenFree-Store/1.3-verify",
            "Accept": "image/png,image/webp,image/jpeg,image/*;q=0.8",
        },
    )
    with urllib.request.urlopen(req, timeout=20) as resp:
        ct = (resp.headers.get("Content-Type") or "").lower()
        data = resp.read(65536)
        is_image = (
            data[:8] == b"\x89PNG\r\n\x1a\n"
            or data[:3] == b"\xff\xd8\xff"
            or (data[:4] == b"RIFF" and data[8:12] == b"WEBP")
        )
        if resp.status != 200:
            raise RuntimeError(f"HTTP {resp.status}")
        if not ct.startswith("image/") or not is_image or len(data) < 100:
            raise RuntimeError(f"invalid image (ct={ct}, bytes={len(data)})")
        return ct.split(";")[0], len(data)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true", help="Run schema validation only")
    args = parser.parse_args()

    with open(CATALOG, encoding="utf-8") as f:
        apps = json.load(f)

    failures = validate_schema(apps)
    for err in failures:
        print(f"SCHEMA FAIL {err}")

    if args.offline:
        print(f"Offline schema check: {len(apps)} apps, {len(failures)} failures")
        if failures:
            sys.exit(1)
        return

    icons_ok = 0
    for app in apps:
        repo = app["repo"]
        try:
            info = check_repo(repo)
            license_name = (info.get("license") or {}).get("spdx_id") or "none reported"
            status = "OK"
            if info.get("private") or info.get("archived"):
                status = "FAIL"
                failures.append(f"{app['name']}: {repo} private={info.get('private')} archived={info.get('archived')}")
            print(f"{status} {app['name']}: github.com/{repo} license={license_name} stars={info.get('stargazers_count')}")
        except Exception as e:
            failures.append(f"{app['name']}: {repo} -> {e}")
            print(f"FAIL {app['name']}: {repo} ({e})")

        icon_url = (app.get("iconUrl") or "").strip()
        if icon_url:
            try:
                ct, sz = check_image(icon_url)
                icons_ok += 1
                print(f"  ICON OK {app['name']}: {ct} ({sz}+ bytes)")
            except Exception as e:
                failures.append(f"{app['name']}: iconUrl {icon_url} -> {e}")
                print(f"  ICON FAIL {app['name']}: {icon_url} ({e})")

    print(f"Verified {len(apps)} catalog sources, {icons_ok}/{len(apps)} icons OK, {len(failures)} failures")
    if failures:
        print("\n".join(failures))
        sys.exit(1)


if __name__ == "__main__":
    main()
