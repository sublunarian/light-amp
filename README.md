# Amp

A Light Phone III tool that plays music you own: files on the phone, your
Bandcamp collection, or your own Jellyfin, Plex, Navidrome or other Subsonic
server.
<p align="center"><sub>Without artwork (default):</sub></p>
<p align="center">
  <img src="docs/screenshots/now-playing-plain.png" width="24%" alt="Now playing">
  <img src="docs/screenshots/library.png" width="24%" alt="The library">
  <img src="docs/screenshots/albums-plain.png" width="24%" alt="All albums, with the A–Z index">
  <img src="docs/screenshots/lyrics.png" width="24%" alt="Synced lyrics">
</p>
<p align="center"><sub>With artwork manually turned on:</sub></p>
<p align="center">
  <img src="docs/screenshots/albums.png" width="24%" alt="All albums, with covers">
  <img src="docs/screenshots/now-playing.png" width="24%" alt="Now playing, with the cover">
  <img src="docs/screenshots/lyrics.png" width="24%" alt="Synced lyrics">
  <img src="docs/screenshots/artist.png" width="24%" alt="An artist's albums as a grid of covers">
</p>

## Features

- Browse by album, artist, genre or playlist, and choose what Library Home shows.
- Create and edit playlists. Arrange the queue with Play Next and Add to Queue.
- Offline downloads, by album, playlist or song, or automatically.
- Cast to AirPlay and DLNA speakers, several AirPlay speakers at once.
- Synced lyrics, from your server or lrclib.net.
- Song radio, on servers that have it.
- Album art if you want it, off by default.
- Likes, ratings, play counts and playlist edits sync back to your server.
- Choose what happens off Wi-Fi. Nothing is silently downgraded.
- Lossless playback.

## Installing

Add Amp from Light's Tool Library. Updates come through it too.

A copy side-loaded before Amp was in the Tool Library has to be uninstalled
first, which deletes its downloads, sign-ins and settings.

Hold a song, album or playlist for its options. Settings is the gear at the top
of the Library page.

## Music on the phone

Add music from a computer: connect the phone via USB, go to
[dashboard.thelightphone.com](https://dashboard.thelightphone.com), open the
Toolbox, and under Amp upload albums into Music. Music added to the Dashboard's
own Music section goes to Light's Music tool instead, where Amp can't see it.
Names come from the tags, so folder names don't matter, and new songs show up
as they land. Keep each album in a folder of its own: songs with no album
artist tag are grouped by folder. Artwork can be embedded in the files, or a
`cover.jpg` next to them. APE, WavPack and DSD files are skipped.

Playlists live in Amp's Playlists folder in the Toolbox as `.m3u8`. Add your own
there too, and Amp can edit them.

Local likes are saved in Playlists as `_AmpFavorites.m3u8`. Download Music and
Playlists side by side and the liked songs open as a playlist in other players.
Liked albums and artists are listed in the same file as `#AMP-ALBUM` and
`#AMP-ARTIST` lines.

Music on the phone is kept in Amp's own storage, so uninstalling Amp removes it.

## Known issues

- ALAC (Apple Lossless) files don't play. The phone's ALAC decoder is broken,
  and Light needs to fix it in a LightOS update
  ([light-sdk#192](https://github.com/lightphone/light-sdk/issues/192)). Until
  then, stream and download in Opus or MP3 (MP3 on Plex), or convert the files
  to FLAC.

Also waiting on Light:

- Bluetooth can't be picked in Amp. Connect it in LightOS's settings instead
  ([light-sdk#191](https://github.com/lightphone/light-sdk/issues/191)).
- Paste doesn't work. For a Bandcamp login, send it from a computer through the
  Dashboard's Toolbox, under Amp > Bandcamp Login
  ([light-sdk#45](https://github.com/lightphone/light-sdk/issues/45)).
- Downloads slow right down when you leave Amp, unless music is playing
  ([light-sdk#187](https://github.com/lightphone/light-sdk/issues/187)).

[Open an issue](../../issues) for anything else, with the version from
Settings → About. A copy of the log helps: on About, hold the version number
and choose Save a Copy. It goes in Download/Amp, which a computer connected by
USB can read. Read it before you attach it.

## Building

```bash
git submodule update --init
./gradlew :tool:assembleRelease
```

Light's SDK comes in as the `light-sdk` submodule, used as Light publishes it.
A build of your own won't install over a release without uninstalling first.

Where things live: [ARCHITECTURE](tool/docs/ARCHITECTURE.md). Bug reports and
ideas: [CONTRIBUTING](CONTRIBUTING.md).

## License

[GNU GPL 3.0](LICENSE): free to use, change and share, as long as what you
share stays open under the same license. Light's SDK stays MIT, © The Light
Phone; see [NOTICE](NOTICE) for the parts under other licenses. Amp 0.8.2 and
earlier were released under MIT, and 0.9.0 to 0.9.2 under PolyForm
Noncommercial 1.0.0.
