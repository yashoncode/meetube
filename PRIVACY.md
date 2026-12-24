# Privacy Policy for MeeTube

**Last updated:** December 24, 2026

This Privacy Policy applies to **MeeTube**, an open-source YouTube client for
Android phones (package ID `io.yash.meetube`). MeeTube is an
independent, unofficial fork of NewTube and SmartTube. It is not affiliated with Google,
YouTube, or SmartTube's developer.

## 1. Summary

MeeTube has **no backend of its own**, except a small relay used only while you
are in a Party (section 5), and its developer collects **no personal data**. The app talks only to YouTube/Google, a small set of community services
you can disable, and (for update checks) GitHub. There are no analytics, no
trackers, no advertising, and no crash reporting.

## 2. Data the developer collects

**None.** Apart from the Party relay (section 5), which keeps nothing about you,
MeeTube has no developer-controlled server, no account system of its own, and no telemetry or analytics frameworks (no Firebase, no Crashlytics, no
Sentry, no ad SDKs). The developer does not receive, store, or have access to
any information about you or your usage.

## 3. YouTube / Google

- **Sign-in is optional.** You can use MeeTube fully signed out. If you choose to
  sign in, MeeTube uses Google's official OAuth 2.0 **device-code flow** — you
  authorize the app on Google's own page; your password is never seen by, or
  shared with, the developer.
- **Tokens stay on your device.** Authentication tokens are stored in the
  app's local storage on your device. They are never transmitted to, or stored
  by, the developer. Since 1.15.1, neither Android's own device backup and
  phone-to-phone transfer nor the app's own Backup & restore include them, so
  a new install restored or moved that way starts signed out. Backup files
  made by the app before 1.15.1 still contain them.
- **Direct connection.** Video streams, search, and account data are fetched
  directly from YouTube/Google servers to your device. Your use of YouTube's
  services through MeeTube is also subject to Google's and YouTube's own terms
  and privacy policies.

## 4. Community services (optional, per-feature)

When the corresponding feature is enabled, MeeTube sends **only the ID of the
video you are viewing** to these community-run services to retrieve crowd-sourced
data. These requests are read-only and contain no account tokens, names, emails,
or other personal identifiers:

- **SponsorBlock** (`sponsor.ajay.app`) — sponsor-segment timestamps.
- **DeArrow** (`sponsor.ajay.app`, `dearrow-thumb.ajay.app`) — de-clickbait
  titles and thumbnails.
- **Return YouTube Dislike** (`returnyoutubedislikeapi.com`) — estimated dislike
  counts. Off by default from version 1.10.3 (Settings → Player → Dislike counts).

Each of these can be turned off in Settings. They are operated by their
respective projects under their own privacy policies, not by MeeTube.

## 5. Party (optional)

Watching or listening with friends goes through a small relay run by the
developer on Cloudflare (`party.meetubeapp.workers.dev`). The app contacts it only
when you start or join a party. It passes on what the host plays: the ID, title and
artist of the video or song, the position, the speed, and whether it is playing.
It also passes on the name you type for the party, which can be any name you like.
Everyone in the party, and anyone who has its code, can see these.

No account or token is sent. The relay keeps your name only while you are
connected, and the last thing played until the party ends (24 hours at most), then
deletes it. Like any web request it
exposes your IP address to Cloudflare, and the relay uses it for a moment to
limit abuse; it does not store or log it.

## 6. Update checks

Unless you installed MeeTube from a store that manages updates for you (such as
F-Droid or IzzyOnDroid), the app periodically checks MeeTube's **GitHub
Releases** for a newer version. This is a normal web request to `github.com`;
like any web request it exposes your IP address to GitHub, but it sends no
account data or personal identifiers, and no data goes to the developer. You can
avoid these checks by installing and updating through F-Droid/IzzyOnDroid.

## 7. No profiling, no advertising, no monetization

MeeTube does not profile you, does not use analytics or automated
decision-making about you, and shows no ads. MeeTube is a free, non-commercial
project: it does **not** solicit donations or payments and contains no in-app
purchases.

## 8. Your rights (GDPR / CCPA)

Because MeeTube stores and transmits no personal data to the developer, the
developer holds no identifiable records associated with you, and therefore has
nothing to export or delete on request. Data held by Google/YouTube or the
community services above is governed by their respective policies.

## 9. Contact

For questions about this policy or MeeTube's privacy design, please open an issue
on the project's GitHub repository.
