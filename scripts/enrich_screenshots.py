#!/usr/bin/env python3
"""Enrich OpenFree Store catalog.json with verified OFFICIAL screenshots.

Sources (official project metadata only — never third-party scraping):
1. IzzyOnDroid index-v2.json Fastlane phoneScreenshots (preferred when present
   because IzzyOnDroid serves compact optimized JPEGs, ~40-100 KB each)
2. F-Droid official index-v2.json Fastlane phone/tablet screenshots (<= 4 MB each)

Guarantees:
- Matches all catalog apps by packageName (including GitHub-sourced apps that
  also have an official F-Droid / IzzyOnDroid listing!).
- Deduplicates URLs, enforces HTTPS-only, caps at MAX_SCREENSHOTS = 6 per app.
- Skips screenshots larger than 4 MB (protects users' mobile data & memory).
- Verifies candidate URLs live via keep-alive HTTPS HEAD (HTTP 200 +
  image/* Content-Type + Content-Length <= 4 MB when provided).
- Writes catalog.json atomically and emits an honest coverage JSON report.
"""
import argparse
import gzip
import http.client
import json
import os
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone

CATALOG_PATH = "app/src/main/assets/catalog.json"
FDROID_BASE = "https://f-droid.org/repo"
IZZY_BASE = "https://apt.izzysoft.de/fdroid/repo"
USER_AGENT = "OpenFree-Store/1.5.0-screenshots"
MAX_SCREENSHOTS = 6
MAX_SCREENSHOT_BYTES = 4 * 1024 * 1024
_TL = threading.local()


class _HttpsOnlyRedirectHandler(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not newurl.lower().startswith("https://"):
            raise urllib.error.URLError(f"Blocked non-HTTPS redirect to {newurl}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


_HTTPS_OPENER = urllib.request.build_opener(_HttpsOnlyRedirectHandler())


def _download_index(url, cache_path):
    if cache_path and os.path.exists(cache_path) and os.path.getsize(cache_path) > 100_000:
        print(f"Using cached {cache_path}", flush=True)
        with open(cache_path, encoding="utf-8") as f:
            return (json.load(f)).get("packages") or {}
    if not url.lower().startswith("https://"):
        raise ValueError(f"Blocked non-HTTPS index URL: {url}")
    print(f"Downloading {url} ...", flush=True)
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept-Encoding": "gzip"})
    with _HTTPS_OPENER.open(req, timeout=90) as resp:
        raw = resp.read()
        if "gzip" in (resp.headers.get("Content-Encoding") or "").lower():
            raw = gzip.decompress(raw)
    if cache_path:
        os.makedirs(os.path.dirname(cache_path) or ".", exist_ok=True)
        with open(cache_path, "wb") as f:
            f.write(raw)
    return (json.loads(raw.decode("utf-8"))).get("packages") or {}


def _encode_path_url(repo_base, raw_path):
    parts = [urllib.parse.quote(urllib.parse.unquote(seg), safe="-._~:@!$&'()*+,;=") for seg in raw_path.split("/")]
    return f"{repo_base}/" + "/".join(p for p in parts if p != "")


def _extract_urls(entry, repo_base, max_count=MAX_SCREENSHOTS):
    ss = ((entry or {}).get("metadata") or {}).get("screenshots") or {}
    if not isinstance(ss, dict):
        return []
    candidates = []
    seen_lower = set()
    # Prefer phone screenshots, fall back to sevenInch / tenInch tablet
    for bucket in ("phone", "sevenInch", "tenInch"):
        loc_map = ss.get(bucket)
        if not isinstance(loc_map, dict) or not loc_map:
            continue
        items = None
        for lang in ("en-US", "en", "en-GB"):
            if isinstance(loc_map.get(lang), list) and loc_map[lang]:
                items = loc_map[lang]
                break
        if items is None:
            for val in loc_map.values():
                if isinstance(val, list) and val:
                    items = val
                    break
        if not items:
            continue
        for item in items:
            if not isinstance(item, dict):
                continue
            path = (item.get("name") or "").strip()
            size = int(item.get("size") or 0)
            if not path or size > MAX_SCREENSHOT_BYTES:
                continue
            ext = path.rsplit(".", 1)[-1].lower() if "." in path else ""
            if ext not in ("png", "jpg", "jpeg", "webp"):
                continue
            url = _encode_path_url(repo_base, path.lstrip("/"))
            if url.lower().startswith("https://") and " " not in url and url.isascii():
                if url.lower() not in seen_lower:
                    seen_lower.add(url.lower())
                    candidates.append(url)
            if len(candidates) >= max_count:
                return candidates
        if candidates:
            return candidates
    return candidates


def _check_image_head(url):
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme.lower() != "https" or not parsed.netloc:
        return False
    conns = getattr(_TL, "conns", None)
    if conns is None:
        conns = {}
        _TL.conns = conns
    path = parsed.path or "/"
    if parsed.query:
        path = f"{path}?{parsed.query}"
    for attempt in range(2):
        conn = conns.get(parsed.netloc)
        if conn is None:
            conn = http.client.HTTPSConnection(parsed.netloc, timeout=15)
            conns[parsed.netloc] = conn
        try:
            conn.request("HEAD", path, headers={"User-Agent": USER_AGENT})
            resp = conn.getresponse()
            status = resp.status
            ct = (resp.getheader("Content-Type") or "").lower()
            cl = resp.getheader("Content-Length")
            resp.read(0)
            if cl and cl.isdigit() and int(cl) > MAX_SCREENSHOT_BYTES:
                return False
            return status == 200 and ct.startswith("image/")
        except Exception:
            try:
                conn.close()
            except Exception:
                pass
            conns.pop(parsed.netloc, None)
            if attempt == 1:
                return False
    return False


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache-dir", default="/tmp/openfree-ingest-cache")
    parser.add_argument("--report", default="")
    parser.add_argument("--verify-sample", type=int, default=300, help="Live HEAD-check N screenshot URLs (0=none)")
    parser.add_argument("--verify-all", action="store_true", help="Live HEAD-check every screenshot URL")
    parser.add_argument("--workers", type=int, default=20)
    args = parser.parse_args()

    fd_pkgs = {k.lower(): v for k, v in _download_index(f"{FDROID_BASE}/index-v2.json", os.path.join(args.cache_dir, "fdroid-index-v2.json")).items()}
    iz_pkgs = {k.lower(): v for k, v in _download_index(f"{IZZY_BASE}/index-v2.json", os.path.join(args.cache_dir, "izzy-index-v2.json")).items()}

    with open(CATALOG_PATH, encoding="utf-8") as f:
        apps = json.load(f)

    # Map packageName -> (source_label, urls)
    picked = {}
    all_urls = []
    for app in apps:
        pid = app["packageName"]
        pid_l = pid.lower()
        # Prefer IzzyOnDroid's compact JPEG screenshots when available, else F-Droid
        iz_urls = _extract_urls(iz_pkgs.get(pid_l), IZZY_BASE) if pid_l in iz_pkgs else []
        fd_urls = _extract_urls(fd_pkgs.get(pid_l), FDROID_BASE) if pid_l in fd_pkgs else []
        urls = iz_urls or fd_urls
        if urls:
            src_label = "izzyondroid" if iz_urls else "fdroid"
            picked[pid] = (src_label, urls)
            all_urls.extend(urls)

    unique_urls = list(dict.fromkeys(all_urls))
    print(f"Matched screenshots for {len(picked)}/{len(apps)} apps ({len(unique_urls)} unique URLs)", flush=True)

    url_status = {}
    if args.verify_all:
        to_check = unique_urls
    elif args.verify_sample > 0 and len(unique_urls) > args.verify_sample:
        step = max(1, len(unique_urls) // args.verify_sample)
        to_check = unique_urls[::step][:args.verify_sample]
    else:
        to_check = unique_urls if args.verify_sample > 0 else []

    if to_check:
        print(f"Live HEAD-checking {len(to_check)}/{len(unique_urls)} screenshot URLs (workers={args.workers})...", flush=True)
        with ThreadPoolExecutor(max_workers=args.workers) as ex:
            futs = {ex.submit(_check_image_head, u): u for u in to_check}
            done = 0
            for fut in as_completed(futs):
                u = futs[fut]
                try:
                    url_status[u] = bool(fut.result())
                except Exception:
                    url_status[u] = False
                done += 1
                if done % 500 == 0 or done == len(to_check):
                    ok_c = sum(1 for v in url_status.values() if v)
                    print(f"  Screenshots HEAD-checked {done}/{len(to_check)} (ok={ok_c})", flush=True)

    updated = 0
    by_ss_source = Counter()
    by_app_source_with_ss = Counter()
    by_app_source_total = Counter()
    total_baked_urls = 0
    dropped_failed = 0

    for app in apps:
        ast = (app.get("sourceType") or "github").lower()
        by_app_source_total[ast] += 1
        pid = app["packageName"]
        if pid in picked:
            ss_src, urls = picked[pid]
            kept = []
            for u in urls:
                if u in url_status and not url_status[u]:
                    dropped_failed += 1
                    continue
                kept.append(u)
                if len(kept) >= MAX_SCREENSHOTS:
                    break
            if kept:
                app["screenshots"] = kept
                updated += 1
                total_baked_urls += len(kept)
                by_ss_source[ss_src] += 1
                by_app_source_with_ss[ast] += 1
            elif "screenshots" in app:
                del app["screenshots"]
        elif "screenshots" in app:
            del app["screenshots"]

    tmp = f"{CATALOG_PATH}.tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(apps, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")
    os.replace(tmp, CATALOG_PATH)

    report = {
        "timestamp": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "total_apps": len(apps),
        "apps_with_screenshots": updated,
        "coverage_pct": round(100.0 * updated / max(1, len(apps)), 1),
        "total_screenshot_urls": total_baked_urls,
        "by_screenshot_host": dict(sorted(by_ss_source.items())),
        "by_app_source_with_screenshots": dict(sorted(by_app_source_with_ss.items())),
        "by_app_source_total": dict(sorted(by_app_source_total.items())),
        "probed_urls": len(to_check),
        "probed_ok": sum(1 for v in url_status.values() if v),
        "dropped_failed_probes": dropped_failed,
        "catalog_bytes": os.path.getsize(CATALOG_PATH),
    }
    if args.report:
        os.makedirs(os.path.dirname(args.report) or ".", exist_ok=True)
        with open(args.report, "w", encoding="utf-8") as f:
            json.dump(report, f, indent=2)

    print(
        f"DONE screenshots: {updated}/{len(apps)} apps ({report['coverage_pct']}%) | "
        f"urls={total_baked_urls} | by_host={dict(by_ss_source)} | "
        f"probed_ok={report['probed_ok']}/{report['probed_urls']} | "
        f"catalog={os.path.getsize(CATALOG_PATH)//1024} KB"
    )


if __name__ == "__main__":
    main()
