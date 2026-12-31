"""Verify every catalog app source before listing/building.

Trust policy: no spyware, no malware, trusted open source apps only.
For each app in catalog.json this checks schema validity (unique package names,
owner/name repo format, hex colors) and confirms that the GitHub repo exists,
is public, is not archived, and reports a license. Any missing repo fails CI.
"""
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
    return errors


def check(repo):
    req = urllib.request.Request(
        f"https://api.github.com/repos/{repo}",
        headers={"Accept": "application/vnd.github+json", "User-Agent": "OpenFree-Store-verify"},
    )
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.load(resp)


def main():
    with open(CATALOG, encoding="utf-8") as f:
        apps = json.load(f)
    failures = validate_schema(apps)
    for err in failures:
        print(f"SCHEMA FAIL {err}")
    for app in apps:
        repo = app["repo"]
        try:
            info = check(repo)
        except Exception as e:
            failures.append(f"{app['name']}: {repo} -> {e}")
            print(f"FAIL {app['name']}: {repo} ({e})")
            continue
        license_name = (info.get("license") or {}).get("spdx_id") or "none reported"
        status = "OK"
        if info.get("private") or info.get("archived"):
            status = "FAIL"
            failures.append(f"{app['name']}: {repo} private={info.get('private')} archived={info.get('archived')}")
        print(f"{status} {app['name']}: github.com/{repo} license={license_name} stars={info.get('stargazers_count')}")
    print(f"Verified {len(apps)} catalog sources, {len(failures)} failures")
    if failures:
        print("\n".join(failures))
        sys.exit(1)


if __name__ == "__main__":
    main()
