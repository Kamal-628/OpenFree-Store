"""Verify every catalog app source, license, exclusion rule, release APK, and icon.

Trust policy: public, non-archived repositories / official signed repositories
(GitHub, F-Droid, IzzyOnDroid, GitLab, Codeberg, or official HTTPS direct APK)
with an approved FOSS license, a downloadable .apk asset, zero hard legal/safety
exclusions (e.g., Morphe, ReVanced, Vanced, modded/piracy tools), zero excluded
F-Droid anti-features (Tracking/Ads/NonFreeDep/etc.), and reachable HTTPS icons.

Scalable CI verification:
- Downloads F-Droid & IzzyOnDroid official `index-v2.json` once each (with retries
  and gzip support) to verify all F-Droid/IzzyOnDroid entries in seconds, plus
  deterministic live HEAD/image sampling (or `--full-live` for every entry).
- Uses batched GitHub GraphQL queries (with strict slug validation, 100 assets,
  rename check, and GraphQL error inspection) plus parallel icon verification.
- Supports `--offline` for schema, dedupe, anti-feature, and exclusion validation.
"""
import argparse
import gzip
import json
import os
import re
import socket
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed

socket.setdefaulttimeout(20)

CATALOG = "app/src/main/assets/catalog.json"
REPO_RE = re.compile(r"^[A-Za-z0-9._~-]+/[A-Za-z0-9._~/-]+$")
GH_SLUG_RE = re.compile(r"^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
COLOR_RE = re.compile(r"^#[0-9A-Fa-f]{6}$")
VALID_SOURCES = {"github", "fdroid", "izzyondroid", "gitlab", "codeberg", "direct"}
EXCLUDED_ANTI_FEATURES = {
    "Tracking", "Ads", "NonFreeComp", "NonFreeDep", "NonFreeAdd", "NonFreeAssets",
    "UpstreamNonFree", "NoSourceSince", "SourceArchived", "KnownVuln",
    "DisabledAlgorithm", "NSFW", "ApplicationDebuggable",
}
ALLOWED_LABELED_ANTI_FEATURES = {"NonFreeNet", "TetheredNet"}
HARD_EXCLUDED_PACKAGES = {
    "com.mgoogle.android.gms",
    "app.morphe.manager",
    "app.revanced.manager",
    "app.revanced.android.gms",
    "bluepie.ad_silence",
    "com.nikhil.yt",
    "jp.nonbili.noutube",
    "ru.ra66it.updaterforspotify",
    "dev.sumanth.spd",
    "net.yolosec.routerkeygen2",
    "com.example.flut_crack",
    "com.google.android.projection.gearhead.xunlocked",
    "com.thermatk.android.xf.fakegapps",
    "inc.whew.android.fakegapps",
    "eu.rafareborn.biometricbypass",
    "com.dd3boh.outertune",
    "com.zionhuang.music",
    "com.malopieds.innertune",
    "com.maxrave.simpmusic",
    "com.metrolist.music",
    "com.maloy.muzza",
    "com.kuromusic",
    "com.sakayori.music",
    "dev.skye.intertune",
    "fr.lulu.unison",
    "me.knighthat.kreate",
    "net.m4j.vimusic",
    "ca.ilianokokoro.umihi.music",
    "com.vivi.vivimusic",
    "moe.koiverse.archivetune",
    "oss.krtirtho.spotube",
    "com.mediasave",
    "com.rjnsdev.linklift.app",
    "com.tharunbirla.fetchit",
    "com.vakarux.instadownload",
    "net.schueller.instarepost",
    "com.prajwalch.torrentsearch",
    "org.transdroid.search",
    "webtor.app",
    "ru.yourok.torrserve",
    "io.github.landwarderer.futon",
    "com.samyak.iptvminepro",
    "org.knightstalker.app",
    "com.broscr.iptvplayer",
    "com.example.forgottenumbrella.cardboardmuseum",
    "com.github.saikcaskey.pokertracker",
    "com.huntercoles.pokerpayout",
    "com.vectorlogic.blackjackcounter",
    "crypto.o0o0o0o0o.games.blackjack",
    "eu.veldsoft.tuty.fruty.slot",
    "eu.veldsoft.vitosha.blackjack",
    "eu.veldsoft.vitosha.poker.odds",
    "org.golden_ticket.golden_ticket",
    # Post-audit v1.5.0 legal/safety/duplicate exclusions
    "com.noaisu.lolisnatcher",
    "com.yosefario.nclientv3",
    "dev.wath.openlibextended",
    "com.utazukin.ichaival",
    "com.github.raoxwup.haka_comic",
    "top.fumiama.copymanga",
    "ceui.pixiv",
    "com.meteor.kikoeruflutter",
    "moe.rukamori.archivetune",
    "moe.rukamori.archivetune.lite",
    "io.github.aedev.flow",
    "re.muwmix.yumaplayer",
    "com.convx.music",
    "com.ivor.ivormusic",
    "com.music.bitchord",
    "com.nevar.nzik.foss",
    "dev.citali.lunartune",
    "com.alexjames.applemusic",
    "app.fujitone",
    "r.r.refreezer",
    "com.harsh.shah.saavnmp3",
    "dev.melodify.uranophilelab",
    "ls.bloomee.musicplayer",
    "com.anandnet.harmonymusic",
    "com.tiefensuche.soundcrowd",
    "org.mosad.teapod",
    "io.pockets.musicbestsp",
    "com.fazilvk.fluxtube",
    "com.skipii",
    "com.yuno",
    "com.sutube",
    "app.pluto",
    "com.hhst.litube",
    "dev.begati.youtubeauto",
    "app.smarttube.fdroid",
    "me.jaival.sponsorskip",
    "com.abhinavxt.debforge",
    "dev.beamlak.flixquest_v2",
    "com.ivor.openstream",
    "com.fenyx.jtv",
    "com.phstudio.freetv",
    "com.tiwee.media",
    "com.kl3jvi.animity",
    "com.example.knkpanime",
    "com.predidit.kazumi",
    "dev.daika.davy",
    "com.xanyme.app",
    "com.aniarab.app",
    "com.lanlinju.animius",
    "com.github.avbox.osc",
    "com.amanoteam.kahon",
    "app.komikku",
    "dev.mirutime.app",
    "app.xreader",
    "org.forthecommunity.torrentsdigger",
    "com.torrents_csv_android",
    "hu.tagsoft.ttorrent.search",
    "com.pg_axis.ytcnv",
    "com.hazel.android",
    "app.grab.grab",
    "com.deniscerri.ytdl",
    "rs.in.dbase.downloader",
    "fr.odrevet.youtube_dl_kivy",
    "com.material.downloader",
    "com.sahalikhon.nabbo",
    "com.example.audiodownloader",
    "cc.kafuu.bilidownload",
    "io.github.akarimarisa.tumblrdownloader",
    "com.myallvideobrowser",
    "com.mvrk.vrka",
    "com.opdownloader.app",
    "com.universaldownloader.universal_downloader_mobile",
    "org.strigate.ferrot",
    "io.github.jqssun.gpssetter",
    "eu.hxreborn.phdp",
    "eu.hxreborn.cleanshare",
    "eu.hxreborn.remembermysort",
    "com.droidrooter.virtualnet",
    "com.clipvault.app",
    "com.sal.privacykit.lite",
    "org.schabi.stethox",
    "io.github.ephemera42.tapjackingbypass",
    "config.applicationid",
    "com.nahnah.florid",
    "com.scariflabs.horus",
    "de.monocles.browser.standard",
}
HARD_EXCLUDED_PATTERNS = [
    ("morphe", re.compile(r"\bmorphe\b", re.I)),
    ("revanced/vanced", re.compile(r"\b(revanced|vanced|rvx|xmanager|instander|aeroinsta|honista|lucky\s*patcher|lspatch)\b", re.I)),
    ("modded/patched-client", re.compile(r"\b(modded\s+apk|patched\s+(?:youtube|spotify|instagram|tiktok|reddit|whatsapp|snapchat|twitter|discord)|youtube\s+(?:morphe|patch|premium\s+free)|spotify\s+(?:mod|patch|ad[- ]?free|downloader)|ad[- ]?block(?:ing)?\s+patch|premium\s+unlocked|crack(?:ed)?\s+apk)\b", re.I)),
    ("piracy/keygen", re.compile(r"\b(keygen|warez|crack\s+hashes|dictionary\s+attack|drm\s+bypass|piracy|torrent\s+search|stream\s+torrents|iptv\s+stalker|magisk\s+module)\b", re.I)),
    ("gambling", re.compile(r"\b(casino|gambl(?:e|ing|er)|slot\s+machine|sportsbook|card[- ]counting|blackjack|roulette\s+bet|lottery\s+sim|texas\s+hold'?em|poker\s+(?:payout|tracker|odds))\b", re.I)),
    ("nsfw/adult", re.compile(r"\b(nsfw|hentai|nhentai|e-?hentai|exhentai|ehviewer|pornograph|erotica?|onlyfans|chaturbate|rule34|gelbooru|danbooru|xxx\s+video)\b", re.I)),
    ("spyware-product", re.compile(r"\b(stalkerware\s+tool|spy\s+app|hidden\s+call\s+recorder|stealth\s+tracker|keylogger|sms\s+interceptor)\b", re.I)),
    ("xposed/lsposed", re.compile(r"\b(xposed|lsposed|lspatch)\b", re.I)),
    ("nsfw/booru/doujin", re.compile(r"\b(booru|doujinshi|nclient|nhentai|e-?hentai|exhentai|ehviewer)\b", re.I)),
    ("debrid/shadow-lib", re.compile(r"\b(real[- ]debrid|alldebrid|torbox|debrid[- ]link|libgen|anna'?s\s+archive|shadow\s+librar(?:y|ies))\b", re.I)),
    ("ytm/unofficial-clone", re.compile(r"\b(youtube\s+music|yt\s+music|ytm\s+client|sponsorblock|unofficial\s+(?:jiosaavn|deezer|apple\s+music|crunchyroll))\b", re.I)),
]
ALLOWED_SCREENSHOT_HOSTS = {"f-droid.org", "apt.izzysoft.de"}
FDROID_BASE = "https://f-droid.org/repo"
IZZY_BASE = "https://apt.izzysoft.de/fdroid/repo"
GRAPHQL_BATCH = 35
IMG_WORKERS = 16
USER_AGENT = "OpenFree-Store/1.5-verify"


class _HttpsOnlyRedirectHandler(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not newurl.lower().startswith("https://"):
            raise urllib.error.URLError(f"Blocked non-HTTPS redirect to {newurl}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


_HTTPS_OPENER = urllib.request.build_opener(_HttpsOnlyRedirectHandler())


def _safe_urlopen(req, timeout=20):
    url = req.full_url if isinstance(req, urllib.request.Request) else str(req)
    if not url.lower().startswith("https://"):
        raise ValueError(f"Blocked non-HTTPS URL: {url}")
    return _HTTPS_OPENER.open(req, timeout=timeout)


def validate_repo_slug(repo, source_type):
    if not repo or ".." in repo or "//" in repo or repo.endswith("/"):
        return False
    if source_type == "github":
        return bool(GH_SLUG_RE.match(repo))
    return bool(REPO_RE.match(repo))


def _repo_dedupe_key(src, repo, repo_url):
    if repo_url:
        p = urllib.parse.urlparse(repo_url.lower())
        if p.netloc and p.path:
            return f"{p.netloc}:{p.path.rstrip('/')}"
    return f"{src}:{repo.lower()}"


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
        repo_url = (app.get("repoUrl") or "").strip()
        lic = (app.get("license") or "").strip()
        anti_features = app.get("antiFeatures")
        desc = (app.get("description") or "").strip()

        if not name or not pkg or not repo:
            errors.append(f"Row {idx}: missing required field (name/packageName/repo)")
            continue
        if not lic or lic.lower() == "none":
            errors.append(f"{name}: missing or invalid license '{lic}'")
        if src not in VALID_SOURCES:
            errors.append(f"{name}: invalid sourceType '{src}'")
        if src == "direct" and not src_url.lower().startswith("https://"):
            errors.append(f"{name}: direct source missing HTTPS sourceUrl")
        if pkg.lower() in seen_pkgs:
            errors.append(f"{name}: duplicate packageName {pkg}")
        seen_pkgs.add(pkg.lower())
        rkey = _repo_dedupe_key(src, repo, repo_url)
        if rkey in seen_repos:
            errors.append(f"{name}: duplicate repo {rkey}")
        seen_repos.add(rkey)
        if not validate_repo_slug(repo, src):
            errors.append(f"{name}: invalid repo slug '{repo}' for source '{src}'")
        if repo_url and not repo_url.lower().startswith("https://"):
            errors.append(f"{name}: non-HTTPS repoUrl '{repo_url}'")
        if color and not COLOR_RE.match(color):
            errors.append(f"{name}: invalid hex color '{color}'")
        if not icon_url.lower().startswith("https://") or any(c in icon_url for c in (" ", "#")):
            errors.append(f"{name}: missing or invalid iconUrl '{icon_url}'")
        if avatar_url and (not avatar_url.lower().startswith("https://") or any(c in avatar_url for c in (" ", "#"))):
            errors.append(f"{name}: invalid avatarUrl '{avatar_url}'")
        if anti_features is not None:
            if not isinstance(anti_features, list):
                errors.append(f"{name}: antiFeatures must be a list")
            else:
                for af in anti_features:
                    if af in EXCLUDED_ANTI_FEATURES:
                        errors.append(f"{name}: disallowed anti-feature '{af}'")
                    elif af not in ALLOWED_LABELED_ANTI_FEATURES:
                        errors.append(f"{name}: unknown anti-feature label '{af}'")
        screenshots = app.get("screenshots")
        if screenshots is not None:
            if not isinstance(screenshots, list) or len(screenshots) == 0:
                errors.append(f"{name}: screenshots must be a non-empty list when present")
            elif len(screenshots) > 6:
                errors.append(f"{name}: screenshots exceeds cap of 6 ({len(screenshots)})")
            else:
                seen_ss = set()
                for s in screenshots:
                    if (
                        not isinstance(s, str)
                        or not s.lower().startswith("https://")
                        or any(c in s for c in (" ", "#", "?"))
                        or not s.isascii()
                    ):
                        errors.append(f"{name}: invalid screenshot URL '{s}'")
                        continue
                    host = urllib.parse.urlparse(s).netloc.lower()
                    if host not in ALLOWED_SCREENSHOT_HOSTS:
                        errors.append(f"{name}: disallowed screenshot host '{host}'")
                    elif s.lower() in seen_ss:
                        errors.append(f"{name}: duplicate screenshot URL '{s}'")
                    seen_ss.add(s.lower())
        if pkg.lower() in HARD_EXCLUDED_PACKAGES:
            errors.append(f"{name}: hard-excluded package {pkg}")
        else:
            combined = f"{pkg} {name} {repo} {repo_url} {src_url} {desc}"
            for reason, pat in HARD_EXCLUDED_PATTERNS:
                if pat.search(combined):
                    errors.append(f"{name}: hard-excluded pattern '{reason}'")
                    break
    return errors


def http_get_json(url, headers=None, retries=2):
    hdrs = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        hdrs.update(headers)
    last_err = None
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers=hdrs)
            with _safe_urlopen(req, timeout=25) as resp:
                return json.load(resp)
        except urllib.error.HTTPError as e:
            last_err = e
            if attempt < retries and e.code in (429, 500, 502, 503, 504):
                ra = e.headers.get("Retry-After") if e.headers else None
                wait = min(int(ra), 30) if (ra and ra.isdigit()) else 2 * (attempt + 1)
                time.sleep(wait)
                continue
            raise
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(1.5 * (attempt + 1))
    raise last_err


def download_index_v2(url, retries=2):
    last_err = None
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept-Encoding": "gzip"})
            with _safe_urlopen(req, timeout=90) as resp:
                raw = resp.read()
                enc = (resp.headers.get("Content-Encoding") or "").lower()
                if "gzip" in enc:
                    raw = gzip.decompress(raw)
            return (json.loads(raw.decode("utf-8"))).get("packages") or {}
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(2.5 * (attempt + 1))
    raise last_err


def github_get_json(url):
    hdrs = {"Accept": "application/vnd.github+json"}
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        hdrs["Authorization"] = f"Bearer {token}"
    return http_get_json(url, hdrs)


def check_apk_head(url):
    if not url.lower().startswith("https://"):
        return False
    for attempt in range(2):
        try:
            req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": USER_AGENT})
            with _safe_urlopen(req, timeout=20) as resp:
                if resp.status == 200:
                    return True
                if resp.status in (301, 302) and resp.headers.get("Location"):
                    return True
        except Exception:
            try:
                req2 = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Range": "bytes=0-15"})
                with _safe_urlopen(req2, timeout=20) as resp:
                    head = resp.read(4)
                    if resp.status in (200, 206) and head == b"PK\x03\x04":
                        return True
            except Exception:
                if attempt == 0:
                    time.sleep(1.5)
    return False


def github_graphql_batch(repos, token):
    parts = []
    for idx, repo in enumerate(repos):
        if not GH_SLUG_RE.match(repo):
            continue
        owner, name = repo.split("/", 1)
        parts.append(
            f'r{idx}: repository(owner: "{owner}", name: "{name}") {{ '
            'nameWithOwner isPrivate isArchived stargazerCount '
            'licenseInfo { spdxId } '
            'latestRelease { tagName isDraft isPrerelease '
            'releaseAssets(first: 100) { nodes { name } } } '
            '}'
        )
    if not parts:
        return {}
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
                "User-Agent": USER_AGENT,
            },
        )
        try:
            with _safe_urlopen(req, timeout=35) as resp:
                parsed = json.load(resp)
            errs = parsed.get("errors") or []
            if any("RATE_LIMITED" in str(e).upper() for e in errs) and attempt < 2:
                time.sleep(5.0 * (attempt + 1))
                continue
            data = parsed.get("data")
            return data if isinstance(data, dict) else {}
        except urllib.error.HTTPError as e:
            if e.code in (403, 429, 500, 502, 503) and attempt < 2:
                time.sleep(3.0 * (attempt + 1))
                continue
            raise
    return {}


def check_image(url):
    if not url.lower().startswith("https://"):
        raise RuntimeError(f"non-HTTPS image URL: {url}")
    last_err = None
    for attempt in range(3):
        req = urllib.request.Request(
            url,
            headers={
                "User-Agent": USER_AGENT,
                "Accept": "image/png,image/webp,image/jpeg,image/*;q=0.8",
            },
        )
        try:
            with _safe_urlopen(req, timeout=15) as resp:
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
    if not actual or actual.lower() == "none":
        return False
    if actual in {"NOASSERTION", expected}:
        return True
    return expected.startswith(actual) or actual.startswith(expected)


def verify_all_graphql(apps, token):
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
        if done % 210 == 0 or done == len(repos):
            print(f"  GraphQL {done}/{len(repos)}", flush=True)
        if start + GRAPHQL_BATCH < len(repos):
            time.sleep(0.25)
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
        if avatar_url == icon_url:
            avatar_ok = icon_ok
            avatar_err = None if icon_ok else f"{app['name']}: avatarUrl matches failed iconUrl"
        else:
            try:
                check_image(avatar_url)
                avatar_ok = True
            except Exception as e:
                avatar_err = f"{app['name']}: avatarUrl {avatar_url} -> {e}"
    else:
        avatar_ok = True
    return app["name"], icon_ok, avatar_ok, icon_ct, icon_err, avatar_err


def _latest_version(entry):
    vers_dict = entry.get("versions") or {}
    sugg = (entry.get("metadata") or {}).get("suggestedVersionCode")
    if sugg is not None:
        for v in vers_dict.values():
            if (v.get("manifest") or {}).get("versionCode") == sugg:
                return v
    return max(vers_dict.values(), key=lambda v: ((v.get("manifest") or {}).get("versionCode") or 0))


def verify_index_group(source_type, apps, repo_base, index_pkgs, full_live=False, sample_size=60):
    results = []
    apk_check_queue = []
    index_pkgs_l = {k.lower(): v for k, v in index_pkgs.items()}
    for app in apps:
        name = app["name"]
        pkg = app["packageName"]
        errs = []
        notes = []
        entry = index_pkgs_l.get(pkg.lower())
        if not entry:
            errs.append(f"{name}: {pkg} missing from {source_type} index-v2.json")
            results.append((name, source_type, False, False, False, False, False, notes, errs))
            continue
        vers = entry.get("versions") or {}
        if not vers:
            errs.append(f"{name}: {pkg} has 0 versions in {source_type} index-v2")
            results.append((name, source_type, False, False, False, False, False, notes, errs))
            continue
        lv = _latest_version(entry)
        apk_path = (lv.get("file") or {}).get("name") or ""
        if apk_path and not apk_path.startswith("/"):
            apk_path = "/" + apk_path
        if not apk_path.lower().endswith(".apk"):
            errs.append(f"{name}: {pkg} latest version has no .apk")
            apk_ok = False
        else:
            apk_ok = True
            notes.append(f"src={source_type} ver={(lv.get('manifest') or {}).get('versionName','')}")
        bad_afs = set((lv.get("antiFeatures") or {}).keys()) & EXCLUDED_ANTI_FEATURES
        if bad_afs:
            errs.append(f"{name}: excluded anti-feature(s) {sorted(bad_afs)}")
        apk_url = f"{repo_base}{apk_path}"
        icon_url = (app.get("iconUrl") or "").strip()
        apk_check_queue.append((app, apk_url, icon_url, apk_ok, notes, errs))

    if full_live or len(apk_check_queue) <= sample_size:
        to_probe = set(range(len(apk_check_queue)))
    else:
        step = max(1, len(apk_check_queue) // sample_size)
        to_probe = set(range(0, len(apk_check_queue), step)[:sample_size])

    probe_map = {}
    if to_probe:
        print(f"  Live-probing {len(to_probe)}/{len(apk_check_queue)} {source_type} APKs & icons...", flush=True)
        probe_items = [apk_check_queue[i] for i in sorted(to_probe)]

        def _probe(item):
            app, apk_url, icon_url, _, _, _ = item
            a_ok = check_apk_head(apk_url)
            i_ok = False
            i_err = None
            try:
                check_image(icon_url)
                i_ok = True
            except Exception as e:
                i_err = f"{app['name']}: iconUrl {icon_url} -> {e}"
            return app["packageName"], a_ok, i_ok, i_err

        with ThreadPoolExecutor(max_workers=IMG_WORKERS) as ex:
            for pid, a_ok, i_ok, i_err in ex.map(_probe, probe_items):
                probe_map[pid] = (a_ok, i_ok, i_err)

    for idx, (app, apk_url, _, apk_ok, notes, errs) in enumerate(apk_check_queue):
        name = app["name"]
        pid = app["packageName"]
        if idx in to_probe:
            a_ok, i_ok, i_err = probe_map[pid]
            if not a_ok:
                apk_ok = False
                errs.append(f"{name}: APK unreachable {apk_url}")
            if i_err:
                errs.append(i_err)
            # Avatars are not probed separately for index-v2 groups (reported honestly via avatar_probed=False)
            results.append((name, source_type, i_ok, False, apk_ok, True, False, notes, errs))
        else:
            results.append((name, source_type, False, False, apk_ok, False, False, notes, errs))
    return results


def verify_other_non_github(app):
    name = app["name"]
    src = (app.get("sourceType") or "github").lower()
    src_url = (app.get("sourceUrl") or "").strip()
    repo = app["repo"]
    errs = []
    notes = []
    apk_ok = False
    try:
        if src == "gitlab":
            slug = (src_url or repo).replace("https://gitlab.com/", "").replace("http://gitlab.com/", "").strip("/")
            enc = urllib.parse.quote(slug, safe="")
            proj = http_get_json(f"https://gitlab.com/api/v4/projects/{enc}")
            if proj.get("archived"):
                errs.append(f"{name}: GitLab project {slug} is archived")
            rels = http_get_json(f"https://gitlab.com/api/v4/projects/{enc}/releases?per_page=5")
            apks = []
            for rel in rels:
                if rel.get("upcoming_release"):
                    continue
                for l in (rel.get("assets") or {}).get("links") or []:
                    u = (l.get("direct_asset_url") or l.get("url") or "").strip()
                    if u.lower().startswith("https://") and u.split("?", 1)[0].lower().endswith(".apk"):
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
            slug = (src_url or repo).replace("https://codeberg.org/", "").replace("http://codeberg.org/", "").strip("/")
            info = http_get_json(f"https://codeberg.org/api/v1/repos/{slug}")
            if info.get("archived") or info.get("private"):
                errs.append(f"{name}: Codeberg {slug} archived/private")
            rel = http_get_json(f"https://codeberg.org/api/v1/repos/{slug}/releases/latest")
            if rel.get("draft") or rel.get("prerelease"):
                errs.append(f"{name}: Codeberg {slug} latest release is draft/prerelease")
                apks = []
            else:
                apks = [a for a in (rel.get("assets") or []) if (a.get("name") or "").lower().endswith(".apk")]
            if not apks:
                errs.append(f"{name}: Codeberg {slug} latest stable release has no .apk")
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
    return name, src, icon_ok, avatar_ok, apk_ok, True, True, notes, errs


def verify_app_rest(app):
    src = (app.get("sourceType") or "github").lower()
    if src != "github":
        return verify_other_non_github(app)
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
    return name, src, icon_ok, avatar_ok, apk_ok, True, True, notes, errs


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true", help="Run schema, dedupe, and exclusion validation only")
    parser.add_argument("--full-live", action="store_true", help="HEAD-check every F-Droid/IzzyOnDroid APK & icon live")
    parser.add_argument("--sample-size", type=int, default=60, help="Live probe sample size per bulk index in CI")
    args = parser.parse_args()

    with open(CATALOG, encoding="utf-8") as f:
        apps = json.load(f)

    failures = validate_schema(apps)
    for err in failures:
        print(f"SCHEMA FAIL {err}")

    src_totals = Counter((a.get("sourceType") or "github").lower() for a in apps)
    af_labeled = sum(1 for a in apps if a.get("antiFeatures"))
    if args.offline or failures:
        print(
            f"Offline schema check: {len(apps)} apps | sources={dict(sorted(src_totals.items()))} | "
            f"labeled_AF={af_labeled} | failures={len(failures)}"
        )
        if failures:
            sys.exit(1)
        return

    token = os.environ.get("GITHUB_TOKEN")
    icons_probed_ok = 0
    icons_probed_total = 0
    avatars_probed_ok = 0
    avatars_probed_total = 0
    apks_ok = 0
    src_passed = Counter()
    results = []

    gh_apps = [a for a in apps if (a.get("sourceType") or "github").lower() == "github"]
    fd_apps = [a for a in apps if (a.get("sourceType") or "").lower() == "fdroid"]
    iz_apps = [a for a in apps if (a.get("sourceType") or "").lower() == "izzyondroid"]
    other_apps = [a for a in apps if (a.get("sourceType") or "github").lower() not in {"github", "fdroid", "izzyondroid"}]

    if fd_apps:
        print(f"Verifying {len(fd_apps)} F-Droid apps via bulk index-v2.json...", flush=True)
        try:
            fd_idx = download_index_v2(f"{FDROID_BASE}/index-v2.json")
            results.extend(verify_index_group("fdroid", fd_apps, FDROID_BASE, fd_idx, args.full_live, args.sample_size))
        except Exception as e:
            failures.append(f"F-Droid bulk index download failed: {e}")
            print(f"FAIL F-Droid index download: {e}", flush=True)

    if iz_apps:
        print(f"Verifying {len(iz_apps)} IzzyOnDroid apps via bulk index-v2.json...", flush=True)
        try:
            iz_idx = download_index_v2(f"{IZZY_BASE}/index-v2.json")
            results.extend(verify_index_group("izzyondroid", iz_apps, IZZY_BASE, iz_idx, args.full_live, args.sample_size))
        except Exception as e:
            failures.append(f"IzzyOnDroid bulk index download failed: {e}")
            print(f"FAIL IzzyOnDroid index download: {e}", flush=True)

    if other_apps:
        print(f"Verifying {len(other_apps)} Codeberg/GitLab/direct apps...", flush=True)
        gitlab_apps = [a for a in other_apps if (a.get("sourceType") or "").lower() == "gitlab"]
        non_gl = [a for a in other_apps if (a.get("sourceType") or "").lower() != "gitlab"]
        if non_gl:
            with ThreadPoolExecutor(max_workers=4) as ex:
                for fut in as_completed([ex.submit(verify_other_non_github, a) for a in non_gl]):
                    results.append(fut.result())
        for idx, app in enumerate(gitlab_apps):
            results.append(verify_other_non_github(app))
            if idx + 1 < len(gitlab_apps):
                time.sleep(0.8)

    if token and gh_apps:
        print(f"Verifying {len(gh_apps)} GitHub repos via GraphQL...", flush=True)
        repo_map = verify_all_graphql(gh_apps, token)
        unique_urls = {
            u
            for a in gh_apps
            for u in ((a.get("iconUrl") or "").strip(), (a.get("avatarUrl") or "").strip())
            if u
        }
        print(f"Verifying {len(unique_urls)} unique GitHub-app icon/avatar URLs...", flush=True)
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
        # Key by packageName to avoid collisions when two legitimate apps share a display name (e.g. "Coffee")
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
            img_results[app["packageName"]] = (iok, aok, ict, ierr, aerr)

        for app in gh_apps:
            name = app["name"]
            pkg = app["packageName"]
            repo = app["repo"]
            errs = []
            notes = []
            apk_ok = False
            info = repo_map.get(repo.lower())
            if not info:
                errs.append(f"{name}: repo {repo} not found or unreachable")
            else:
                nwo = info.get("nameWithOwner") or ""
                if nwo and nwo.lower() != repo.lower():
                    notes.append(f"renamed={repo}->{nwo}")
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
            iok, aok, ict, ierr, aerr = img_results[pkg]
            if ict:
                notes.append(f"icon={ict}")
            if ierr:
                errs.append(ierr)
            if aerr:
                errs.append(aerr)
            results.append((name, "github", iok, aok, apk_ok, True, True, notes, errs))
    elif gh_apps:
        with ThreadPoolExecutor(max_workers=10) as ex:
            for fut in as_completed([ex.submit(verify_app_rest, a) for a in gh_apps]):
                results.append(fut.result())

    results.sort(key=lambda r: r[0].lower())
    for name, src, icon_ok, avatar_ok, apk_ok, icon_was_probed, avatar_was_probed, notes, errs in results:
        if icon_was_probed:
            icons_probed_total += 1
            if icon_ok:
                icons_probed_ok += 1
        if avatar_was_probed:
            avatars_probed_total += 1
            if avatar_ok:
                avatars_probed_ok += 1
        if apk_ok:
            apks_ok += 1
        if not errs:
            src_passed[src] += 1
        if errs:
            print(f"FAIL {name:24s} | " + " ".join(notes))
            for err in errs:
                print(f"     ERROR: {err}")
                failures.append(err)

    per_src_summary = ", ".join(f"{k}:{src_passed[k]}/{src_totals[k]}" for k in sorted(src_totals))
    print(
        f"Verified {len(apps)} catalog sources ({per_src_summary}) | "
        f"APKs/index: {apks_ok}/{len(apps)} | Icons probed live: {icons_probed_ok}/{icons_probed_total} | "
        f"Avatars probed live: {avatars_probed_ok}/{avatars_probed_total} | Failures: {len(failures)}"
    )
    if failures:
        sys.exit(1)


if __name__ == "__main__":
    main()
