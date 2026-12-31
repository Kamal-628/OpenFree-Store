"""Verify every catalog app source, release APK, and icon before listing/building.

Trust policy: public, non-archived repositories / official signed repositories
(GitHub, F-Droid, IzzyOnDroid, GitLab, Codeberg, or official HTTPS direct APK)
with a valid FOSS license, a downloadable .apk asset, and reachable icon/avatar
images (HTTP 200 + valid image bytes).

Uses batched GitHub GraphQL queries for GitHub-hosted apps when GITHUB_TOKEN is
set, plus parallel verification for non-GitHub channels and images.
Supports `--offline` for schema validation only.
"""
import argparse
import json
import os
import re
import socket
import sys
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed

socket.setdefaulttimeout(20)

CATALOG = "app/src/main/assets/catalog.json"
REPO_RE = re.compile(r"^[A-Za-z0-9._-]+/[A-Za-z0-9._/-]+$")
COLOR_RE = re.compile(r"^#[0-9A-Fa-f]{6}$")
VALID_SOURCES = {"github", "fdroid", "izzyondroid", "gitlab", "codeberg", "direct"}
GRAPHQL_BATCH = 40
IMG_WORKERS = 12


def validate_schema(apps):
    errors = []
    seen_pkgs = set()
    seen_repos = set()
    for idx, app in enumerate(apps):
        name = (app.get("name") or "").strip()
        pkg = (app.get("packageName") or "").strip()
        repo = (app.get("repo") or "").strip()
        color = (app.get("color") or "").strip()
        icon_url = (app.get("iconUrl") or "").strip()
        avatar_url = (app.get("avatarUrl") or "").strip()
        src = (app.get("sourceType") or "github").strip().lower()
        src_url = (app.get("sourceUrl") or "").strip()
        if not name or not pkg or not repo:
            errors.append(f"Row {idx}: missing required field (name/packageName/repo)")
            continue
        if src not in VALID_SOURCES:
            errors.append(f"{name}: invalid sourceType '{src}'")
        if src == "direct" and not src_url.startswith("https://"):
            errors.append(f"{name}: direct source missing HTTPS sourceUrl")
        if pkg.lower() in seen_pkgs:
            errors.append(f"{name}: duplicate packageName {pkg}")
        seen_pkgs.add(pkg.lower())
        if repo.lower() in seen_repos:
            errors.append(f"{name}: duplicate repo {repo}")
        seen_repos.add(repo.lower())
        if not REPO_RE.match(repo):
            errors.append(f"{name}: invalid repo slug '{repo}'")
        if color and not COLOR_RE.match(color):
            errors.append(f"{name}: invalid hex color '{color}'")
        if not icon_url.startswith("https://"):
            errors.append(f"{name}: missing or non-HTTPS iconUrl '{icon_url}'")
        if avatar_url and not avatar_url.startswith("https://"):
            errors.append(f"{name}: non-HTTPS avatarUrl '{avatar_url}'")
    return errors


def http_get_json(url, headers=None, retries=2):
    hdrs = {"User-Agent": "OpenFree-Store/1.4-verify", "Accept": "application/json"}
    if headers:
        hdrs.update(headers)
    last_err = None
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers=hdrs)
            with urllib.request.urlopen(req, timeout=25) as resp:
                return json.load(resp)
        except Exception as e:
            last_err = e
            if attempt < retries:
                import time
                time.sleep(1.5 * (attempt + 1))
    raise last_err


def github_get_json(url):
    hdrs = {"Accept": "application/vnd.github+json"}
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        hdrs["Authorization"] = f"Bearer {token}"
    return http_get_json(url, hdrs)


def check_apk_head(url):
    for attempt in range(2):
        try:
            req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "OpenFree-Store/1.4-verify"})
            with urllib.request.urlopen(req, timeout=20) as resp:
                return resp.status in (200, 301, 302)
        except Exception:
            try:
                req2 = urllib.request.Request(url, headers={"User-Agent": "OpenFree-Store/1.4-verify", "Range": "bytes=0-15"})
                with urllib.request.urlopen(req2, timeout=20) as resp:
                    return resp.status in (200, 206)
            except Exception:
                if attempt == 0:
                    import time
                    time.sleep(1.5)
    return False


def github_graphql_batch(repos, token):
    parts = []
    for idx, repo in enumerate(repos):
        owner, name = repo.split("/", 1)
        o_esc = owner.replace('"', "").replace("\\", "")
        n_esc = name.replace('"', "").replace("\\", "")
        parts.append(
            f'r{idx}: repository(owner: "{o_esc}", name: "{n_esc}") {{ '
            'nameWithOwner isPrivate isArchived stargazerCount '
            'licenseInfo { spdxId } '
            'latestRelease { tagName isDraft isPrerelease '
            'releaseAssets(first: 25) { nodes { name } } } '
            '}'
        )
    query = "query { " + " ".join(parts) + " }"
    payload = json.dumps({"query": query}).encode("utf-8")
    for attempt in range(3):
        req = urllib.request.Request(
            "https://api.github.com/graphql",
            data=payload,
            method="POST",
            headers={
                "Authorization": f"Bearer {token}",
                "Content-Type": "application/json",
                "User-Agent": "OpenFree-Store-verify",
            },
        )
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                parsed = json.load(resp)
            data = parsed.get("data")
            return data if isinstance(data, dict) else {}
        except urllib.error.HTTPError as e:
            if e.code in (403, 429, 500, 502, 503) and attempt < 2:
                import time
                time.sleep(3.0 * (attempt + 1))
                continue
            raise
    return {}


def check_image(url):
    import time
    last_err = None
    for attempt in range(3):
        req = urllib.request.Request(
            url,
            headers={
                "User-Agent": "OpenFree-Store/1.4-verify",
                "Accept": "image/png,image/webp,image/jpeg,image/*;q=0.8",
            },
        )
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                ct = (resp.headers.get("Content-Type") or "").lower()
                data = resp.read(1024)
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
        except urllib.error.HTTPError as e:
            last_err = e
            if e.code in (429, 500, 502, 503) and attempt < 2:
                time.sleep(2.0 * (attempt + 1))
                continue
            raise
        except Exception as e:
            last_err = e
            if attempt < 2:
                time.sleep(1.0)
                continue
            raise
    raise last_err


def check_license_match(expected, actual):
    if actual in {"NOASSERTION", "none", "", expected}:
        return True
    return expected.startswith(actual) or actual.startswith(expected)


def verify_all_graphql(apps, token):
    import time
    repo_map = {}
    repos = [a["repo"] for a in apps]
    for start in range(0, len(repos), GRAPHQL_BATCH):
        batch = repos[start:start + GRAPHQL_BATCH]
        try:
            data = github_graphql_batch(batch, token)
        except Exception as e:
            print(f"WARN GraphQL batch {start}..{start + len(batch)} failed: {e}", file=sys.stderr, flush=True)
            continue
        for idx, repo in enumerate(batch):
            repo_map[repo.lower()] = data.get(f"r{idx}")
        done = min(start + GRAPHQL_BATCH, len(repos))
        if done % 200 == 0 or done == len(repos):
            print(f"  GraphQL {done}/{len(repos)}", flush=True)
        if start + GRAPHQL_BATCH < len(repos):
            time.sleep(0.3)
    return repo_map


def check_app_images(app):
    icon_ok = False
    avatar_ok = False
    icon_err = None
    avatar_err = None
    icon_ct = ""
    icon_url = (app.get("iconUrl") or "").strip()
    if icon_url:
        try:
            icon_ct, _ = check_image(icon_url)
            icon_ok = True
        except Exception as e:
            icon_err = f"{app['name']}: iconUrl {icon_url} -> {e}"
    avatar_url = (app.get("avatarUrl") or "").strip()
    if avatar_url:
        try:
            check_image(avatar_url)
            avatar_ok = True
        except Exception as e:
            avatar_err = f"{app['name']}: avatarUrl {avatar_url} -> {e}"
    else:
        avatar_ok = True
    return app["name"], icon_ok, avatar_ok, icon_ct, icon_err, avatar_err


def verify_non_github_app(app):
    name = app["name"]
    pkg = app["packageName"]
    src = (app.get("sourceType") or "github").lower()
    src_url = (app.get("sourceUrl") or "").strip()
    repo = app["repo"]
    errs = []
    notes = []
    apk_ok = False

    try:
        if src == "fdroid":
            data = http_get_json(f"https://f-droid.org/api/v1/packages/{urllib.parse.quote(pkg)}")
            pkgs = data.get("packages") or []
            if not pkgs:
                errs.append(f"{name}: F-Droid returned 0 packages for {pkg}")
            else:
                vc = pkgs[0].get("versionCode")
                vn = pkgs[0].get("versionName")
                apk_url = f"https://f-droid.org/repo/{pkg}_{vc}.apk"
                if check_apk_head(apk_url):
                    apk_ok = True
                    notes.append(f"src=fdroid ver={vn}({vc})")
                else:
                    errs.append(f"{name}: F-Droid APK unreachable {apk_url}")
        elif src == "izzyondroid":
            data = http_get_json(f"https://apt.izzysoft.de/fdroid/api/v1/packages/{urllib.parse.quote(pkg)}")
            pkgs = data.get("packages") or []
            if not pkgs:
                errs.append(f"{name}: IzzyOnDroid returned 0 packages for {pkg}")
            else:
                vc = pkgs[0].get("versionCode")
                vn = pkgs[0].get("versionName")
                apk_url = f"https://apt.izzysoft.de/fdroid/repo/{pkg}_{vc}.apk"
                if check_apk_head(apk_url):
                    apk_ok = True
                    notes.append(f"src=izzyondroid ver={vn}({vc})")
                else:
                    errs.append(f"{name}: IzzyOnDroid APK unreachable {apk_url}")
        elif src == "gitlab":
            slug = (src_url or repo).replace("https://gitlab.com/", "").strip("/")
            enc = urllib.parse.quote(slug, safe="")
            proj = http_get_json(f"https://gitlab.com/api/v4/projects/{enc}")
            if proj.get("archived"):
                errs.append(f"{name}: GitLab project {slug} is archived")
            rels = http_get_json(f"https://gitlab.com/api/v4/projects/{enc}/releases?per_page=3")
            apks = []
            for rel in rels:
                for l in (rel.get("assets") or {}).get("links") or []:
                    u = l.get("direct_asset_url") or l.get("url") or ""
                    if u.lower().endswith(".apk"):
                        apks.append((rel.get("tag_name"), u))
                        break
                if apks:
                    break
            if not apks:
                errs.append(f"{name}: GitLab {slug} has no .apk release asset")
            elif check_apk_head(apks[0][1]):
                apk_ok = True
                notes.append(f"src=gitlab tag={apks[0][0]}")
            else:
                errs.append(f"{name}: GitLab APK unreachable {apks[0][1]}")
        elif src == "codeberg":
            slug = (src_url or repo).replace("https://codeberg.org/", "").strip("/")
            info = http_get_json(f"https://codeberg.org/api/v1/repos/{slug}")
            if info.get("archived") or info.get("private"):
                errs.append(f"{name}: Codeberg {slug} archived/private")
            rel = http_get_json(f"https://codeberg.org/api/v1/repos/{slug}/releases/latest")
            apks = [a for a in (rel.get("assets") or []) if (a.get("name") or "").lower().endswith(".apk")]
            if not apks:
                errs.append(f"{name}: Codeberg {slug} latest release has no .apk")
            elif check_apk_head(apks[0]["browser_download_url"]):
                apk_ok = True
                notes.append(f"src=codeberg tag={rel.get('tag_name')}")
            else:
                errs.append(f"{name}: Codeberg APK unreachable")
        elif src == "direct":
            if check_apk_head(src_url):
                apk_ok = True
                notes.append("src=direct")
            else:
                errs.append(f"{name}: direct APK unreachable {src_url}")
    except Exception as e:
        errs.append(f"{name}: {src} check failed -> {e}")

    _, icon_ok, avatar_ok, icon_ct, icon_err, avatar_err = check_app_images(app)
    if icon_ct:
        notes.append(f"icon={icon_ct}")
    if icon_err:
        errs.append(icon_err)
    if avatar_err:
        errs.append(avatar_err)
    return name, src, icon_ok, avatar_ok, apk_ok, notes, errs


def verify_app_rest(app):
    src = (app.get("sourceType") or "github").lower()
    if src != "github":
        return verify_non_github_app(app)
    name = app["name"]
    repo = app["repo"]
    errs = []
    notes = []
    apk_ok = False
    try:
        info = github_get_json(f"https://api.github.com/repos/{repo}")
        license_name = (info.get("license") or {}).get("spdx_id") or "none"
        if info.get("private") or info.get("archived"):
            errs.append(f"{name}: {repo} private={info.get('private')} archived={info.get('archived')}")
        expected_lic = (app.get("license") or "").strip()
        if not check_license_match(expected_lic, license_name):
            errs.append(f"{name}: license mismatch catalog={expected_lic} github={license_name}")
        notes.append(f"repo={repo} lic={license_name} stars={info.get('stargazers_count')}")
    except Exception as e:
        errs.append(f"{name}: repo {repo} -> {e}")
    try:
        rel = github_get_json(f"https://api.github.com/repos/{repo}/releases/latest")
        apks = [a["name"] for a in (rel.get("assets") or []) if (a.get("name") or "").lower().endswith(".apk")]
        if not apks:
            errs.append(f"{name}: latest release {rel.get('tag_name')} has no .apk asset")
        else:
            apk_ok = True
            notes.append(f"apk={rel.get('tag_name')}({len(apks)})")
    except Exception as e:
        errs.append(f"{name}: release {repo} -> {e}")
    _, icon_ok, avatar_ok, icon_ct, icon_err, avatar_err = check_app_images(app)
    if icon_ct:
        notes.append(f"icon={icon_ct}")
    if icon_err:
        errs.append(icon_err)
    if avatar_err:
        errs.append(avatar_err)
    return name, src, icon_ok, avatar_ok, apk_ok, notes, errs


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true", help="Run schema validation only")
    args = parser.parse_args()

    with open(CATALOG, encoding="utf-8") as f:
        apps = json.load(f)

    failures = validate_schema(apps)
    for err in failures:
        print(f"SCHEMA FAIL {err}")

    src_totals = Counter((a.get("sourceType") or "github").lower() for a in apps)
    if args.offline:
        print(f"Offline schema check: {len(apps)} apps | sources={dict(src_totals)} | failures={len(failures)}")
        if failures:
            sys.exit(1)
        return

    token = os.environ.get("GITHUB_TOKEN")
    icons_ok = 0
    avatars_ok = 0
    apks_ok = 0
    src_passed = Counter()
    results = []

    gh_apps = [a for a in apps if (a.get("sourceType") or "github").lower() == "github"]
    non_gh_apps = [a for a in apps if (a.get("sourceType") or "github").lower() != "github"]

    if non_gh_apps:
        print(f"Verifying {len(non_gh_apps)} non-GitHub apps...", flush=True)
        gitlab_apps = [a for a in non_gh_apps if (a.get("sourceType") or "").lower() == "gitlab"]
        other_non_gh = [a for a in non_gh_apps if (a.get("sourceType") or "").lower() != "gitlab"]
        if other_non_gh:
            with ThreadPoolExecutor(max_workers=4) as ex:
                futs = [ex.submit(verify_non_github_app, app) for app in other_non_gh]
                for fut in as_completed(futs):
                    results.append(fut.result())
        if gitlab_apps:
            import time
            for idx, app in enumerate(gitlab_apps):
                results.append(verify_non_github_app(app))
                if idx + 1 < len(gitlab_apps):
                    time.sleep(0.8)

    if token:
        print(f"Verifying {len(gh_apps)} GitHub repos via GraphQL...", flush=True)
        repo_map = verify_all_graphql(gh_apps, token)
        unique_urls = {
            u
            for a in gh_apps
            for u in ((a.get("iconUrl") or "").strip(), (a.get("avatarUrl") or "").strip())
            if u
        }
        print(f"Verifying {len(unique_urls)} unique icon/avatar URLs...", flush=True)
        url_status = {}
        with ThreadPoolExecutor(max_workers=IMG_WORKERS) as ex:
            futs = {ex.submit(check_image, u): u for u in unique_urls}
            for fut in as_completed(futs):
                u = futs[fut]
                try:
                    ct, _ = fut.result()
                    url_status[u] = (True, ct, None)
                except Exception as e:
                    url_status[u] = (False, "", str(e))
        img_results = {}
        for app in gh_apps:
            iu = (app.get("iconUrl") or "").strip()
            au = (app.get("avatarUrl") or "").strip()
            iok, ict, ierr_raw = url_status.get(iu, (False, "", "missing iconUrl"))
            ierr = None if iok else f"{app['name']}: iconUrl {iu} -> {ierr_raw}"
            if au:
                aok, _, aerr_raw = url_status.get(au, (False, "", "missing avatarUrl"))
                aerr = None if aok else f"{app['name']}: avatarUrl {au} -> {aerr_raw}"
            else:
                aok, aerr = True, None
            img_results[app["name"]] = (iok, aok, ict, ierr, aerr)

        for app in gh_apps:
            name = app["name"]
            repo = app["repo"]
            errs = []
            notes = []
            apk_ok = False
            info = repo_map.get(repo.lower())
            if not info:
                errs.append(f"{name}: repo {repo} not found or unreachable")
            else:
                license_name = (info.get("licenseInfo") or {}).get("spdxId") or "none"
                if info.get("isPrivate") or info.get("isArchived"):
                    errs.append(f"{name}: {repo} private={info.get('isPrivate')} archived={info.get('isArchived')}")
                expected_lic = (app.get("license") or "").strip()
                if not check_license_match(expected_lic, license_name):
                    errs.append(f"{name}: license mismatch catalog={expected_lic} github={license_name}")
                rel = info.get("latestRelease")
                apks = []
                if rel and not rel.get("isDraft") and not rel.get("isPrerelease"):
                    apks = [
                        n["name"]
                        for n in ((rel.get("releaseAssets") or {}).get("nodes") or [])
                        if (n.get("name") or "").lower().endswith(".apk")
                    ]
                if not apks:
                    tag = rel.get("tagName") if rel else "none"
                    errs.append(f"{name}: latest stable release {tag} has no .apk asset")
                else:
                    apk_ok = True
                    notes.append(f"repo={repo} lic={license_name} stars={info.get('stargazerCount')} apk={rel.get('tagName')}({len(apks)})")
            iok, aok, ict, ierr, aerr = img_results[name]
            if ict:
                notes.append(f"icon={ict}")
            if ierr:
                errs.append(ierr)
            if aerr:
                errs.append(aerr)
            results.append((name, "github", iok, aok, apk_ok, notes, errs))
    else:
        with ThreadPoolExecutor(max_workers=10) as ex:
            futs = [ex.submit(verify_app_rest, app) for app in gh_apps]
            for fut in as_completed(futs):
                results.append(fut.result())

    results.sort(key=lambda r: r[0].lower())
    for name, src, icon_ok, avatar_ok, apk_ok, notes, errs in results:
        if icon_ok:
            icons_ok += 1
        if avatar_ok:
            avatars_ok += 1
        if apk_ok:
            apks_ok += 1
        if not errs:
            src_passed[src] += 1
        if errs:
            print(f"FAIL {name:24s} | " + " ".join(notes))
            for err in errs:
                print(f"     ERROR: {err}")
                failures.append(err)
        elif src != "github" or len(apps) <= 150:
            print(f"OK   {name:24s} | " + " ".join(notes))

    per_src_summary = ", ".join(f"{k}:{src_passed[k]}/{src_totals[k]}" for k in sorted(src_totals))
    print(
        f"Verified {len(apps)} catalog sources ({per_src_summary}) | "
        f"APKs: {apks_ok}/{len(apps)} | Icons: {icons_ok}/{len(apps)} | "
        f"Avatars: {avatars_ok}/{len(apps)} | Failures: {len(failures)}"
    )
    if failures:
        sys.exit(1)


if __name__ == "__main__":
    main()
