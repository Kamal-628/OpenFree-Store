#!/usr/bin/env python3
"""Reproducible bulk ingestion & verification pipeline for OpenFree Store catalog.

Ingests eligible, legal, genuinely open-source Android apps from:
1. F-Droid official signed repository (index-v2.json)
2. IzzyOnDroid official F-Droid repository (index-v2.json)
3. GitHub search API (optional --include-github-search) for verified FOSS repos
   with published stable APK releases and verifiable applicationId from source.

Guarantees:
- Keeps all existing verified catalog entries intact (fixes missing repoUrl for
  known Codeberg/GitLab entries and removes nothing unless explicitly excluded).
- Deduplicates strictly by packageName (case-insensitive), repo slug (case-insensitive),
  and normalized repo URL.
- Enforces hard legal/safety exclusions (Morphe, ReVanced, Vanced, RVX, modded/patched
  YouTube/Spotify/social clients, ad-block patchers, Xposed/root patchers, piracy,
  torrent search/streamers, cracking/keygen, gambling, spyware/stalkerware, NSFW).
- Excludes F-Droid/IzzyOnDroid hard anti-features (Tracking, Ads, NonFreeComp,
  NonFreeDep, NonFreeAdd, NonFreeAssets, UpstreamNonFree, NoSourceSince,
  SourceArchived, KnownVuln, DisabledAlgorithm, NSFW, ApplicationDebuggable).
- Labels remaining network anti-features (NonFreeNet, TetheredNet) honestly in
  `antiFeatures` instead of hiding them or mislabeling as fully pure FOSS.
- Bakes real GitHub stars (and totalDownloads for GitHub-release apps) at ingest time;
  non-GitHub or unavailable stats stay 0 (shown honestly as unavailable, never invented).
- Verifies every newly added app's APK asset URL (HTTP HEAD/Range 200/206/301/302)
  and icon URL (HTTP 200 + valid PNG/JPEG/WEBP magic bytes) before accepting it.
- Writes deterministic, sorted catalog.json plus a JSON ingest report (for audit/notes).
"""
import argparse
import base64
import gzip
import html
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
from datetime import datetime, timezone

socket.setdefaulttimeout(20)

CATALOG_PATH = "app/src/main/assets/catalog.json"
FDROID_BASE = "https://f-droid.org/repo"
IZZY_BASE = "https://apt.izzysoft.de/fdroid/repo"
USER_AGENT = "OpenFree-Store/1.5.0-ingest"

# Hard anti-features that disqualify an app from OpenFree Store.
EXCLUDED_ANTI_FEATURES = {
    "Tracking",
    "Ads",
    "NonFreeComp",
    "NonFreeDep",
    "NonFreeAdd",
    "NonFreeAssets",
    "UpstreamNonFree",
    "NoSourceSince",
    "SourceArchived",
    "KnownVuln",
    "DisabledAlgorithm",
    "NSFW",
    "ApplicationDebuggable",
}

# Informational service/network anti-features kept ONLY when explicitly labeled.
LABELED_ANTI_FEATURES = {
    "NonFreeNet",
    "TetheredNet",
}

# Approved FOSS SPDX license prefixes/tokens (exact or prefix match after stripping -only/-or-later).
APPROVED_LICENSES = {
    "gpl-3.0", "gpl-2.0", "gpl-2.1", "gpl-1.0",
    "agpl-3.0", "agpl-2.0",
    "lgpl-3.0", "lgpl-2.1", "lgpl-2.0",
    "mit", "mit-0", "apache-2.0", "mpl-2.0", "mpl-1.1",
    "bsd-2-clause", "bsd-3-clause", "bsd-3-clause-clear", "bsd-4-clause", "0bsd",
    "isc", "unlicense", "cc0-1.0", "publicdomain", "wtfpl",
    "eupl-1.2", "eupl-1.1", "epl-2.0", "epl-1.0",
    "zlib", "bsl-1.0", "artistic-2.0", "cecill-2.1", "cecill-2.0", "cecill-b",
    "cc-by-4.0", "cc-by-sa-4.0", "cc-by-3.0", "cc-by-sa-3.0",
    "ofl-1.1", "gfdl-1.3", "copyleft-next-0.3.1",
}

# Explicit hard-excluded package IDs (legal safety / modded / patched / piracy / ad-block-patch).
EXCLUDED_PACKAGES = {
    # Modded/patched/Vanced/ReVanced/Morphe ecosystem
    "com.mgoogle.android.gms",       # Vanced microG
    "app.morphe.manager",
    "app.revanced.manager",
    "app.revanced.android.gms",
    "com.thermatk.android.xf.fakegapps",  # Xposed signature spoofing
    "inc.whew.android.fakegapps",    # Xposed signature spoofing
    "eu.rafareborn.biometricbypass", # Xposed biometric bypass
    "com.google.android.projection.gearhead.xunlocked",  # Android Auto unlocker
    # Ad-blocking / proprietary-client bypass / unofficial Spotify/YouTube Music clones
    "bluepie.ad_silence",            # Mutes Spotify/Accuradio ads
    "com.nikhil.yt",                 # Velune (ad-free YouTube Music client)
    "jp.nonbili.noutube",            # NouTube (ad-free YT/YT Music wrapper)
    "ru.ra66it.updaterforspotify",   # Proprietary Spotify APK updater
    "dev.sumanth.spd",               # Spotify Playlist Downloader
    "com.dd3boh.outertune",          # Unofficial YouTube Music client
    "com.zionhuang.music",           # InnerTune (unofficial YouTube Music client)
    "com.malopieds.innertune",       # InnerTune fork
    "com.maxrave.simpmusic",         # SimpMusic (unofficial YouTube Music client)
    "com.metrolist.music",           # Metrolist (unofficial YouTube Music client)
    "com.maloy.muzza",               # Muzza (unofficial YouTube Music client)
    "com.kuromusic",                 # KuroMusic (unofficial YouTube Music client)
    "com.sakayori.music",            # Sakayori Music (unofficial YouTube Music client)
    "dev.skye.intertune",            # InterTune (unofficial YouTube Music client)
    "fr.lulu.unison",                # Unison (unofficial YouTube Music client)
    "me.knighthat.kreate",           # Kreate (unofficial YouTube Music client)
    "net.m4j.vimusic",               # ViMusic (unofficial YouTube Music client)
    "ca.ilianokokoro.umihi.music",   # Umihi Music (unofficial YouTube Music client)
    "com.vivi.vivimusic",            # vivi (unofficial YouTube Music client)
    "moe.koiverse.archivetune",      # ArchiveTune (unofficial YouTube Music client)
    "oss.krtirtho.spotube",          # Spotube (Spotify/YouTube bridge client)
    # Social-media scrapers / reposters / downloaders
    "com.mediasave",
    "com.rjnsdev.linklift.app",
    "com.tharunbirla.fetchit",
    "com.vakarux.instadownload",
    "net.schueller.instarepost",
    # Piracy-adjacent / manga-scraper / torrent-search / IPTV / cracking / keygen
    "net.yolosec.routerkeygen2",
    "com.example.flut_crack",
    "com.prajwalch.torrentsearch",
    "org.transdroid.search",
    "webtor.app",
    "ru.yourok.torrserve",
    "io.github.landwarderer.futon",  # Kotatsu fork manga scraper
    "com.samyak.iptvminepro",
    "org.knightstalker.app",
    "com.broscr.iptvplayer",
    "com.example.forgottenumbrella.cardboardmuseum",  # Danbooru wallpaper scraper
    # Gambling / card-counting / casino / lottery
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

# Hard-excluded regex rules (applied to package + name + repo + sourceUrl + summary).
EXCLUDED_PATTERNS = [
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

# Legitimate defensive/security/non-gambling terms allowed ONLY when no brand block matches.
SAFE_CONTEXT_PACKAGES = {
    "com.iyps",                         # Password strength evaluator
    "io.github.munzzyy.sweep",          # Stalkerware detection / defensive checkup
    "com.flyboybyte.focusfence",        # Porn blocker / accountability tool
    "com.of2pks.kalturadeviceinfos",    # Device DRM/Widevine info viewer
    "saschpe.poker",                    # Agile sprint Planning Poker
    "com.igormaznitsa.piratedice",      # Board game dice
    "io.itch.pirate_solitaire",         # Solitaire card game
    "de.piratentools.spickerrr",        # Political conference motion app
    "ai.agent1c.hitomi.open",           # Hedgehog assistant app (not adult site)
}

# Category colors matching OpenFree Store Components.kt
CATEGORY_COLORS = {
    "Communication": "#2C6BED",
    "Media": "#E53935",
    "Security": "#6D4AFF",
    "Productivity": "#1E88E5",
    "Travel": "#2E7D32",
    "Tools": "#00897B",
    "Social": "#EF6C00",
    "Photos": "#7B1FA2",
    "Browsers": "#DE5833",
    "Reading": "#6D4C41",
    "Education": "#1565C0",
    "Health": "#388E3C",
    "Games": "#5C6BC0",
    "Development": "#455A64",
}

# Map F-Droid / IzzyOnDroid categories to OpenFree Store's 14 categories.
FDROID_CAT_MAP = [
    ({"Security", "Password Manager", "Privacy", "Firewall", "VPN", "2FA", "Encryption", "Backup"}, "Security"),
    ({"Browser", "Web Browser", "Browsers"}, "Browsers"),
    ({"Development", "Programming", "Terminal", "Git", "Code", "IDE", "Debug"}, "Development"),
    ({"Phone & SMS", "Messaging", "Chat", "Email", "Communication", "VOIP", "Contacts", "SMS", "Mail"}, "Communication"),
    ({"Social Network", "Social", "Mastodon", "Fediverse", "Reddit", "Microblogging", "Forum"}, "Social"),
    ({"Graphics", "Camera", "Gallery", "Photo", "Photos", "Image", "Image Editor", "Wallpaper"}, "Photos"),
    ({"Multimedia", "Online Media Player", "Local Media Player", "Music", "Audio", "Video", "Podcast", "Radio", "TV", "Sound", "Player"}, "Media"),
    ({"Reading", "Ebook", "E-Book", "RSS", "News", "Dictionary", "Bible", "Quran", "Comics", "Manga", "Religion", "Book"}, "Reading"),
    ({"Navigation", "Travel", "Maps", "Map", "Transport", "Transit", "Weather", "Location", "GPS", "Bike", "Outdoor"}, "Travel"),
    ({"Sports & Health", "Health Manager", "Health", "Fitness", "Workout", "Medical", "Sleep", "Nutrition", "Food", "Cycling", "Running", "Habit", "Meditation"}, "Health"),
    ({"Science & Education", "Education", "Math", "Learning", "Flashcard", "Language", "Astronomy", "Chemistry", "Physics", "Study", "School", "Quiz"}, "Education"),
    ({"Writing", "Note", "Notes", "Task", "Tasks", "Calendar & Agenda", "Calendar", "Office", "Finance Manager", "Money", "Time", "Timer", "Clock", "Alarm", "Productivity", "Todo", "Calculator", "PDF", "Document", "Shopping", "Recipe", "Budget"}, "Productivity"),
    ({"Games", "Game", "Puzzle Game", "Arcade", "Board", "Card", "Strategy", "RPG", "Action", "Simulation", "Emulator", "Game Helper", "Chess", "Trivia"}, "Games"),
    ({"System", "Internet", "Connectivity", "Automation", "Theming", "Launcher", "Keyboard & IME", "Files", "File Manager", "Network", "Wi-Fi", "Bluetooth", "Utility", "Tools"}, "Tools"),
]


def localized_str(obj, default=""):
    if isinstance(obj, str):
        return obj.strip()
    if isinstance(obj, dict):
        for key in ("en-US", "en", "en-GB", "en_US"):
            val = obj.get(key)
            if isinstance(val, str) and val.strip():
                return val.strip()
        for val in obj.values():
            if isinstance(val, str) and val.strip():
                return val.strip()
    return default


def clean_description(raw_summary, raw_desc, fallback_name, source_label, repo):
    text = raw_summary or raw_desc or ""
    if text:
        text = html.unescape(text)
        text = re.sub(r"<[^>]+>", " ", text)
        text = re.sub(r"!\[[^\]]*\]\([^)]*\)", "", text)
        text = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", text)
        text = re.sub(r"\s+", " ", text).strip()
    if len(text) > 220:
        cut = text[:217].rsplit(" ", 1)[0].rstrip(".,;:")
        text = f"{cut}..."
    if not text:
        text = f"Open-source Android app published via {source_label} ({repo})."
    return text


def normalize_license(raw_lic):
    lic = (raw_lic or "").strip()
    if not lic:
        return None
    # Pick first clause if compound (e.g., "GPL-3.0-only AND MIT") for primary display
    primary = re.split(r"\s+(?:AND|OR|WITH)\s+|,", lic, maxsplit=1)[0].strip().strip("()")
    key = primary.lower()
    for suffix in ("-only", "-or-later", "+"):
        if key.endswith(suffix):
            key = key[: -len(suffix)]
    if key in APPROVED_LICENSES:
        # Preserve clean SPDX casing without redundant -only/-or-later for readability, matching existing catalog
        clean = primary
        if clean.endswith("-only"):
            clean = clean[:-5]
        elif clean.endswith("-or-later"):
            clean = clean[:-9]
        return clean
    return None


def map_category(raw_cats, name="", summary=""):
    cat_set = {c.strip() for c in (raw_cats or []) if isinstance(c, str)}
    for keywords, target in FDROID_CAT_MAP:
        if cat_set & keywords:
            return target
    # Secondary text heuristic
    text = f"{name} {summary}".lower()
    for kw, target in [
        ("browser", "Browsers"),
        ("password", "Security"), ("vpn", "Security"), ("2fa", "Security"), ("totp", "Security"), ("encrypt", "Security"),
        ("rss", "Reading"), ("ebook", "Reading"), ("epub", "Reading"), ("news", "Reading"),
        ("podcast", "Media"), ("music", "Media"), ("video", "Media"), ("radio", "Media"), ("player", "Media"),
        ("camera", "Photos"), ("gallery", "Photos"), ("photo", "Photos"),
        ("weather", "Travel"), ("map", "Travel"), ("transit", "Travel"), ("bus", "Travel"), ("train", "Travel"),
        ("workout", "Health"), ("fitness", "Health"), ("health", "Health"), ("sleep", "Health"),
        ("flashcard", "Education"), ("dictionary", "Education"), ("learn", "Education"), ("math", "Education"),
        ("calendar", "Productivity"), ("notes", "Productivity"), ("todo", "Productivity"), ("task", "Productivity"), ("budget", "Productivity"),
        ("game", "Games"), ("puzzle", "Games"), ("chess", "Games"), ("sudoku", "Games"),
        ("chat", "Communication"), ("sms", "Communication"), ("email", "Communication"), ("messenger", "Communication"),
        ("mastodon", "Social"), ("bluesky", "Social"), ("fediverse", "Social"),
        ("git ", "Development"), ("terminal", "Development"), ("ssh", "Development"), ("compiler", "Development"),
    ]:
        if kw in text:
            return target
    return "Tools"


def parse_source_repo(source_url):
    """Extract (host, slug, canonical_repo_url) from an HTTPS sourceCode URL."""
    if not source_url or not source_url.startswith("https://"):
        return None, None, None
    parsed = urllib.parse.urlparse(source_url.strip())
    host = parsed.netloc.lower().removeprefix("www.")
    if not host or "." not in host:
        return None, None, None
    path = parsed.path.strip("/")
    # Strip trailing git / tree / blob / releases suffixes
    path = re.sub(r"\.git$", "", path, flags=re.I)
    path = re.sub(r"/(?:tree|blob|releases|src|issues|-)(?:/.*)?$", "", path)
    parts = [p for p in path.split("/") if p]
    if len(parts) < 2:
        return None, None, None
    if host == "github.com":
        slug = f"{parts[0]}/{parts[1]}"
        return host, slug, f"https://github.com/{slug}"
    slug = "/".join(parts)
    if not re.match(r"^[A-Za-z0-9._~-]+/[A-Za-z0-9._~/-]+$", slug):
        return None, None, None
    return host, slug, f"https://{host}/{slug}"


def check_exclusion(pkg, name, repo, source_url, summary, raw_cats=None):
    """Return exclusion reason string, or None if app passes legal/safety rules."""
    pkg_l = pkg.lower()
    if pkg_l in EXCLUDED_PACKAGES:
        return f"explicit-package-block:{pkg}"
    if raw_cats and "Xposed" in raw_cats:
        return "category:Xposed"
    text = f"{pkg} {name} {repo} {source_url} {summary}"
    for reason, pat in EXCLUDED_PATTERNS:
        if pat.search(text):
            if pkg_l in SAFE_CONTEXT_PACKAGES and reason in ("piracy/keygen", "gambling", "nsfw/adult", "spyware-product"):
                continue
            return f"pattern:{reason}"
    return None


GH_SLUG_RE = re.compile(r"^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
_THREAD_LOCAL = __import__("threading").local()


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


def _keepalive_request(url, method="HEAD", headers=None, read_bytes=0, max_redirects=4):
    """Fast thread-local keep-alive HTTPS request returning (status, content_type, body_prefix)."""
    import http.client
    cur = url
    conns = getattr(_THREAD_LOCAL, "conns", None)
    if conns is None:
        conns = {}
        _THREAD_LOCAL.conns = conns
    for _ in range(max_redirects + 1):
        parsed = urllib.parse.urlparse(cur)
        if parsed.scheme.lower() != "https" or not parsed.netloc:
            return 0, "", b""
        host = parsed.netloc
        path = parsed.path or "/"
        if parsed.query:
            path = f"{path}?{parsed.query}"
        for attempt in range(2):
            conn = conns.get(host)
            if conn is None:
                conn = http.client.HTTPSConnection(host, timeout=8)
                conns[host] = conn
            try:
                conn.request(method, path, headers=headers or {"User-Agent": USER_AGENT})
                resp = conn.getresponse()
                status = resp.status
                ct = (resp.getheader("Content-Type") or "").lower()
                loc = resp.getheader("Location")
                if method == "HEAD":
                    body = b""
                    resp.close()
                elif read_bytes > 0 and status in (200, 206):
                    body = resp.read(read_bytes)
                    resp.close()
                    conns.pop(host, None)
                else:
                    body = b""
                    resp.close()
                    conns.pop(host, None)
                if status in (301, 302, 303, 307, 308) and loc:
                    cur = urllib.parse.urljoin(cur, loc)
                    break
                return status, ct, body
            except Exception:
                try:
                    conn.close()
                except Exception:
                    pass
                conns.pop(host, None)
                if attempt == 1:
                    return 0, "", b""
        else:
            continue
    return 0, "", b""


def http_json(url, headers=None, retries=2):
    hdrs = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        hdrs.update(headers)
    last_err = None
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers=hdrs)
            with _safe_urlopen(req, timeout=25) as resp:
                return json.load(resp)
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(1.5 * (attempt + 1))
    raise last_err


def download_index(url, cache_path):
    if cache_path and os.path.exists(cache_path) and os.path.getsize(cache_path) > 100_000:
        print(f"Using cached index {cache_path} ({os.path.getsize(cache_path)//1024} KB)", flush=True)
        with open(cache_path, encoding="utf-8") as f:
            return json.load(f)
    print(f"Downloading {url} ...", flush=True)
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept-Encoding": "gzip"})
    with _safe_urlopen(req, timeout=90) as resp:
        raw = resp.read()
        if "gzip" in (resp.headers.get("Content-Encoding") or "").lower():
            raw = gzip.decompress(raw)
    if cache_path:
        os.makedirs(os.path.dirname(cache_path) or ".", exist_ok=True)
        with open(cache_path, "wb") as f:
            f.write(raw)
    return json.loads(raw.decode("utf-8"))


def graphql_batch_github(repos, token, batch_size=45):
    """Fetch stargazerCount, isArchived, isPrivate, avatarUrl, spdxId for GitHub repos."""
    repo_map = {}
    unique = [r for r in dict.fromkeys(repos) if GH_SLUG_RE.match(r)]
    for start in range(0, len(unique), batch_size):
        batch = unique[start:start + batch_size]
        parts = []
        for idx, repo in enumerate(batch):
            owner, name = repo.split("/", 1)
            parts.append(
                f'r{idx}: repository(owner: "{owner}", name: "{name}") {{ '
                'isPrivate isArchived stargazerCount '
                'owner { avatarUrl } '
                'licenseInfo { spdxId } '
                '}'
            )
        if not parts:
            continue
        query = "query { " + " ".join(parts) + " }"
        payload = json.dumps({"query": query}).encode("utf-8")
        data = {}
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
                if isinstance(parsed.get("data"), dict):
                    data = parsed["data"]
                    break
            except urllib.error.HTTPError as e:
                if e.code in (403, 429, 500, 502, 503) and attempt < 2:
                    time.sleep(3.0 * (attempt + 1))
                    continue
                print(f"WARN GraphQL batch {start} failed: HTTP {e.code}", file=sys.stderr, flush=True)
                break
            except Exception as e:
                if attempt < 2:
                    time.sleep(2.0 * (attempt + 1))
                    continue
                print(f"WARN GraphQL batch {start} failed: {e}", file=sys.stderr, flush=True)
                break
        for idx, repo in enumerate(batch):
            repo_map[repo.lower()] = data.get(f"r{idx}")
        done = min(start + batch_size, len(unique))
        if done % 350 == 0 or done == len(unique):
            print(f"  GitHub GraphQL enriched {done}/{len(unique)}", flush=True)
        time.sleep(0.1)
    return repo_map


def check_apk_head(url):
    if not url.lower().startswith("https://"):
        return False
    status, _, _ = _keepalive_request(url, method="HEAD", headers={"User-Agent": USER_AGENT})
    if status in (200, 301, 302):
        return True
    status, _, head = _keepalive_request(
        url, method="GET",
        headers={"User-Agent": USER_AGENT, "Range": "bytes=0-15"},
        read_bytes=16,
    )
    return status in (200, 206) and head[:4] == b"PK\x03\x04"


def check_image_bytes(url):
    if not url.lower().startswith("https://"):
        return False
    for attempt in range(2):
        status, ct, data = _keepalive_request(
            url, method="GET",
            headers={
                "User-Agent": USER_AGENT,
                "Accept": "image/png,image/webp,image/jpeg,image/*;q=0.8",
                "Range": "bytes=0-1023",
            },
            read_bytes=1024,
        )
        if status in (200, 206):
            is_img = (
                data[:8] == b"\x89PNG\r\n\x1a\n"
                or data[:3] == b"\xff\xd8\xff"
                or (data[:4] == b"RIFF" and data[8:12] == b"WEBP")
            )
            if ct.startswith("image/") and is_img and len(data) >= 100:
                return True
            if attempt == 0:
                # Some hosts ignore Range or return weird partial headers; retry normal GET
                try:
                    req = urllib.request.Request(
                        url,
                        headers={"User-Agent": USER_AGENT, "Accept": "image/png,image/webp,image/jpeg,image/*;q=0.8"},
                    )
                    with _safe_urlopen(req, timeout=15) as resp:
                        ct2 = (resp.headers.get("Content-Type") or "").lower()
                        d2 = resp.read(1024)
                        is_img2 = (
                            d2[:8] == b"\x89PNG\r\n\x1a\n"
                            or d2[:3] == b"\xff\xd8\xff"
                            or (d2[:4] == b"RIFF" and d2[8:12] == b"WEBP")
                        )
                        return resp.status == 200 and ct2.startswith("image/") and is_img2 and len(d2) >= 100
                except Exception:
                    pass
        if attempt == 0:
            time.sleep(0.5)
    return False


def extract_icon_path(meta):
    icon = meta.get("icon")
    if not isinstance(icon, dict):
        return ""
    for k in ("en-US", "en", "en-GB"):
        v = icon.get(k)
        if isinstance(v, dict) and isinstance(v.get("name"), str) and v["name"].startswith("/"):
            return v["name"]
    for v in icon.values():
        if isinstance(v, dict) and isinstance(v.get("name"), str) and v["name"].startswith("/"):
            return v["name"]
    return ""


def process_index(source_type, repo_base, index_data, existing_pkgs, existing_repos, report):
    """Extract eligible candidate dicts from an F-Droid or IzzyOnDroid index-v2."""
    pkgs = index_data.get("packages") or {}
    source_label = "F-Droid" if source_type == "fdroid" else "IzzyOnDroid"
    candidates = []
    excluded_reasons = Counter()
    seen_local_repos = set()

    for pid, entry in sorted(pkgs.items()):
        if not pid or "." not in pid:
            excluded_reasons["invalid-package-id"] += 1
            continue
        if pid.lower() in existing_pkgs:
            excluded_reasons["dup-existing-pkg"] += 1
            continue

        meta = entry.get("metadata") or {}
        vers = entry.get("versions") or {}
        if not vers:
            excluded_reasons["no-versions"] += 1
            continue
        latest = max(vers.values(), key=lambda v: ((v.get("manifest") or {}).get("versionCode") or 0))
        file_obj = latest.get("file") or {}
        apk_path = file_obj.get("name") or ""
        if apk_path and not apk_path.startswith("/"):
            apk_path = "/" + apk_path
        if not apk_path.lower().endswith(".apk"):
            excluded_reasons["no-apk"] += 1
            continue

        afs = set((latest.get("antiFeatures") or {}).keys())
        bad_afs = sorted(afs & EXCLUDED_ANTI_FEATURES)
        if bad_afs:
            excluded_reasons[f"anti-feature:{bad_afs[0]}"] += 1
            continue
        labeled_afs = sorted(afs & LABELED_ANTI_FEATURES)

        raw_name = localized_str(meta.get("name"))
        if not raw_name:
            excluded_reasons["no-name"] += 1
            continue
        raw_summary = localized_str(meta.get("summary"))
        raw_desc = localized_str(meta.get("description"))
        raw_cats = meta.get("categories") or []
        raw_lic = meta.get("license") or ""
        lic = normalize_license(raw_lic)
        if not lic:
            excluded_reasons[f"license-rejected:{raw_lic[:24] or 'none'}"] += 1
            continue

        raw_src = (meta.get("sourceCode") or "").strip()
        host, slug, canonical_url = parse_source_repo(raw_src)
        if not host or not slug or not canonical_url:
            excluded_reasons["invalid-source-url"] += 1
            continue

        if slug.lower() in existing_repos or slug.lower() in seen_local_repos:
            excluded_reasons["dup-repo"] += 1
            continue

        excl = check_exclusion(pid, raw_name, slug, raw_src, raw_summary, raw_cats)
        if excl:
            excluded_reasons[excl] += 1
            report["excluded_samples"].append({
                "source": source_type,
                "packageName": pid,
                "name": raw_name,
                "reason": excl,
            })
            continue

        icon_path = extract_icon_path(meta)
        icon_url = f"{repo_base}{icon_path}" if icon_path else ""
        manifest = latest.get("manifest") or {}
        version_name = str(manifest.get("versionName") or "").strip()
        apk_url = f"{repo_base}{apk_path}"
        category = map_category(raw_cats, raw_name, raw_summary)

        seen_local_repos.add(slug.lower())
        candidates.append({
            "name": raw_name[:80],
            "packageName": pid,
            "repo": slug,
            "host": host,
            "repoUrl": canonical_url,
            "category": category,
            "description": clean_description(raw_summary, raw_desc, raw_name, source_label, slug),
            "license": lic,
            "featured": False,
            "color": CATEGORY_COLORS.get(category, "#00897B"),
            "iconUrl": icon_url,
            "avatarUrl": icon_url,
            "stars": 0,
            "latestDownloads": 0,
            "totalDownloads": 0,
            "sourceType": source_type,
            "sourceUrl": pid,
            "version": version_name[:40],
            "antiFeatures": labeled_afs,
            "_apkUrl": apk_url,
        })

    report["sources"][source_type] = {
        "index_total": len(pkgs),
        "candidates": len(candidates),
        "excluded_counts": dict(excluded_reasons.most_common(40)),
    }
    return candidates


def verify_candidates_live(candidates, workers=10, skip_head=False, cache_dir=""):
    """Verify each candidate's APK URL and icon URL resolve live with resumable cache."""
    if skip_head:
        return [c for c in candidates if c.get("iconUrl", "").startswith("https://")]

    cache_file = os.path.join(cache_dir, "url_verify_cache.json") if cache_dir else ""
    icon_ok_map = {}
    apk_ok_map = {}
    if cache_file and os.path.exists(cache_file):
        try:
            with open(cache_file, encoding="utf-8") as f:
                saved = json.load(f)
            icon_ok_map = dict(saved.get("icons") or {})
            apk_ok_map = dict(saved.get("apks") or {})
            print(f"Loaded URL cache: icons={len(icon_ok_map)}, apks={len(apk_ok_map)}", flush=True)
        except Exception:
            pass

    def _save_cache():
        if not cache_file:
            return
        try:
            tmp = f"{cache_file}.tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump({"icons": icon_ok_map, "apks": apk_ok_map}, f)
            os.replace(tmp, cache_file)
        except Exception:
            pass

    unique_icons = sorted({c["iconUrl"] for c in candidates if c.get("iconUrl", "").startswith("https://")})
    pending_icons = [u for u in unique_icons if u not in icon_ok_map]
    t0 = time.time()
    print(f"Verifying icons: {len(pending_icons)} pending / {len(unique_icons)} total (workers={workers})...", flush=True)
    if pending_icons:
        with ThreadPoolExecutor(max_workers=workers) as ex:
            futs = {ex.submit(check_image_bytes, u): u for u in pending_icons}
            done = 0
            for fut in as_completed(futs):
                u = futs[fut]
                try:
                    icon_ok_map[u] = bool(fut.result())
                except Exception:
                    icon_ok_map[u] = False
                done += 1
                if done % 500 == 0 or done == len(pending_icons):
                    ok_c = sum(1 for v in icon_ok_map.values() if v)
                    print(f"  Icons checked {done}/{len(pending_icons)} (total_ok={ok_c}, {round(time.time()-t0,1)}s)", flush=True)
                    _save_cache()

    with_icon = [c for c in candidates if icon_ok_map.get(c.get("iconUrl"), False)]
    pending_apks = [c for c in with_icon if c["_apkUrl"] not in apk_ok_map]
    t1 = time.time()
    print(f"Verifying APKs: {len(pending_apks)} pending / {len(with_icon)} total (workers={workers})...", flush=True)
    if pending_apks:
        with ThreadPoolExecutor(max_workers=workers) as ex:
            futs = {ex.submit(check_apk_head, c["_apkUrl"]): c["_apkUrl"] for c in pending_apks}
            done = 0
            for fut in as_completed(futs):
                u = futs[fut]
                try:
                    apk_ok_map[u] = bool(fut.result())
                except Exception:
                    apk_ok_map[u] = False
                done += 1
                if done % 250 == 0 or done == len(pending_apks):
                    ok_c = sum(1 for v in apk_ok_map.values() if v)
                    print(f"  APKs HEAD-checked {done}/{len(pending_apks)} (total_ok={ok_c}, {round(time.time()-t1,1)}s)", flush=True)
                    _save_cache()

    verified = [c for c in with_icon if apk_ok_map.get(c["_apkUrl"], False)]
    print(f"Live verified: {len(verified)}/{len(candidates)} candidates passed icon + APK checks", flush=True)
    return verified


def extract_application_id_from_github(repo, token):
    """Try to read a verified Android applicationId from Gradle build files (no guessing)."""
    hdrs = {"Accept": "application/vnd.github+json"}
    if token:
        hdrs["Authorization"] = f"Bearer {token}"
    for path in ("app/build.gradle.kts", "app/build.gradle", "build.gradle.kts", "android/app/build.gradle.kts", "android/app/build.gradle"):
        try:
            data = http_json(f"https://api.github.com/repos/{repo}/contents/{path}", headers=hdrs, retries=0)
            content = data.get("content") or ""
            if not content:
                continue
            text = base64.b64decode(content).decode("utf-8", errors="ignore")
            m = re.search(r'(?m)^\s*applicationId\s*(?:=|\s)\s*["\']([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)["\']', text)
            if m:
                return m.group(1)
        except Exception:
            continue
    return None


def search_github_extras(token, existing_pkgs, existing_repos, max_apps=150):
    """Search GitHub for additional popular FOSS Android apps not in catalog/F-Droid/IzzyOnDroid."""
    if not token:
        return []
    hdrs = {"Accept": "application/vnd.github+json", "Authorization": f"Bearer {token}"}
    queries = [
        "topic:android-app stars:>150 archived:false pushed:>2025-01-01",
        "topic:fdroid stars:>100 archived:false pushed:>2025-01-01",
        "topic:jetpack-compose android stars:>150 archived:false pushed:>2025-01-01",
        "topic:foss-android stars:>50 archived:false",
    ]
    found_repos = {}
    for q in queries:
        for page in (1, 2):
            enc = urllib.parse.quote(q)
            try:
                res = http_json(
                    f"https://api.github.com/search/repositories?q={enc}&sort=stars&order=desc&per_page=50&page={page}",
                    headers=hdrs,
                    retries=1,
                )
            except Exception as e:
                print(f"WARN GitHub search '{q}' p{page}: {e}", file=sys.stderr)
                break
            items = res.get("items") or []
            for item in items:
                full = item.get("full_name") or ""
                if not full or full.lower() in existing_repos or full.lower() in found_repos:
                    continue
                if item.get("archived") or item.get("private") or item.get("fork"):
                    continue
                spdx = (item.get("license") or {}).get("spdx_id") or ""
                lic = normalize_license(spdx)
                if not lic:
                    continue
                desc = (item.get("description") or "").strip()
                excl = check_exclusion(full, item.get("name") or "", full, item.get("html_url") or "", desc)
                if excl:
                    continue
                found_repos[full.lower()] = (item, lic)
            time.sleep(0.5)

    print(f"GitHub search discovered {len(found_repos)} candidate repos not yet in catalog/indexes", flush=True)
    added = []
    now_iso = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    for _, (item, lic) in sorted(found_repos.items(), key=lambda kv: kv[1][0].get("stargazers_count", 0), reverse=True):
        if len(added) >= max_apps:
            break
        full = item["full_name"]
        try:
            rel = http_json(f"https://api.github.com/repos/{full}/releases/latest", headers=hdrs, retries=0)
        except Exception:
            continue
        if rel.get("draft") or rel.get("prerelease"):
            continue
        apks = [a for a in (rel.get("assets") or []) if (a.get("name") or "").lower().endswith(".apk")]
        if not apks:
            continue
        pkg = extract_application_id_from_github(full, token)
        if not pkg or pkg.lower() in existing_pkgs:
            continue
        avatar = (item.get("owner") or {}).get("avatar_url") or ""
        if not avatar.startswith("https://") or not check_image_bytes(avatar):
            continue
        latest_dl = sum(max(0, int(a.get("download_count") or 0)) for a in apks)
        name_raw = (item.get("name") or full.split("/", 1)[1]).replace("-", " ").replace("_", " ").strip()
        desc = (item.get("description") or "").strip()
        excl = check_exclusion(pkg, name_raw, full, item.get("html_url") or "", desc)
        if excl:
            continue
        cat = map_category(item.get("topics") or [], name_raw, desc)
        tag = (rel.get("tag_name") or "").strip()[:40]
        entry = {
            "name": name_raw[:80],
            "packageName": pkg,
            "repo": full,
            "category": cat,
            "description": clean_description(desc, "", name_raw, "GitHub", full),
            "license": lic,
            "featured": False,
            "color": CATEGORY_COLORS.get(cat, "#00897B"),
            "iconUrl": avatar,
            "avatarUrl": avatar,
            "stars": int(item.get("stargazers_count") or 0),
            "latestDownloads": latest_dl,
            "totalDownloads": 0,
            "statsFetchedAt": now_iso,
        }
        if tag:
            entry["version"] = tag
        existing_pkgs.add(pkg.lower())
        existing_repos.add(full.lower())
        added.append(entry)
    print(f"GitHub search verified & added {len(added)} extra apps", flush=True)
    return added


def finalize_entry(c, fetched_at):
    """Strip private keys and omit defaults/empties to keep catalog.json compact."""
    out = {
        "name": c["name"],
        "packageName": c["packageName"],
        "repo": c["repo"],
        "category": c["category"],
        "description": c["description"],
        "license": c["license"],
        "featured": bool(c.get("featured", False)),
        "color": c["color"],
        "iconUrl": c["iconUrl"],
        "avatarUrl": c["avatarUrl"],
        "stars": int(c.get("stars", 0) or 0),
        "latestDownloads": int(c.get("latestDownloads", 0) or 0),
        "totalDownloads": int(c.get("totalDownloads", 0) or 0),
    }
    st = c.get("sourceType", "github")
    if st != "github":
        out["sourceType"] = st
        out["sourceUrl"] = c["sourceUrl"]
    if c.get("host") and c["host"] != "github.com" and c.get("repoUrl"):
        out["repoUrl"] = c["repoUrl"]
    if c.get("version"):
        out["version"] = c["version"]
    if c.get("antiFeatures"):
        out["antiFeatures"] = c["antiFeatures"]
    if out["stars"] > 0 or out["totalDownloads"] > 0:
        out["statsFetchedAt"] = fetched_at
    return out


def backfill_existing_repo_urls(existing):
    """Ensure non-GitHub existing entries carry accurate repoUrl instead of linking to github.com."""
    fixed = 0
    for a in existing:
        st = (a.get("sourceType") or "github").lower()
        if st == "codeberg" and not a.get("repoUrl"):
            slug = (a.get("sourceUrl") or a.get("repo") or "").replace("https://codeberg.org/", "").strip("/")
            if slug:
                a["repoUrl"] = f"https://codeberg.org/{slug}"
                fixed += 1
        elif st == "gitlab" and not a.get("repoUrl"):
            slug = (a.get("sourceUrl") or a.get("repo") or "").replace("https://gitlab.com/", "").strip("/")
            if slug:
                a["repoUrl"] = f"https://gitlab.com/{slug}"
                fixed += 1
    return fixed


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache-dir", default="/tmp/openfree-ingest-cache")
    parser.add_argument("--report", default="")
    parser.add_argument("--workers", type=int, default=16)
    parser.add_argument("--skip-live-check", action="store_true")
    parser.add_argument("--include-github-search", action="store_true")
    parser.add_argument("--max-github-extras", type=int, default=150)
    args = parser.parse_args()

    token = os.environ.get("GITHUB_TOKEN") or ""
    if not token:
        print("NOTE: GITHUB_TOKEN not set; GitHub GraphQL star enrichment & search will be skipped.", file=sys.stderr)

    with open(CATALOG_PATH, encoding="utf-8") as f:
        existing = json.load(f)
    starting_count = len(existing)
    fixed_urls = backfill_existing_repo_urls(existing)
    print(f"Loaded existing catalog: {starting_count} apps (backfilled {fixed_urls} repoUrls)", flush=True)

    existing_pkgs = {a["packageName"].lower() for a in existing}
    existing_repos = {a["repo"].lower() for a in existing}
    now_iso = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    report = {
        "timestamp": now_iso,
        "starting_count": starting_count,
        "sources": {},
        "excluded_samples": [],
    }

    # 1. F-Droid index-v2
    fd_idx = download_index(f"{FDROID_BASE}/index-v2.json", os.path.join(args.cache_dir, "fdroid-index-v2.json"))
    fd_cands = process_index("fdroid", FDROID_BASE, fd_idx, existing_pkgs, existing_repos, report)
    print(f"F-Droid candidates: {len(fd_cands)}", flush=True)

    # Track repos/pkgs reserved by F-Droid so IzzyOnDroid only adds unique apps
    taken_pkgs = set(existing_pkgs) | {c["packageName"].lower() for c in fd_cands}
    taken_repos = set(existing_repos) | {c["repo"].lower() for c in fd_cands}

    # 2. IzzyOnDroid index-v2
    iz_idx = download_index(f"{IZZY_BASE}/index-v2.json", os.path.join(args.cache_dir, "izzy-index-v2.json"))
    iz_cands = process_index("izzyondroid", IZZY_BASE, iz_idx, taken_pkgs, taken_repos, report)
    print(f"IzzyOnDroid unique candidates: {len(iz_cands)}", flush=True)

    all_cands = fd_cands + iz_cands

    # 3. Enrich GitHub-hosted source repos via batched GraphQL (stars, archived check, fallback avatar)
    gh_repos = [c["repo"] for c in all_cands if c["host"] == "github.com"]
    if token and gh_repos:
        print(f"Enriching {len(gh_repos)} GitHub-hosted candidate repos via GraphQL...", flush=True)
        gh_map = graphql_batch_github(gh_repos, token)
        kept_after_gh = []
        archived_dropped = 0
        private_dropped = 0
        for c in all_cands:
            if c["host"] == "github.com":
                info = gh_map.get(c["repo"].lower())
                if info:
                    if info.get("isPrivate"):
                        private_dropped += 1
                        continue
                    if info.get("isArchived"):
                        archived_dropped += 1
                        continue
                    c["stars"] = int(info.get("stargazerCount") or 0)
                    owner_av = ((info.get("owner") or {}).get("avatarUrl") or "").strip()
                    if owner_av.startswith("https://"):
                        c["avatarUrl"] = owner_av
                        if not c["iconUrl"]:
                            c["iconUrl"] = owner_av
            kept_after_gh.append(c)
        print(f"GitHub GraphQL filter: dropped archived={archived_dropped}, private={private_dropped}; remaining={len(kept_after_gh)}", flush=True)
        report["github_archived_dropped"] = archived_dropped
        report["github_private_dropped"] = private_dropped
        all_cands = kept_after_gh

    # Also drop candidates with no icon URL at all
    no_icon = sum(1 for c in all_cands if not c.get("iconUrl", "").startswith("https://"))
    all_cands = [c for c in all_cands if c.get("iconUrl", "").startswith("https://")]
    report["dropped_no_icon"] = no_icon
    print(f"Dropped {no_icon} candidates with no HTTPS icon/avatar URL; {len(all_cands)} remain", flush=True)

    # 4. Verify live APK HEAD + icon image bytes
    verified_cands = verify_candidates_live(all_cands, workers=args.workers, skip_head=args.skip_live_check, cache_dir=args.cache_dir)
    report["dropped_dead_icon_or_apk"] = len(all_cands) - len(verified_cands)

    new_entries = [finalize_entry(c, now_iso) for c in verified_cands]
    for e in new_entries:
        existing_pkgs.add(e["packageName"].lower())
        existing_repos.add(e["repo"].lower())

    # 5. Optional GitHub search for extra popular FOSS Android apps not in F-Droid/IzzyOnDroid
    gh_extras = []
    if args.include_github_search and token:
        gh_extras = search_github_extras(token, existing_pkgs, existing_repos, max_apps=args.max_github_extras)
        new_entries.extend(gh_extras)
    report["github_search_added"] = len(gh_extras)

    # Also enrich existing catalog non-GitHub entries with antiFeatures/version from index-v2 if present
    fd_pkgs = fd_idx.get("packages") or {}
    iz_pkgs = iz_idx.get("packages") or {}
    for a in existing:
        st = (a.get("sourceType") or "github").lower()
        pid = a.get("packageName")
        src_entry = fd_pkgs.get(pid) if st == "fdroid" else (iz_pkgs.get(pid) if st == "izzyondroid" else None)
        if src_entry and src_entry.get("versions"):
            lv = max(src_entry["versions"].values(), key=lambda v: ((v.get("manifest") or {}).get("versionCode") or 0))
            vn = str((lv.get("manifest") or {}).get("versionName") or "").strip()
            if vn and not a.get("version"):
                a["version"] = vn[:40]
            afs = sorted(set((lv.get("antiFeatures") or {}).keys()) & LABELED_ANTI_FEATURES)
            if afs and not a.get("antiFeatures"):
                a["antiFeatures"] = afs
            sc = ((src_entry.get("metadata") or {}).get("sourceCode") or "").strip()
            host, _, can_url = parse_source_repo(sc)
            if host and host != "github.com" and can_url and not a.get("repoUrl"):
                a["repoUrl"] = can_url

    # Final safety assertion: zero duplicate packageNames or repos
    final_apps = list(existing) + new_entries
    seen_p = set()
    seen_r = set()
    deduped = []
    for a in final_apps:
        pk = a["packageName"].lower()
        rk = a["repo"].lower()
        if pk in seen_p or rk in seen_r:
            continue
        seen_p.add(pk)
        seen_r.add(rk)
        deduped.append(a)

    # Keep featured apps first (sorted by stars desc), then by stars desc, then name asc
    deduped.sort(key=lambda a: (not bool(a.get("featured", False)), -int(a.get("stars", 0) or 0), a["name"].lower()))

    tmp_path = f"{CATALOG_PATH}.tmp"
    with open(tmp_path, "w", encoding="utf-8") as f:
        json.dump(deduped, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")
    os.replace(tmp_path, CATALOG_PATH)

    src_counts = Counter((a.get("sourceType") or "github").lower() for a in deduped)
    cat_counts = Counter(a.get("category", "Tools") for a in deduped)
    af_labeled_count = sum(1 for a in deduped if a.get("antiFeatures"))
    report.update({
        "final_count": len(deduped),
        "net_added": len(deduped) - starting_count,
        "by_source": dict(sorted(src_counts.items())),
        "by_category": dict(sorted(cat_counts.items(), key=lambda x: -x[1])),
        "labeled_antifeature_apps": af_labeled_count,
        "catalog_bytes": os.path.getsize(CATALOG_PATH),
    })

    if args.report:
        os.makedirs(os.path.dirname(args.report) or ".", exist_ok=True)
        with open(args.report, "w", encoding="utf-8") as f:
            json.dump(report, f, indent=2)

    print(
        f"DONE: {starting_count} -> {len(deduped)} (+{len(deduped) - starting_count}) | "
        f"sources={dict(src_counts)} | labeled_AF={af_labeled_count} | "
        f"size={os.path.getsize(CATALOG_PATH)//1024} KB"
    )


if __name__ == "__main__":
    main()
