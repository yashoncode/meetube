# Privacy Policy for MeeTube

**Last updated:** December 29, 2026

This Privacy Policy applies to **MeeTube**, an open-source YouTube client for
Android phones (package ID `io.yash.meetube`). MeeTube is an
independent, unofficial fork of NewTube and SmartTube. It is not affiliated with Google,
YouTube, or SmartTube's developer.

## 1. Summary

MeeTube has **no backend of its own**, except a small relay used only while you
are in a Party (section 5), and its developer collects **no personal data**. The
app connects directly to YouTube/Google, optional community and third-party
services you choose to enable, and (for update checks) GitHub. There are no
analytics, no trackers, no advertising, and no crash reporting.

## 2. Data the developer collects

**None.** Apart from the Party relay (section 5), which keeps nothing about you,
MeeTube has no developer-controlled server, no account system of its own, and no
telemetry or analytics frameworks (no Firebase, no Crashlytics, no Sentry, no ad
SDKs). The developer does not receive, store, or have access to any information
about you or your usage.

## 3. YouTube / Google

- **Sign-in is optional.** You can use MeeTube fully signed out. If you choose to
  sign in, MeeTube uses Google's official OAuth 2.0 **device-code flow** (or
  Google's web sign-in page inside a WebView) — your password is never seen by,
  or shared with, the developer.
- **Tokens and local secrets stay on your device.** Authentication tokens, your
  optional Gemini API key (stored in Keystore-encrypted `gemini_secrets.xml`),
  Discord token (`discord.xml`), `CarArtProvider` signing secret
  (`car_art_hmac.xml`), MeeTune lock passcode hash, and the TV ADB pairing key
  (`files/adb/adbkey`) are excluded from Android Auto Backup, device-to-device
  transfer, and the app's own Backup & restore archive. Backup files created by
  older versions before these exclusions may still contain them.
- **Direct connection.** Video streams, search, and account data are fetched
  directly from YouTube/Google servers to your device. Your use of YouTube's
  services through MeeTube is also subject to Google's and YouTube's own terms
  and privacy policies.

## 4. Community and optional third-party services

When the corresponding feature is enabled or actively used, MeeTube connects
directly from your device to these services (each governed by its own privacy
policy):

- **SponsorBlock** (`sponsor.ajay.app`) — video ID only, to fetch sponsor-segment timestamps.
- **DeArrow** (`sponsor.ajay.app`, `dearrow-thumb.ajay.app`) — video ID only, to fetch community titles and thumbnails.
- **Return YouTube Dislike** (`returnyoutubedislikeapi.com`) — video ID only, for estimated dislike counts (off by default).
- **Gemini AI ("Ask about this video")** (`generativelanguage.googleapis.com`) — when you explicitly submit a question using your own API key, sends your question along with video metadata and transcript (or the video URL when captions are unavailable).
- **Yandex Voice-Over Translation** — when you actively enable voice translation, sends the request and audio needed for translation (including uploaded audio up to 5 MB).
- **Google Hum Search** — only when you tap the hum search button and grant microphone permission, streams microphone audio (PCM) to identify the song.
- **Spotify** (`open.spotify.com`, `accounts.spotify.com`, `api-partner.spotify.com`) — only if you sign in to Spotify in MeeTune to fetch playlists or Canvas loops.
- **Discord Status Add-on** (`discord.com`) — optional separately downloaded add-on; connects only if installed and signed in, sharing what you watch or listen to as your Discord status.
- **Lyrics providers** — when lyrics are opened in MeeTune, sends song title/artist/duration metadata to configured third-party lyrics sources.
- **Country flags** (`flagcdn.com`) — fetches static country flag images in region settings.

## 5. Party (optional)

Watching or listening with friends goes through a small relay run by the
developer on Cloudflare (`party.meetubeapp.workers.dev`). The app contacts it only
when you start or join a party. It passes on what the host plays: the ID, title and
artist of the video or song, the position, the speed, and whether it is playing.
It also passes on the name you type for the party, which can be any name you like.
Everyone in the party, and anyone who has its code, can see these.

No account or token is sent. The relay keeps your name only while you are
connected, and the last thing played until the party ends (24 hours at most), then
deletes it. Like any web request it exposes your IP address to Cloudflare, and the
relay uses it for a moment to limit abuse; it does not store or log it.

## 6. Update checks and TV install

Unless you installed MeeTube from a store that manages updates for you (such as
F-Droid or IzzyOnDroid), the app checks MeeTube's **GitHub Releases** for a
newer version. When you use the optional **Install on TV** tool, it connects
over your local Wi-Fi (ADB) to the TV IP you choose and downloads the TV APK
from GitHub Releases (`yashoncode/meetube-tv`). These requests expose your IP
address to GitHub, but send no account data or personal identifiers.

## 7. No profiling, no advertising, optional donations

MeeTube does not profile you, does not use analytics or automated
decision-making about you, and shows no ads. MeeTube is a free, open-source
project; it contains no in-app purchases, though release notes, the README, and
the About page include optional, voluntary links to support development
("buy me a coffee" and Boosty).

## 8. Your rights (GDPR / CCPA)

Because MeeTube stores and transmits no personal data to the developer, the
developer holds no identifiable records associated with you, and therefore has
nothing to export or delete on request. Data held by Google/YouTube or any
third-party service listed above is governed by their respective policies.

## 9. Contact

For questions about this policy or MeeTube's privacy design, please open an issue
on the project's GitHub repository.
