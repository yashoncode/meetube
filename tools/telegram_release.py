#!/usr/bin/env python3
"""Announce a published release in the MeeTube Telegram group t.me/meetubecommunity, topic Stable MeeTube.

Run by hand once the GitHub release is out: the version, the Highlights' titles from its
CHANGELOG.md entry, download links and a thank you to the community, in one message, after the
poster if one is given (readme_banners/release.html#telegram).
The bot is the beta one (@Meetubebetabot), token in the user env var TELEGRAM_BOT_TOKEN.

    python tools/telegram_release.py v3.7.5 --dry-run   # print it, post nothing
    python tools/telegram_release.py v3.7.5 --poster poster.jpg
    python tools/telegram_release.py v3.7.5 --reddit    # print the r/MeeTube post to paste
"""
import argparse
import html
import json
import os
import re
import subprocess
import sys

CHAT = os.environ.get("TELEGRAM_RELEASE_CHAT", "@meetubecommunity")
TOPIC = os.environ.get("TELEGRAM_RELEASE_TOPIC", "4311")  # "Stable MeeTube"; empty for a chat without topics
LIMIT = 4096  # Telegram's cap for one message
MAX_TITLES = 8  # a short post; the rest go into "and N more"


def summary(notes):
    """The bold title of each Highlights bullet, and how many other changes the entry lists."""
    titles, more, section = [], 0, ""
    for line in notes.splitlines():
        if line.startswith("### "):
            section = line
        elif line.startswith("- "):
            m = re.match(r"- \*\*(.+?):?\*\*", line)
            if "Highlights" in section and m:
                titles.append(m.group(1))
            elif not any(s in section for s in ("Beta", "Thanks")):
                more += 1
    return titles, more


def message(tag, name, repo, notes):
    titles, more = summary(notes)
    keep = min(len(titles), MAX_TITLES)
    while True:  # drop titles into the count until it fits, never cut the HTML mid tag
        text = build(tag, name, repo, titles[:keep], more + len(titles) - keep)
        if len(text) <= LIMIT or keep == 0:
            return text
        keep -= 1


def build(tag, name, repo, titles, more):
    page = f"https://github.com/{repo}/releases/tag/{tag}"
    apk = f"https://github.com/{repo}/releases/download/{tag}/MeeTube_{tag.lstrip('v')}"
    lines = [f"🚀 <b>MeeTube {html.escape(name)} is out</b>", "", "<b>What's new</b>"]
    lines += [f"• {html.escape(t, quote=False)}" for t in titles]
    if more:
        lines.append(f'• and {more} more fixes and changes, <a href="{page}">full changelog</a>')
    lines += [
        "",
        f'⬇️ <a href="{apk}_arm64-v8a.apk">arm64-v8a</a> (most phones) · '
        f'<a href="{apk}_armeabi-v7a.apk">armeabi-v7a</a> (older phones) · '
        f'<a href="{apk}_universal.apk">universal</a> (not sure)',
        "Already have MeeTube? It updates from inside the app.",
        "",
        "<b>Thank you, MeeTube Community!</b> Your bug reports, ideas and testing shaped this "
        "release. Keep them coming here, and grab the betas early at t.me/meetubecommunity/4309.",
        "",
        "Want to help me keep updates coming faster? Share MeeTube with a friend, send a fix or a "
        'translation, or <a href="https://buymeacoffee.com/yashwynth">buy me a coffee</a> '
        '(<a href="https://thankyouverymuch.co/yashwynth">UPI and cards</a>, '
        '<a href="https://boosty.to/yashwynth/">Boosty</a> in Russia).',
    ]
    return "\n".join(lines)


def reddit(tag, name, repo, notes):
    """Title and Markdown body to paste into r/MeeTube (Reddit's API is closed to us)."""
    titles, more = summary(notes)
    page = f"https://github.com/{repo}/releases/tag/{tag}"
    apk = f"https://github.com/{repo}/releases/download/{tag}/MeeTube_{tag.lstrip('v')}"
    body = ["**What's new**", ""] + [f"- {t}" for t in titles[:MAX_TITLES]]
    if more + max(0, len(titles) - MAX_TITLES):
        body.append(f"- and {more + max(0, len(titles) - MAX_TITLES)} more fixes and changes, "
                    f"[full changelog]({page})")
    body += [
        "",
        f"**Download:** [arm64-v8a]({apk}_arm64-v8a.apk) (most phones) · "
        f"[armeabi-v7a]({apk}_armeabi-v7a.apk) (older phones) · "
        f"[universal]({apk}_universal.apk) (not sure)",
        "",
        "Already have MeeTube? It updates from inside the app.",
        "",
        "**Thanks for using MeeTube!** Bugs, ideas or questions? Post them here. "
        # Reddit removes any post linking t.me ("Banned Domain"), even as plain text
        "Want new stuff first? Betas are in @meetubecommunity on Telegram, topic Beta MeeTube.",
    ]
    return f"🚀 MeeTube {name} is out", "\n".join(body)


def send(token, text, poster=None):
    """The poster with a one line caption first, if there is one, then the text. Returns their links."""
    calls = [("sendMessage", ["--form-string", f"text={text}", "--form-string", "parse_mode=HTML",
                              "--form-string", 'link_preview_options={"is_disabled":true}'])]
    if poster:
        title = html.unescape(re.sub(r"<[^>]+>", "", text.splitlines()[0]))
        calls.insert(0, ("sendPhoto", ["-F", f"photo=@{poster}", "--form-string", f"caption={title}"]))
    links = []
    for method, form in calls:
        where = ["--form-string", f"chat_id={CHAT}"]
        if TOPIC:
            where += ["--form-string", f"message_thread_id={TOPIC}"]
        # curl reads the URL from stdin, so the token stays out of the process list
        out = subprocess.run(["curl", "-sS", "-m", "60", "-K", "-", *where, *form],
                             input=f'url = "https://api.telegram.org/bot{token}/{method}"'.encode(),
                             capture_output=True)
        reply = json.loads(out.stdout or b"{}")
        if not reply.get("ok"):
            sys.exit(f"Telegram {method} failed: {reply.get('description') or out.stderr.decode(errors='replace')}")
        links.append("/".join(filter(None, ["https://t.me", CHAT.lstrip("@"), TOPIC,
                                            str(reply["result"]["message_id"])])))
    return links


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("tag", help="published release tag, e.g. v3.7.5")
    ap.add_argument("--repo", default="yashoncode/meetube")
    ap.add_argument("--poster", help="image to post first")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--reddit", action="store_true", help="print the r/MeeTube post to paste")
    args = ap.parse_args()

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    log = open(os.path.join(root, "CHANGELOG.md"), encoding="utf-8").read()
    m = re.search(rf"^## ({re.escape(args.tag.lstrip('v'))}\b[^\n]*)$(.*?)(?=^## |\Z)", log, re.M | re.S)
    if not m:
        sys.exit(f"No CHANGELOG.md entry for {args.tag}")
    if args.reddit:
        sys.stdout.reconfigure(encoding="utf-8")
        title, body = reddit(args.tag, m.group(1).strip(), args.repo, m.group(2))
        print(f"TITLE: {title}\n\nBODY:\n{body}")
        return
    text = message(args.tag, m.group(1).strip(), args.repo, m.group(2))
    if args.dry_run:
        sys.stdout.reconfigure(encoding="utf-8")  # emoji on a Windows console
        print(text)
        return
    token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    if not token:
        sys.exit("TELEGRAM_BOT_TOKEN is not set")
    print(f"Posted {args.tag}:", *send(token, text, args.poster))


if __name__ == "__main__":
    main()
