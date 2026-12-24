#!/usr/bin/env python3
"""Write meetube.json, the manifest the in-app updater reads (Settings -> About -> Check for updates).

Format (SharedModules appupdatechecker2, UpdateManifest): a "package" object with the download
links, one list per ABI ("downloadUrlList_<Build.SUPPORTED_ABIS[0]>") plus "downloadUrlList" for any
other ABI, each with the size of its file in bytes ("downloadSize_<abi>", "downloadSize" - the update
screen shows it before anything is downloaded), and one object per version name with its
versionCode and changelog lines ("changelog", "changelog_<language>"). The app offers the highest
versionCode and shows the changelog of every listed version newer than the installed one. Every
top-level key but "package" is read as a version, so new fields must go inside "package".

The changelog lines are the bold lead of each bullet of CHANGELOG.md, from the newest few versions,
in every language the app ships (issue #324). A CHANGELOG.<language>.md (CHANGELOG.es.md) gives a
language its own lines; the others get CHANGELOG.md through Google Translate, and a language the
translator fails falls back to English in the app. Usage (release.yml runs it on the built APKs):

    tools/update_manifest.py --tag v1.10.3 --dist dist --out dist/meetube.json
"""
import argparse
import hashlib
import json
import pathlib
import re
import sys
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
REPO = "yashoncode/meetube"
# x86_64 and anything else get the universal APK (arm64-v8a + armeabi-v7a), the README's "not sure"
# file: x86_64 devices run it through ARM translation. One without translation had no release APK
# to install in the first place (the x86 one runs only where 32-bit x86 is also supported).
ABIS = ["arm64-v8a", "armeabi-v7a", "x86"]
SKIP_SECTIONS = re.compile(r"still limited|behind the scenes|todav[ií]a limitad|sigue limitad|entre bastidores",
                           re.IGNORECASE)
MAX_LINES_PER_VERSION = 6
BRAND = re.compile(r"\bMee(?:Tune|Tube)\w*")  # MeeTune, MeeTuneMix, MeeTube: never translated
# The last line of the newest version's notes in the update sheet and "What's new".
SUPPORT_LINES = {
    "en": "If MeeTube makes your day a little better, please consider buying me a coffee (sudo brew coffee in About). "
          "It keeps the updates coming. No pressure at all, thank you for being here ❤️",
    "es": "Si MeeTube te alegra un poco el día, considera invitarme a un café (sudo brew coffee en Acerca de). "
          "Así siguen llegando las actualizaciones. Sin ninguna presión, gracias por estar aquí ❤️",
}


def app_languages():
    """{manifest key: Google Translate code} for each values-<language> folder of the app. The key is
    what the updater looks up (Locale.getLanguage(), and "zh-TW" for Traditional Chinese)."""
    languages = {}
    for folder in (ROOT / "mobile" / "src" / "stmobile" / "res").glob("values-*"):
        m = re.fullmatch(r"values-([a-z]{2})(?:-r([A-Z]{2}))?", folder.name)
        if not m:
            continue  # values-night, values-sw600dp, values-v27
        language, region = m.groups()
        if language == "zh":
            key = "zh-TW" if region in ("TW", "HK") else "zh"
            languages[key] = "zh-TW" if key == "zh-TW" else "zh-CN"
        else:
            languages[language] = language
    return languages


def translate(lines, target):
    """lines in target, one for one, or None when Google Translate fails or merges lines."""
    # The names go through as __0__, __1__: translated, MeeTune came back "MeetTune" in Spanish and
    # "PoznajTuneMix" in Polish.
    names = []

    def hide(match):
        names.append(match.group(0))
        return f"__{len(names) - 1}__"

    text = "\n".join(BRAND.sub(hide, line) for line in lines)
    request = urllib.request.Request(
        "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&dt=t&tl=" + target,
        data=urllib.parse.urlencode({"q": text}).encode(),
        headers={"Content-Type": "application/x-www-form-urlencoded;charset=UTF-8",
                 # a script's own agent is sent to a captcha page, a browser's is not
                 "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                               "Chrome/130.0 Safari/537.36"})
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            reply = json.load(response)
        out = "".join(part[0] for part in reply[0] if part[0]).split("\n")
    except Exception as e:  # the release must not fail on a translation
        print(f"warning: no {target} changelog: {e!r}", file=sys.stderr)
        return None
    out = [line.strip() for line in out]
    if len(out) != len(lines) or not all(out):
        print(f"warning: no {target} changelog: {len(out)} lines for {len(lines)}", file=sys.stderr)
        return None
    joined = "\n".join(out)
    if any(f"__{i}__" not in joined for i in range(len(names))):
        print(f"warning: no {target} changelog: a name was lost", file=sys.stderr)
        return None
    return re.sub(r"__(\d+)__", lambda m: names[int(m.group(1))], joined).split("\n")


def version_code(name):
    major, minor, patch = (int(p) for p in name.split("."))
    return major * 10000 + minor * 100 + patch


def plain(text):
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)  # links -> their text
    return re.sub(r"\s+", " ", text.replace("`", "")).strip()


def lead(bullet):
    """The bullet's bold lead, else its first sentence."""
    m = re.match(r"\*\*(.+?)\*\*", bullet)
    if m:
        return plain(m.group(1)).rstrip(":")
    text = plain(bullet.replace("**", ""))
    m = re.match(r"(.+?[.!?])(\s|$)", text)
    return m.group(1) if m else text


def parse_changelog(path):
    """{version name: [lines]} in file order (newest first)."""
    versions, current, section, bullet = {}, None, "", None

    def flush():
        if bullet is not None and current is not None and not SKIP_SECTIONS.search(section):
            versions[current].append(lead(bullet))

    for raw in path.read_text(encoding="utf-8").splitlines():
        if raw.startswith("## "):
            flush()
            heading = re.match(r"## (\d+\.\d+\.\d+)\b", raw)
            bullet, section = None, ""
            current = heading.group(1) if heading else None  # "## Unreleased" belongs to no version
            if current:
                versions[current] = []
        elif raw.startswith("### "):
            flush()
            bullet, section = None, raw[4:]
        elif raw.startswith("- "):
            flush()
            bullet = raw[2:]
        elif bullet is not None and raw.startswith("  "):
            bullet += " " + raw.strip()
        else:
            flush()
            bullet = None
    flush()
    return versions


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tag", required=True, help="release tag, e.g. v1.10.3")
    ap.add_argument("--dist", required=True, help="folder with the release APKs")
    ap.add_argument("--out", required=True)
    ap.add_argument("--versions", type=int, default=4, help="how many versions' changelogs to list")
    args = ap.parse_args()

    name = args.tag[1:] if args.tag.startswith("v") else args.tag
    english = parse_changelog(ROOT / "CHANGELOG.md")
    written = {key: parse_changelog(ROOT / f"CHANGELOG.{key}.md") for key in app_languages()
               if (ROOT / f"CHANGELOG.{key}.md").is_file()}
    newest = next(iter(english), None)
    if newest != name:
        sys.exit(f"CHANGELOG.md starts at {newest}, not {name}")

    gradle = (ROOT / "mobile" / "build.gradle").read_text(encoding="utf-8")
    # The stmobile flavor's pair (defaultConfig still carries upstream's 2387 / "31.97").
    # The versionCode closest above that versionName: comments and the betas' ternary sit between them.
    named = re.search(r'versionName\b[^\n]*"' + re.escape(name) + '( [^"]+)?"', gradle)
    codes = re.findall(r'^\s*versionCode\s+(\d+)', gradle[:named.start()], re.M) if named else []
    if not codes or int(codes[-1]) != version_code(name):
        sys.exit(f"build.gradle has no versionCode {version_code(name)} for versionName {name}")

    dist = pathlib.Path(args.dist)
    base = f"https://github.com/{REPO}/releases/download/{args.tag}"
    package = {}
    for abi in ABIS:
        apk = f"MeeTube_{name}_{abi}.apk"
        if (dist / apk).is_file():
            package[f"downloadUrlList_{abi}"] = [f"{base}/{apk}"]
            package[f"downloadSize_{abi}"] = (dist / apk).stat().st_size
            package[f"downloadSha256_{abi}"] = hashlib.sha256((dist / apk).read_bytes()).hexdigest()
    universal = f"MeeTube_{name}_universal.apk"
    if not (dist / universal).is_file():
        sys.exit(f"{universal} is missing from {dist}")
    package["downloadUrlList"] = [f"{base}/{universal}"]
    package["downloadSize"] = (dist / universal).stat().st_size
    package["downloadSha256"] = hashlib.sha256((dist / universal).read_bytes()).hexdigest()

    manifest = {"package": package}
    for version in list(english)[:args.versions]:
        entry = {"versionCode": version_code(version),
                 "changelog": english[version][:MAX_LINES_PER_VERSION]}
        for key, target in app_languages().items():
            lines = (written.get(key) or {}).get(version) or translate(entry["changelog"], target)
            if lines:
                entry["changelog_" + key] = lines[:MAX_LINES_PER_VERSION]
        manifest[version] = entry
    newest = manifest[name]
    newest["changelog"].append(SUPPORT_LINES["en"])
    for field in [f for f in newest if f.startswith("changelog_")]:
        key = field[len("changelog_"):]
        line = SUPPORT_LINES.get(key) or (translate([SUPPORT_LINES["en"]], app_languages()[key]) or [None])[0]
        if line:
            newest[field].append(line)

    pathlib.Path(args.out).write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
