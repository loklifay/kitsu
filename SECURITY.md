# Security policy

Kitsu reads and rewrites your files, runs a server on your network for Wi-Fi transfer and talks to a few
online services, so a security bug here can hurt someone. Thank you for taking the time to report one
privately.

## Reporting a vulnerability

Use GitHub's private reporting:
**[Report a vulnerability](https://github.com/loklifay/kitsu/security/advisories/new)**
(the Security tab of this repository).

Please do **not** open a public issue, discussion or pull request for it.

A useful report says:

- what an attacker can do, and from where (the same Wi-Fi network, a crafted audio, playlist, CUE or
  backup file, another app on the device, a malicious server answering a lookup, ...)
- the version, from About in the app, and the Android version
- steps or a proof of concept. Leave out real tokens and private music, a made-up file is enough.

## What happens next

This is a project maintained in spare time, so the promises are modest:

- a first answer usually within a week
- a fix in the next release, sooner for anything serious
- public disclosure once the fix is released, or after 90 days, whichever comes first, unless we agree
  otherwise
- credit in the advisory, if you want it.

There is no bug bounty.

## Supported versions

Only the latest release. Fixes are not backported.

## Scope

In scope:

- the app itself, including its widgets, tiles, media session and Android Auto service
- the Wi-Fi transfer server and its web page: authentication, access from outside the local network,
  and reading or writing files outside the music folders
- the Chromecast media server
- parsing of files Kitsu opens: audio tags, playlists, CUE sheets, lyrics and `.ks` backups
- how stored credentials, such as the ListenBrainz token, are kept and sent.

Out of scope:

- MusicBrainz, LRCLIB, ListenBrainz, Chromecast receivers and any other service Kitsu talks to
- attacks that need root on the user's own device
- missing hardening with no demonstrated impact.
