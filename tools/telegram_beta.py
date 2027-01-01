#!/usr/bin/env python3
"""Build a beta from this checkout and post it to t.me/meetubecommunity, topic Beta MeeTube.

Betas are numbered after the latest release tag: v3.6.5 -> 3.6.5.1, 3.6.5.2, ... Each posted
beta gets a local git tag beta-3.6.5.N (never pushed), which is how the next number is found.
The versionCode stays the release's, so a beta installs over it and the next release updates it.

One-time setup: a bot from @BotFather, added to the group as an admin that can post, and its
token in your user environment: setx TELEGRAM_BOT_TOKEN "123456:ABC..."

    python tools/telegram_beta.py --notes-file notes.txt   # build, post notes + APKs, tag
    python tools/telegram_beta.py --no-build ...           # post the APKs already built
"""
import argparse
import json
import os
import subprocess
import sys

CHAT = os.environ.get("TELEGRAM_CHAT", "@meetubecommunity")
TOPIC = os.environ.get("TELEGRAM_TOPIC", "4309")  # "Beta MeeTube"; empty for a chat without topics
APK_DIR = "mobile/build/outputs/renamed_apks/stmobileRelease"
ABIS = ("arm64-v8a", "armeabi-v7a")  # universal is ~48 MB, right at the Bot API's 50 MB cap


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True).stdout.strip()


def next_beta():
    base = git("tag", "-l", "v*", "--sort=-v:refname").splitlines()[0].lstrip("v")
    taken = [int(t.rsplit(".", 1)[1]) for t in git("tag", "-l", f"beta-{base}.*").split()]
    return f"{base}.{max(taken, default=0) + 1}"


def telegram(token, method, fields, file=None):
    cmd = ["curl", "-sS", "-K", "-"]
    where = {"chat_id": CHAT, **({"message_thread_id": TOPIC} if TOPIC else {})}
    for k, v in {**where, **fields}.items():
        cmd += ["--form-string", f"{k}={v}"]  # --form-string: text starting with @ stays text
    if file:
        cmd += ["-F", f"document=@{file}"]
    # curl reads the URL from stdin, so the token stays out of the process list
    out = subprocess.run(cmd, input=f'url = "https://api.telegram.org/bot{token}/{method}"',
                         capture_output=True, text=True, encoding="utf-8").stdout
    res = json.loads(out or "{}")
    if not res.get("ok"):
        sys.exit(f"Telegram {method} failed: {res.get('description', out)}")
    print("/".join(filter(None, ["https://t.me", CHAT.lstrip("@"), TOPIC, str(res["result"]["message_id"])])))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--no-build", action="store_true")
    ap.add_argument("--notes-file", help="changelog text posted before the APKs")
    args = ap.parse_args()

    token = os.environ.get("TELEGRAM_BOT_TOKEN")
    if not token:
        sys.exit("TELEGRAM_BOT_TOKEN is not set (see the top of this file)")

    os.chdir(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))  # git, gradlew and APK_DIR are repo-relative
    version = next_beta()
    print("beta", version)
    if not args.no_build:
        gradlew = os.path.abspath("gradlew.bat" if os.name == "nt" else "gradlew")
        subprocess.run([gradlew, ":mobile:assembleStmobileRelease", f"-PbetaVersion={version}"],
                       check=True, shell=os.name == "nt")

    apks = [f"{APK_DIR}/MeeTube_{version}_{abi}.apk" for abi in ABIS]
    missing = [a for a in apks if not os.path.exists(a)]
    if missing:
        sys.exit(f"Missing {missing}")

    notes = open(args.notes_file, encoding="utf-8").read().strip() if args.notes_file else ""
    telegram(token, "sendMessage", {"text": f"MeeTube {version} beta\n\n{notes}".strip()})
    for apk in apks:
        telegram(token, "sendDocument", {"caption": os.path.basename(apk)}, apk)
        print("posted", os.path.basename(apk))
    git("tag", f"beta-{version}")


if __name__ == "__main__":
    main()
