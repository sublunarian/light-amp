# Amp

A music player for the Light Phone III. It plays music you own: files on the
phone, your Bandcamp collection, or your own Jellyfin, Plex, Navidrome or other
Subsonic server.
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
  <img src="docs/screenshots/artist.png" width="24%" alt="An artist's albums as a grid of covers">
</p>

## Features

- Browse by album, artist, genre or playlist.
- Create and edit playlists, and arrange the queue.
- Offline downloads.
- Cast to AirPlay and DLNA speakers.
- Synced lyrics, and song radio on servers that have it.
- Likes, ratings and play counts sync with your server.
- Lossless playback.

## Installing

Add Amp from Light's Tool Library. If you side-loaded Amp before, uninstall it
first. That deletes its downloads, sign-ins and settings.

## Music on the phone

Connect the phone to a computer by USB, open the Toolbox on
[dashboard.thelightphone.com](https://dashboard.thelightphone.com) and upload
albums under Amp → Music. Music uploaded to the Dashboard's own Music section
goes to Light's Music tool, where Amp can't see it.

Keep each album in its own folder. Names come from the tags, and artwork can be
embedded or a `cover.jpg` next to the files. APE, WavPack and DSD files are
skipped.

Playlists are `.m3u8` files in Amp's Playlists folder, and you can add your own.
Likes are saved there as `_AmpFavorites.m3u8`, which other players open as a
playlist.

Uninstalling Amp removes the music on the phone.

## Known issues

Waiting on Light:

- ALAC (Apple Lossless) files don't play
  ([light-sdk#192](https://github.com/lightphone/light-sdk/issues/192)). Stream
  in Opus or MP3, or convert the files to FLAC.
- Bluetooth can't be picked in Amp. Connect it in LightOS's settings
  ([light-sdk#191](https://github.com/lightphone/light-sdk/issues/191)).
- Paste doesn't work. Send a Bandcamp login from the Dashboard's Toolbox, under
  Amp → Bandcamp Login
  ([light-sdk#45](https://github.com/lightphone/light-sdk/issues/45)).
- Downloads slow down when you leave Amp, unless music is playing
  ([light-sdk#187](https://github.com/lightphone/light-sdk/issues/187)).

[Open an issue](../../issues) for anything else, with the version from
Settings → About. To include the log, hold the version number on About and
choose Save a Copy. It goes in Download/Amp; read it before you attach it.

## Building

```bash
git submodule update --init
./gradlew :tool:assembleRelease
```

A build of your own won't install over the Tool Library version without
uninstalling first. Where things live: [ARCHITECTURE](tool/docs/ARCHITECTURE.md).

## License

[GNU GPL 3.0](LICENSE). Light's SDK stays MIT; see [NOTICE](NOTICE).
