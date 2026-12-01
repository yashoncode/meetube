# Privacy Policy for MeeTube

**Last updated:** December 2, 2026

This Privacy Policy applies to **MeeTube**, an open-source YouTube client for
Android phones (package ID `ymn.ymntube.studio`). MeeTube is an
independent, unofficial fork of NewTube and SmartTube. It is not affiliated with Google,
YouTube, or SmartTube's developer.

## 1. Summary

MeeTube has no account system of its own. The app does not send usage analytics or
telemetry to the developer, and it has no advertising or crash reporting SDKs.
It makes direct requests to YouTube/Google and, when a relevant feature is used
or enabled, to the providers described below. Some lookups happen automatically
during playback or browsing; others require an
action such as translating text, asking Gemini, or importing a Spotify
playlist. Those services receive your network request, including your IP
address, and the feature data described here.

## 2. Data on your device and developer collection

The app keeps a usage summary (screen and playback time, and video/song counts
for up to 60 days) for its greeting screen. The app does not send this summary
as telemetry. Android system backup may include it with ordinary app data.
GitHub and the community canvas host receive ordinary requests for updates,
files, or the canvas index, as described below.

Android system backup remains enabled for ordinary app data and settings,
subject to the exclusions listed below. If you use Ask about this video and
choose **Save**, its conversation is stored in app files; Android's system
backup may include that saved conversation. MeeTube's app-data backup and
Settings Transfer export do not include it.

## 3. YouTube / Google

- **Sign-in is optional.** You can use MeeTube fully signed out. If you choose to
  sign in, MeeTube uses Google's official OAuth 2.0 **device-code flow** — you
  authorize the app on Google's own page; your password is never seen by, or
  shared with, the developer.
- **Tokens are stored locally.** They are sent to YouTube/Google as needed to
  authenticate requests, not to the MeeTube developer. Since 1.15.1, Android
  cloud backup, device-to-device transfer, and MeeTube's Settings Transfer
  exclude sign-in tokens, so a new install restored or moved that way starts
  signed out. Older app backup files made before 1.15.1 may still contain
  account data.
- **Direct connection.** Video streams, search, and account data are fetched
  directly from YouTube/Google servers to your device. Your use of YouTube's
  services through MeeTube is also subject to Google's and YouTube's own terms
  and privacy policies.

## 4. Community features

These features send requests to their providers when enabled. The request
contains the video ID (and, for SponsorBlock, the requested segment categories),
not your YouTube account token:

- **SponsorBlock** (`sponsor.ajay.app`) retrieves community-submitted segments
  during playback.
- **DeArrow** (`sponsor.ajay.app`, `dearrow-thumb.ajay.app`) retrieves
  community-submitted titles or thumbnails as those replacements are used while
  browsing.
- **Return YouTube Dislike** (`returnyoutubedislikeapi.com`) retrieves estimated
  dislike counts when enabled. It is off by default (Settings → Player →
  Dislike counts).

The corresponding features can be turned off in Settings. These services are
operated by their respective projects, not by MeeTube; their operators receive
the requests and IP addresses under their own privacy practices.

## 5. Music, lyrics, and Spotify

- **Lyrics.** MeeTune attempts a lyrics lookup when a song opens in its player,
  unless lyrics are already available locally. Opening the lyrics panel,
  requesting lyrics in the car interface, or choosing to save offline lyrics
  can also trigger a lookup. Providers may receive the song title, artist,
  duration, and sometimes its ISRC. Depending on the lookup, requests can go to
  lrc.red, LRCLIB, BiniLyrics, BetterLyrics, LyricsPlus mirrors, Unison, KuGou,
  Genius, Apple Music/PaxSenix, or YouTube Music. These are song-matching
  requests, not playback-history uploads to the developer.
- **Animated covers and community canvases.** Cover lookup is enabled by
  default and runs when a MeeTune song plays; you can turn it off in MeeTune's
  Canvas settings. Apple Music and Tidal searches use the song's title and
  artist. MeeTube also downloads a community canvas index and matches it on the
  device; that index request does not include the song metadata. A per-song
  setting can suppress canvas lookup.
- **Spotify.** Spotify sign-in is optional. If you enable Spotify Canvas while
  signed in, Spotify receives a search using the song title and artist; MeeTube
  compares the returned tracks' durations on-device. Importing playlists is a
  separate action; it reads your Spotify library and playlist tracks using your
  Spotify session. Spotify's sign-in page and APIs are operated by Spotify, and
  its own terms and privacy policy apply.

## 6. Translation and Gemini

- **Translation.** When you request translation of a comment or transcript
  word, its text and target language are sent to Google's Translate endpoint.
  If that endpoint is unavailable, MeeTube may try Google's alternate Translate
  endpoint or offer to open the Google Translate app.
- **Ask about this video.** This optional feature uses the Gemini API key you
  provide. When you ask a question, Google receives that key, the video's title
  and description, your question and conversation so far, and either the
  available transcript or the YouTube video link. The link is used when captions
  are unavailable; if Gemini refuses the link, the request falls back to the
  title and description. Google's Gemini terms and privacy practices apply.
- **Gemini key storage.** The key is kept in a dedicated local preferences file,
  separate from ordinary settings, and excluded from Android cloud backup and
  device transfer as well as MeeTube's app-data backup and Settings Transfer
  export. An existing key is moved out of the old settings file when the app
  starts. A backup captured before that migration completes may still contain
  the old key.

## 7. Discord presence

Discord status is optional: you choose to download the Discord add-on and sign
in. Its video and music presence switches default to on, but you can turn them
off in Settings. While playback is active, MeeTube sends Discord the current
video/song title, creator, YouTube link, artwork URL, and playback timing/status
so Discord can show a presence card. The add-on uses your Discord token to
authenticate with Discord; the token is encrypted using Android Keystore and
its preferences are excluded from Android backup and device transfer. The
add-on does not read or send messages. Discord's own terms and privacy policy
apply.

## 8. GitHub and project files

Unless a store manages updates for you, MeeTube periodically checks
GitHub-hosted update information. The APK is not downloaded until you choose
the update. GitHub is also used for optional downloads (such as the Discord
add-on and MeeTune karaoke files), Spotify query configuration, and some public
project information. These requests expose your IP address to GitHub as normal
web requests; they do not include your YouTube account token or Gemini key.

## 9. Advertising and support

MeeTube shows no ads and has no in-app purchases. The About screen includes an
optional support link and payment details; using them opens an external service
or payment app.

## 10. Your rights (GDPR / CCPA)

The app does not report usage analytics to the developer. External providers,
GitHub, and the community canvas host may process requests as described above
under their own policies.

## 11. Contact

For questions about this policy or MeeTube's privacy design, please open an issue
on the project's GitHub repository.
