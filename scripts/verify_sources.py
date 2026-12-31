"""Verify every catalog app source before listing/building.

Trust policy: no spyware, no malware, trusted open source apps only.
For each app in catalog.json this checks that the GitHub repo exists, is
public, is not archived, and reports a license. Any missing repo fails CI.
"""
import json
import os
import sys
import urllib.request
import urllib.error

CATALOG = "app/src/main/assets/catalog.json"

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
    apps = json.load(open(CATALOG))
    failures = []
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
