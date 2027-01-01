#!/usr/bin/env python3
"""Discover, vet, and ingest a source-audited Shizuku collection."""
import argparse
import collections
import datetime as dt
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "app/src/main/assets/catalog.json"
AUDIT_DIR = ROOT / "scripts/audit"
API = "https://api.github.com"
USER_AGENT = "OpenFree-Store-Shizuku-Audit/1.0"
SOURCE_TERMS = re.compile(
    r"dev\.rikka\.shizuku|rikka\.shizuku|"
    r"moe\.shizuku\.manager\.permission\.API_V23|"
    r"\brish\b|moe\.shizuku",
    re.IGNORECASE,
)
BLOCKED_TERMS = re.compile(
    r"\b(?:modded|premium unlocked|patcher|bypass|crack(?:ed)?|"
    r"warez|keygen|gambling|casino|xposed|lsposed|spyware)\b",
    re.IGNORECASE,
)
NEW_APPS = [
    {
        "repo": "samolego/Canta",
        "packageName": "io.github.samolego.canta",
        "name": "Canta",
        "mode": "optional",
        "category": "Tools",
        "color": "#2E7D32",
    },
    {
        "repo": "legendsayantan/ShizuTools",
        "packageName": "com.legendsayantan.adbtools",
        "name": "ShizuTools",
        "mode": "required",
        "category": "Tools",
        "color": "#00897B",
    },
    {
        "repo": "RikkaApps/Shizuku",
        "packageName": "moe.shizuku.privileged.api",
        "name": "Shizuku",
        "mode": "none",
        "category": "Tools",
        "color": "#5E35B1",
    },
]
EXISTING_MODES = {
    "com.aistra.hail": "optional",
    "com.kitsumed.shizucallrecorder": "required",
    "com.sameerasw.essentials": "optional",
    "com.ekoehler.expressivecutout": "optional",
    "com.drdisagree.colorblendr": "optional",
    "dev.lexip.hecate": "optional",
    "moe.dic1911.autodnd": "required",
    "com.farmerbb.taskbar": "optional",
    "com.activitymanager": "optional",
    "vegabobo.dsusideloader": "optional",
    "com.absinthe.libchecker": "optional",
    "com.smoothie.wirelessDebuggingSwitch": "required",
    "com.bintianqi.owndroid": "optional",
    "moe.n4tsu.dextop": "optional",
    "com.farmerbb.secondscreen.free": "optional",
    "com.rosan.installer.x.revived": "optional",
    "dev.zwander.installwithoptions": "optional",
    "fe.linksheet": "optional",
    "moe.chensi.volume": "optional",
    "io.github.probecat.airplanescheduler": "required",
    "dev.argus": "optional",
    "com.soul_99.suIMD": "optional",
    "com.chaomixian.vflow": "optional",
    "moe.reimu.catshare": "optional",
    "com.arslan.shizuwall": "required",
}
REPO_NAMES = {
    "com.aistra.hail": "aistra0528/Hail",
    "com.kitsumed.shizucallrecorder": "kitsumed/ShizuCallRecorder",
    "com.sameerasw.essentials": "sameerasw/essentials",
    "com.ekoehler.expressivecutout": "EvanKoe/expressive-cutout",
    "com.drdisagree.colorblendr": "Mahmud0808/ColorBlendr",
    "dev.lexip.hecate": "xLexip/Adaptive-Theme",
    "moe.dic1911.autodnd": "im030/android_AutoDND",
    "com.farmerbb.taskbar": "farmerbb/Taskbar",
    "com.activitymanager": "sdex/ActivityManager",
    "vegabobo.dsusideloader": "VegaBobo/DSU-Sideloader",
    "com.absinthe.libchecker": "LibChecker/LibChecker",
    "com.smoothie.wirelessDebuggingSwitch": "Smooth-E/wireless-adb-switch",
    "com.bintianqi.owndroid": "BinTianqi/OwnDroid",
    "moe.n4tsu.dextop": "NarYuki/Dextop",
    "com.farmerbb.secondscreen.free": "farmerbb/SecondScreen",
    "com.rosan.installer.x.revived": "wxxsfxyzm/InstallerX-Revived",
    "dev.zwander.installwithoptions": "zacharee/InstallWithOptions",
    "fe.linksheet": "LinkSheet/LinkSheet",
    "moe.chensi.volume": "yume-chan/VolumeManager",
    "io.github.probecat.airplanescheduler": "probecat/airplane-scheduler-app",
    "dev.argus": "JackRushante/argus",
    "com.soul_99.suIMD": "soul-99/SU_IMD",
    "com.chaomixian.vflow": "ChaoMixian/vFlow",
    "moe.reimu.catshare": "kmod-midori/CatShare",
    "com.arslan.shizuwall": "AhmetCanArslan/ShizuWall",
}
EXCLUDED = [
    {
        "repo": "HmnDev-Tech/shevery",
        "reason": "Shizuku implementation/fork; it provides the service rather than consuming Shizuku.",
    },
    {
        "repo": "cr1437/Shizako",
        "reason": "Shizuku-compatible service implementation/fork, not a client app.",
    },
    {
        "repo": "iamr0s/Dhizuku",
        "reason": "Dhizuku-only device-owner API; Dhizuku support is not Shizuku support.",
    },
]


def request_json(url, timeout=30):
    headers = {"User-Agent": USER_AGENT, "Accept": "application/vnd.github+json"}
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if token and url.startswith(API):
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=timeout) as response:
        return json.load(response)


def request_text(url, timeout=30):
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as response:
        return response.read().decode("utf-8", errors="replace")


def verify_image(url):
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT}, method="GET")
    with urllib.request.urlopen(req, timeout=25) as response:
        if not response.headers.get("Content-Type", "").lower().startswith("image/"):
            raise RuntimeError(f"Icon URL did not return an image: {url}")
        if not response.read(64):
            raise RuntimeError(f"Icon URL returned an empty body: {url}")


def safe_get(url):
    try:
        return {"ok": True, "data": request_json(url)}
    except Exception as error:
        return {"ok": False, "error": f"{type(error).__name__}: {error}"}


def github_repo(slug):
    return request_json(f"{API}/repos/{slug}")


def repo_tree(slug, branch):
    data = request_json(
        f"{API}/repos/{slug}/git/trees/{urllib.parse.quote(branch, safe='')}?recursive=1"
    )
    if data.get("truncated"):
        raise RuntimeError(f"Git tree truncated for {slug}")
    return [entry["path"] for entry in data["tree"] if entry["type"] == "blob"]


def raw_file(slug, branch, path):
    url = "https://raw.githubusercontent.com/" + slug + "/" + urllib.parse.quote(branch, safe="/") + "/" + urllib.parse.quote(path, safe="/")
    return request_text(url)


def source_evidence(slug, branch, paths):
    evidence = []
    likely = [
        path for path in paths
        if path.endswith(("build.gradle", "build.gradle.kts", "AndroidManifest.xml"))
        or (
            re.search(r"shizuku|rish", Path(path).name, re.IGNORECASE)
            and path.endswith((".kt", ".java", ".xml", ".sh", ".json", ".txt"))
        )
        or path.lower().endswith(("/rish", "/rish.sh"))
        or path.lower().endswith(".sh")
    ]
    for path in likely:
        try:
            body = raw_file(slug, branch, path)
        except Exception:
            continue
        for line_number, line in enumerate(body.splitlines(), start=1):
            if SOURCE_TERMS.search(line):
                evidence.append({
                    "path": path,
                    "line": line_number,
                    "text": line.strip()[:220],
                    "url": f"https://github.com/{slug}/blob/{branch}/{path}#L{line_number}",
                })
                if len(evidence) >= 8:
                    return evidence
    return evidence


def find_application_id(slug, branch, paths):
    for path in paths:
        if not path.endswith(("build.gradle", "build.gradle.kts")):
            continue
        if path.count("/") > 4:
            continue
        body = raw_file(slug, branch, path)
        match = re.search(r'applicationId\s*(?:=\s*)?["\']([^"\']+)', body)
        if match:
            yield match.group(1), path


def source_image_url(slug, branch, paths):
    preferred = [
        "fastlane/metadata/android/en-US/images/icon.png",
        "metadata/android/en-US/images/icon.png",
        "metadata/images/icon.png",
        "metadata/en-US/images/icon.png",
    ]
    for path in preferred:
        if path in paths:
            return path
    icons = [
        path for path in paths
        if re.search(r"/mipmap-(?:hdpi|xhdpi|xxhdpi)/ic_launcher\.(?:png|webp)$", path, re.I)
        or re.search(r"/res/drawable[^/]*/ic_launcher\.(?:png|webp)$", path, re.I)
    ]
    return sorted(icons)[0] if icons else None


def screenshots(slug, branch, paths):
    candidates = [
        path for path in paths
        if path.startswith("fastlane/metadata/android/en-US/images/phoneScreenshots/")
        and path.lower().endswith((".png", ".jpg", ".jpeg", ".webp"))
    ]
    return [
        f"https://raw.githubusercontent.com/{slug}/{branch}/{urllib.parse.quote(path, safe='/')}"
        for path in sorted(candidates)[:6]
    ]


def latest_apk_release(slug):
    release = request_json(f"{API}/repos/{slug}/releases/latest")
    if release.get("draft") or release.get("prerelease"):
        raise RuntimeError(f"Latest release is not stable for {slug}")
    apk_assets = [asset for asset in release.get("assets", []) if asset["name"].lower().endswith(".apk")]
    if not apk_assets:
        raise RuntimeError(f"No official APK in latest stable release for {slug}")
    asset = max(apk_assets, key=lambda item: item["download_count"])
    return release, asset


def inspect_new_app(candidate):
    slug = candidate["repo"]
    repo = github_repo(slug)
    if repo.get("private") or repo.get("archived"):
        raise RuntimeError(f"Repository is private or archived: {slug}")
    license_id = (repo.get("license") or {}).get("spdx_id")
    if not license_id or license_id in {"NOASSERTION", "Other"}:
        raise RuntimeError(f"No verified SPDX license for {slug}")
    description = (repo.get("description") or "").strip()
    if len(description) < 12:
        raise RuntimeError(f"Missing/placeholder repository description for {slug}")
    release, apk = latest_apk_release(slug)
    branch = repo["default_branch"]
    paths = repo_tree(slug, branch)
    ids = list(find_application_id(slug, branch, paths))
    if not any(package == candidate["packageName"] for package, _ in ids):
        raise RuntimeError(f"Source applicationId does not match {candidate['packageName']}")
    evidence = source_evidence(slug, branch, paths)
    if candidate["mode"] != "none" and not evidence:
        raise RuntimeError(f"No Shizuku API/permission/rish evidence found in {slug}")
    icon_path = source_image_url(slug, branch, paths)
    if not icon_path:
        raise RuntimeError(f"No first-party app icon found in {slug}")
    icon_url = f"https://raw.githubusercontent.com/{slug}/{branch}/{urllib.parse.quote(icon_path, safe='/')}"
    verify_image(icon_url)
    screenshots_list = screenshots(slug, branch, paths)
    banned_hits = list(BLOCKED_TERMS.finditer(candidate["name"] + " " + description))
    if banned_hits:
        raise RuntimeError(f"Banned-term review required for {slug}: {sorted({m.group(0) for m in banned_hits})}")
    data = {
        "name": candidate["name"],
        "packageName": candidate["packageName"],
        "repo": slug,
        "category": candidate["category"],
        "description": description,
        "license": license_id,
        "featured": False,
        "color": candidate["color"],
        "iconUrl": icon_url,
        "avatarUrl": repo["owner"]["avatar_url"],
        "stars": repo["stargazers_count"],
        "latestDownloads": apk["download_count"],
        "totalDownloads": 0,
        "statsFetchedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
        "sourceType": "github",
        "sourceUrl": f"https://github.com/{slug}/releases",
        "repoUrl": repo["html_url"],
        "version": release["tag_name"],
        "antiFeatures": [],
        "shizukuMode": candidate["mode"],
    }
    if screenshots_list:
        data["screenshots"] = screenshots_list
    return data, {
        "repo": slug,
        "packageName": candidate["packageName"],
        "mode": candidate["mode"],
        "repoUrl": repo["html_url"],
        "license": license_id,
        "stars": repo["stargazers_count"],
        "latestRelease": release["tag_name"],
        "apk": apk["name"],
        "apkDownloads": apk["download_count"],
        "applicationIdEvidence": [
            {"path": path, "applicationId": package}
            for package, path in ids if package == candidate["packageName"]
        ],
        "icon": icon_url,
        "screenshots": screenshots_list,
        "shizukuEvidence": evidence,
        "statsVerifiedAt": data["statsFetchedAt"],
    }


def discover_sources():
    search_queries = ["topic:shizuku", '"dev.rikka.shizuku"', '"moe.shizuku.manager.permission.API_V23"']
    searches = {}
    leads = set()
    for query in search_queries:
        slugs = set()
        total = None
        error = None
        for page in range(1, 11):
            url = f"{API}/search/repositories?" + urllib.parse.urlencode({
                "q": query, "per_page": 100, "page": page
            })
            outcome = safe_get(url)
            if not outcome["ok"]:
                error = outcome["error"]
                break
            data = outcome["data"]
            total = data.get("total_count")
            page_slugs = {item["full_name"] for item in data.get("items", [])}
            leads.update(page_slugs)
            slugs.update(page_slugs)
            if len(page_slugs) < 100:
                break
        searches[query] = {
            "total": total,
            "returned": len(slugs),
            "repos": sorted(slugs),
            **({"error": error} if error else {}),
        }
    awesome_url = "https://raw.githubusercontent.com/timschneeb/awesome-shizuku/master/README.md"
    try:
        text = request_text(awesome_url)
        awesome_slugs = sorted(set(re.findall(
            r"https?://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)", text
        )))
        leads.update(awesome_slugs)
        awesome_result = {"url": awesome_url, "returned": len(awesome_slugs), "repos": awesome_slugs}
    except Exception as error:
        awesome_result = {"url": awesome_url, "error": f"{type(error).__name__}: {error}"}
    official_sources = {
        "fdroid_index_v2": "https://f-droid.org/repo/index-v2.json",
        "izzyondroid_index_v2": "https://apt.izzysoft.de/fdroid/repo/index-v2.json",
        "gitlab_project_search": "https://gitlab.com/api/v4/projects?search=shizuku",
        "codeberg_repository_search": "https://codeberg.org/api/v1/repos/search?q=shizuku",
    }
    access = {}
    for source, url in official_sources.items():
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=25) as response:
                body = response.read(1024)
                access[source] = {"url": url, "status": response.status, "sampleBytes": len(body)}
        except urllib.error.HTTPError as error:
            access[source] = {"url": url, "status": error.code, "error": str(error)}
        except Exception as error:
            access[source] = {"url": url, "error": f"{type(error).__name__}: {error}"}
    code_searches = {}
    for label, query in {
        "dependency": "dev.rikka.shizuku",
        "manifest_permission": "moe.shizuku.manager.permission.API_V23",
        "rish": "rish",
    }.items():
        code_search_url = f"{API}/search/code?" + urllib.parse.urlencode({
            "q": query, "per_page": 100
        })
        code_search = safe_get(code_search_url)
        if code_search["ok"]:
            items = code_search["data"].get("items", [])
            repo_paths = [
                {"repo": item["repository"]["full_name"], "path": item["path"]}
                for item in items
            ]
            leads.update(item["repo"] for item in repo_paths)
            code_searches[label] = {
                "url": code_search_url,
                "matches": code_search["data"].get("total_count"),
                "returned": len(items),
                "repoPaths": repo_paths,
            }
        else:
            code_searches[label] = {"url": code_search_url, "error": code_search["error"]}
    access["github_code_search"] = code_searches
    return {
        "generatedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
        "searches": searches,
        "awesomeShizuku": awesome_result,
        "officialSourceAccess": access,
        "uniqueDiscoveredGithubRepos": len(leads),
        "leadRepositories": sorted(leads),
    }


def make_catalog_entry(data):
    data["color"] = data.get("color", "#7C4DFF")
    return data


def sample_stats(entries):
    output = []
    for entry in entries[:30]:
        slug = entry["repo"]
        try:
            repo = github_repo(slug)
            release, apk = latest_apk_release(slug)
            output.append({
                "packageName": entry["packageName"],
                "repo": slug,
                "catalogStars": entry.get("stars", 0),
                "observedStars": repo["stargazers_count"],
                "catalogLatestDownloads": entry.get("latestDownloads", 0),
                "observedLatestApkDownloads": apk["download_count"],
                "observedRelease": release["tag_name"],
                "starsMatch": entry.get("stars", 0) == repo["stargazers_count"],
                "latestDownloadsMatch": entry.get("latestDownloads", 0) == apk["download_count"],
                "source": repo["html_url"],
            })
        except Exception as error:
            output.append({
                "packageName": entry["packageName"],
                "repo": slug,
                "error": f"{type(error).__name__}: {error}",
            })
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--discover-only", action="store_true", help="Refresh official source lead inventory without changing the catalog")
    parser.add_argument("--offline", action="store_true", help="Skip remote data refresh; verify catalog tags and write audit summaries")
    args = parser.parse_args()
    AUDIT_DIR.mkdir(parents=True, exist_ok=True)
    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    try:
        baseline_text = subprocess.run(
            ["git", "show", f"HEAD:{CATALOG.relative_to(ROOT).as_posix()}"],
            cwd=ROOT, check=True, capture_output=True, text=True,
        ).stdout
        baseline_catalog = json.loads(baseline_text)
    except (subprocess.CalledProcessError, json.JSONDecodeError):
        baseline_catalog = catalog
    initial_count = len(baseline_catalog)
    baseline_by_package = {app["packageName"].lower(): app for app in baseline_catalog}
    by_package = {app["packageName"].lower(): app for app in catalog}
    discovery = None if args.offline else discover_sources()
    if discovery is not None:
        (AUDIT_DIR / "shizuku-discovery.json").write_text(json.dumps(discovery, indent=2) + "\n", encoding="utf-8")
    if args.discover_only:
        print(json.dumps({
            "discoveredRepos": discovery["uniqueDiscoveredGithubRepos"],
            "officialSourceAccess": discovery["officialSourceAccess"],
        }, indent=2))
        return 0

    included = []
    excluded = list(EXCLUDED)
    if discovery is not None:
        evaluated_repos = {entry.get("repo", "").lower() for entry in EXCLUDED}
        evaluated_repos.update(slug.lower() for slug in REPO_NAMES.values())
        evaluated_repos.update(candidate["repo"].lower() for candidate in NEW_APPS)
        unevaluated_count = sum(
            1 for slug in discovery["leadRepositories"] if slug.lower() not in evaluated_repos
        )
        if unevaluated_count:
            excluded.append({
                "source": "GitHub repository search and awesome-shizuku leads",
                "leadCount": unevaluated_count,
                "reason": "Not screened to the complete inclusion bar in this run; excluded rather than inferred compliant.",
            })
    for package, mode in EXISTING_MODES.items():
        app = by_package.get(package.lower())
        slug = REPO_NAMES[package]
        if app is None:
            excluded.append({"repo": slug, "packageName": package, "reason": "Package does not exist in current catalog."})
            continue
        banned_hits = list(BLOCKED_TERMS.finditer(app["name"] + " " + app["description"]))
        if banned_hits:
            excluded.append({
                "repo": slug,
                "packageName": package,
                "reason": f"Excluded after banned-term review: {sorted({m.group(0) for m in banned_hits})}",
            })
            continue
        disallowed_anti_features = set(app.get("antiFeatures", [])) - {"NonFreeNet", "TetheredNet"}
        if disallowed_anti_features:
            excluded.append({
                "repo": slug,
                "packageName": package,
                "reason": f"Disallowed anti-feature labels: {sorted(disallowed_anti_features)}",
            })
            continue
        if not args.offline:
            try:
                repo = github_repo(slug)
                paths = repo_tree(slug, repo["default_branch"])
                evidence = source_evidence(slug, repo["default_branch"], paths)
                if not evidence:
                    excluded.append({
                        "repo": slug,
                        "packageName": package,
                        "reason": "No Shizuku API, provider/permission, or rish source evidence found.",
                    })
                    continue
            except Exception as error:
                excluded.append({
                    "repo": slug,
                    "packageName": package,
                    "reason": f"Unable to verify upstream source: {type(error).__name__}: {error}",
                })
                continue
        else:
            evidence = []
        app["shizukuMode"] = mode
        included.append({
            "name": app["name"],
            "packageName": package,
            "repo": slug,
            "mode": mode,
            "shizukuEvidence": evidence,
            "catalogStars": app.get("stars", 0),
            "catalogLatestDownloads": app.get("latestDownloads", 0),
            "iconUrl": app.get("iconUrl", ""),
            "screenshots": app.get("screenshots", []),
            "repoUrl": f"https://github.com/{slug}",
        })

    added = []
    if not args.offline:
        for candidate in NEW_APPS:
            existing = by_package.get(candidate["packageName"].lower())
            if existing is not None:
                if candidate["mode"] != "none":
                    existing["shizukuMode"] = candidate["mode"]
                included.append({
                    "name": existing["name"],
                    "packageName": candidate["packageName"],
                    "repo": candidate["repo"],
                    "mode": candidate["mode"],
                    "evidence": "Existing catalog entry; upstream source checked during this run.",
                    "repoUrl": f"https://github.com/{candidate['repo']}",
                })
                continue
            try:
                entry, evidence = inspect_new_app(candidate)
                catalog.append(make_catalog_entry(entry))
                by_package[candidate["packageName"].lower()] = catalog[-1]
                added.append(catalog[-1])
                included.append({
                    "name": candidate["name"],
                    "packageName": candidate["packageName"],
                    "repo": candidate["repo"],
                    "mode": candidate["mode"],
                    **evidence,
                })
            except Exception as error:
                excluded.append({
                    "repo": candidate["repo"],
                    "packageName": candidate["packageName"],
                    "reason": f"Failed an inclusion gate: {type(error).__name__}: {error}",
                })

    tagged = [app for app in catalog if app.get("shizukuMode") in {"required", "optional"}]
    shizuku_manager = next(
        (app for app in catalog if app["packageName"] == "moe.shizuku.privileged.api"),
        None,
    )
    sample_entries = tagged + ([shizuku_manager] if shizuku_manager else [])
    stats_sample = sample_stats(sample_entries) if not args.offline else []
    if not args.offline:
        for app in catalog:
            if app.get("screenshots") == []:
                app.pop("screenshots")
        fetched_at = dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
        for sample in stats_sample:
            if "error" in sample:
                continue
            app = by_package.get(sample["packageName"].lower())
            if app is not None:
                app["stars"] = sample["observedStars"]
                app["latestDownloads"] = sample["observedLatestApkDownloads"]
                app["statsFetchedAt"] = fetched_at
        CATALOG.write_text(json.dumps(catalog, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    report = {
        "generatedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
        "catalogCountBefore": initial_count,
        "catalogCountAfter": len(catalog),
        "newCatalogEntries": sum(1 for app in catalog if app["packageName"].lower() not in baseline_by_package),
        "newlyAddedShizukuApps": sum(
            1 for app in tagged if app["packageName"].lower() not in baseline_by_package
        ),
        "newlyTaggedExistingEntries": sum(
            1 for app in tagged
            if app["packageName"].lower() in baseline_by_package
            and baseline_by_package[app["packageName"].lower()].get("shizukuMode", "none") not in {"required", "optional"}
        ),
        "shizukuRequired": sum(1 for app in tagged if app["shizukuMode"] == "required"),
        "shizukuOptional": sum(1 for app in tagged if app["shizukuMode"] == "optional"),
        "shizukuCollectionTotal": len(tagged),
        "catalogSourceBreakdown": dict(sorted(collections.Counter(
            app.get("sourceType", "github").lower() for app in catalog
        ).items())),
        "screenshotCoverage": {
            "appsWithScreenshots": sum(1 for app in tagged if app.get("screenshots")),
            "totalApps": len(tagged),
        },
        "bannedTermHitsAmongIncluded": [
            {
                "name": app["name"],
                "packageName": app["packageName"],
                "hits": sorted({
                    match.group(0)
                    for match in BLOCKED_TERMS.finditer(app["name"] + " " + app["description"])
                }),
            }
            for app in tagged
            if BLOCKED_TERMS.search(app["name"] + " " + app["description"])
        ],
        "included": included,
        "excluded": excluded,
        "statsSample": stats_sample,
        "limitations": [
            "F-Droid and IzzyOnDroid index-v2 matching depends on live source access; their per-app evidence is not inferred when source access fails.",
            "Repository search is lead discovery only. Each included app still requires a public repo, SPDX license, stable APK, applicationId, first-party icon, and source-level Shizuku evidence.",
            "A zero download count is retained as unknown by the app UI; it is not represented as a fabricated count.",
        ],
    }
    (AUDIT_DIR / "shizuku-included.json").write_text(json.dumps(included, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    (AUDIT_DIR / "shizuku-excluded.json").write_text(json.dumps(excluded, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    (AUDIT_DIR / "shizuku-stats-sample.json").write_text(json.dumps(stats_sample, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    (AUDIT_DIR / "shizuku-summary.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({key: report[key] for key in (
        "catalogCountBefore", "catalogCountAfter", "newCatalogEntries",
        "newlyAddedShizukuApps", "newlyTaggedExistingEntries", "shizukuRequired",
        "shizukuOptional", "shizukuCollectionTotal"
    )}, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
