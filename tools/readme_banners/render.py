"""Renders the README banners from the HTML files in this folder, with headless Chrome.

    python tools/readme_banners/render.py [name ...] [--out folder]

No names renders all of them, into .github/assets/meetube/readme/ by default. The words, colours and
screenshots of the six seek bar posters are the P list in poster.html; release is the changelog poster
(link it by tag, it changes every release) and release.html#telegram the 1080x1350 Telegram one; support, tv, community and the
buttons have their own files. Needs Chrome (or CHROME=path), Pillow and the internet (font, TV screenshot).
The QR code in support.html is a finished drawing of https://buymeacoffee.com/yashwynth: a new link needs
a new one.
"""
import argparse
import os
import subprocess
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
CHROME = os.environ.get('CHROME', 'C:/Program Files/Google/Chrome/Application/chrome.exe')
BANNERS = {  # name: page, width, height, webp quality
    **{n: ('poster.html#' + n, 1800, 920, 88) for n in ('hero', 'watch', 'listen', 'party', 'swipe', 'keep')},
    'release': ('release.html#changelog', 1800, 2776, 88),
    'tv': ('tv.html', 1800, 920, 88),
    'community': ('community.html', 1800, 500, 88),
    'support': ('support.html', 1800, 900, 92),
    'download': ('buttons.html#download', 620, 128, 92),
    'coffee': ('buttons.html#coffee', 500, 120, 92),
    'tea': ('buttons.html#tea', 500, 120, 92),
}


def render(name, out):
    page, width, height, quality = BANNERS[name]
    path, _, part = page.partition('#')
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
        png = Path(tmp, 'shot.png')
        subprocess.run([CHROME, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--allow-file-access-from-files',
                        f'--user-data-dir={tmp}/profile', '--default-background-color=00000000',
                        f'--window-size={width},{height}', '--virtual-time-budget=8000', f'--screenshot={png}',
                        (HERE / path).as_uri() + ('#' + part if part else '')],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=60)
        with Image.open(png) as image:
            image.convert('RGBA').save(out / (name + '.webp'), quality=quality)
    return name


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('names', nargs='*', help=', '.join(BANNERS))
    parser.add_argument('--out', type=Path, default=HERE.parents[1] / '.github/assets/meetube/readme')
    args = parser.parse_args()
    unknown = set(args.names) - set(BANNERS)
    if unknown:
        parser.error('no such banner: ' + ', '.join(sorted(unknown)))
    args.out.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(4) as pool:
        for done in pool.map(lambda n: render(n, args.out), args.names or BANNERS):
            print(done)
