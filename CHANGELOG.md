# Changelog

## 1.0.11

### Fixed

- Older MP3s, like those from early iTunes, show apostrophes and accented
  letters correctly, and their albums no longer split in two.

## 1.0.10

### Fixed

- WAV files in Local Music show their song, artist and album names instead of
  file and folder names.
- Songs that list several artists show the main artist first.
- Artist pages sort by release date correctly in Local Music.
- Bandcamp singles show on their artist's page.
- Streaming recovers by itself if it stopped working after a restart.

## 1.0.9

### Fixed

- Local Music's one-time rescan now actually runs, so names garbled before
  1.0.7 come right without re-uploading.

## 1.0.8

### Changed

- Downloads play right away when your server is down.
- Music from Downloaded always plays your downloaded copy.
- Clearer server errors.

### Fixed

- Local Music rescans your files once, to fix names garbled before the last
  update.

## 1.0.7

### Fixed

- Local Music shows names with accents, like ü, é or ş, correctly instead of
  garbled characters, and those albums no longer split up.

## 1.0.6

### Fixed

- Light Music can now be turned on for existing Local Music sources.

## 1.0.5

### Added

- Local Music can also play songs from Light's Music tool. Choose Amp, Light
  Music or both when adding it. Light Music is experimental.
- Adding Bandcamp from the Dashboard now adds the source by itself.

### Changed

- Playlists starts with New Playlist again, and an empty playlist explains how
  to add songs.

## 1.0.4

### Fixed

- Compilations without an album artist show under Various Artists.
- Albums without an album artist no longer split up, and names like "Küssen"
  read correctly.
- Remove from Downloads also cancels songs still waiting to download.
- Local Music now scans as soon as it's added.

### Changed

- Download Album no longer shows for songs already waiting to download.
- Interface refinements throughout.

## 1.0.3

### Changed

- Instructions for adding music now point to the Light Dashboard's Toolbox.

## 1.0.2

### Changed

- When Local Music is the only source enabled, hides remaining settings that are
  used only by servers.

## 1.0.1

### Changed

- Built on Light's SDK 0.4.2.
- Instructions for adding Local Music through the Tool Manager.
- Interface refinements throughout.

### Fixed

- Bandcamp logins pasted with stray spaces now work.
- Songs your server re-imported play again after the next sync.

## 1.0.0

### Changed

- Music on the phone comes from a computer, through LightOS's Tool Manager:
  upload albums into Amp's Music folder. Amp no longer reads `Music/Amp` or
  asks for music and photos access. Playlists and likes move to the Tool
  Manager's Playlists folder, where you can add your own.
- Artwork stays grey, like the rest of the phone.
- The library always uses the phone's own three buttons: Library Tabs is gone.
- Settings opens from the gear on the Library page. Holding a page's top-right
  button no longer opens it.
- Downloaded Music pages have EDIT at the bottom; the bin shows once something
  is picked.
- Downloads slow right down when you leave Amp, unless music is playing.
- Needs LightOS 596 or later.
- Built on Light's SDK 0.3.0.
- Updating from before 0.11.0 can reset a few display settings, such as the
  Indicator Icon. From 0.8 or earlier, the library syncs again once.

## 0.11.0

### Changed

- New album and artist pages, a simpler Settings page, and a tap you can feel on
  every button. Smaller Library Font is gone.
- Back returns to the page you came from.
- Long server addresses and logins are easier to type: you can see all of it and
  tap to fix a mistake.
- Scanning your phone's music and removing downloads are much faster.

### Added

- Artist photos on artists' pages, and artist ratings on Navidrome and gonic.
- Downloaded Music is sorted into sources, libraries and artists, with sizes, and
  you can choose which libraries Auto-Download fetches. Tap the song that's
  downloading to see the queue and clear songs from it.
- Songs, albums and artists you rate highly can count as favorites, in
  Settings > Library > Favorites.
- Rename, delete and edit playlists from their own pages.

### Fixed

- Sync Now could miss new music, and several scrolling and display bugs.

## 0.10.0

### Added

- Edit playlists offline: changes are saved on the phone and sync when your
  server is back.
- Play to an Apple TV or a Mac over AirPlay, lossless at CD quality: pair
  once with the code it shows. HomePods too.
- Like songs, albums and artists in your local music. They're saved in a file
  you can take with you.
- Customize what the simple layout's home page lists, and in what order, in
  Settings > Library Home.
- Local music: albums show a cover.jpg from their folder, FLAC albums show
  their year, and lyrics stored in the files play, offline too.
- Clear the queue, or save it as a playlist, from the queue's ••• menu.
- Smaller Library Font in Settings > Appearance fits more on every list.
- Type with LightOS's own keyboard, on the latest LightOS.
- Send a Bandcamp login from a computer with the Tool Manager, once LightOS
  opens it to tools. Typing it in Amp still works.

### Changed

- Album pages show long song titles in full, credit a guest artist only on
  their own songs, and name a classical work once above its movements.
- Artist pages put Play All and Shuffle at the top, and can end with their five
  most popular songs.
- Albums with more than one disc are split by disc, and the sort menus are
  simpler.
- The simple layout's home page has the source picker in its header, and
  Settings is no longer tucked away in the filter menu.
- Casting to a DLNA speaker keeps your server login on the phone. The music
  now passes through the phone, so keep it on the same Wi-Fi while casting.
- Resuming on an AirPlay speaker takes about half as long.
- An AirPlay cast rides out a short Wi-Fi drop: it plays on by itself once
  Wi-Fi is back, with every speaker of a group.
- On the latest LightOS, the volume buttons show LightOS's own volume panel,
  while casting too.
- Built on Light's SDK 0.2.10.

### Fixed

- AirPlay speakers that were often missed, like an AirPort Express, are found
  far more reliably.
- Lyrics already in Latin letters no longer offer to be shown in Latin letters.

## 0.9.2

- Parts of 0.8.2's library look are back: the simple layout's tab-style bar and a few other changes are restored.
- Playlists can be sorted, and remember their own sort.

## 0.9.1

### Fixed

- Plex artist pages now group records by release type.
- Release Type sorting shows on every source except Jellyfin, which
  doesn't keep release types, even when an artist only has albums.

## 0.9.0

### Added

- Cast to AirPlay speakers, lossless at CD quality, one or several at once.
- Artist pages group records into Albums, Singles & EPs, Live Albums and
  more, followed by the artist's popular tracks.
- Favorites and Downloads on the library page, each the same lists narrowed
  to what you liked or what's on the phone.
- Song Info in every song's menu, with its format and bitrate.
- Songs list every credited artist, and Artists can sort by album artist,
  artist or most played.
- Tap a synced lyric to jump to it, and show lyrics in another script in
  Latin letters.
- A private log of what Amp did, kept on the phone and never sent anywhere,
  that you can save from About to report a problem.

### Changed

- Casting to Plex players and Replay Gain are gone for now. Replay Gain comes
  back once Light's SDK can set a player's volume.
- A fresh look for the library: bigger covers on album lists, five to a
  screen, outline tab icons, rounded covers and tidier margins.
- The simple layout's buttons read Search, HOME and Player as LightOS's own
  do, and new installs start there, without artwork.
- Each server only offers the qualities it really sends. FLAC is gone, and
  Bandcamp has a single quality.
- Covers load faster, use less data, and now show on cellular in Low Data.
- Settings is simpler, with Storage and Streams & Downloads on their own pages
  and a new Downloads page showing what's queued and what takes the room.
- Playing your whole library plays all of it, not only the 500 songs around
  the one you picked, and Save Queue as Playlist can save it whole.
- Amp reopens on the library tab you last used instead of always on Albums.
- Every play counts toward your scrobbles, repeats included.
- Leaving Wi-Fi mid-song moves that song to its downloaded copy at the same
  spot, as the songs after it already do (#27, thanks @wsturgiss).
- Playlists show in full in every library, except songs from libraries you
  hide.

### Fixed

- Your logins no longer end up in Amp's log, and your Plex token is no longer
  sent to your server's other addresses.
- Hotel and café Wi-Fi login pages and brief Wi-Fi drops no longer confuse
  Amp about being online.
- Playlists open at once with their saved songs, offline too, and no longer
  sit on Loading… when the server can't be reached (#19, #27, thanks
  @wsturgiss).
- Very large playlists open without running out of memory on Navidrome and
  other Subsonic servers, and reorder much faster on Plex and Jellyfin.
- Amp no longer reorders or removes songs in a Navidrome playlist with
  missing files, which could remove the wrong song.
- A Plex server linked at home is reached away from home too, without a
  Sync Now (#27, thanks @wsturgiss).
- A refused login on a Subsonic server or Bandcamp now says to sign in again.
- Several playback fixes: repeat-one seeking, Play Next order, Previous on
  the first song, and restored queues playing downloads offline.
- Switching or editing sources and Sync Now are more reliable, and syncs only
  fetch what changed.
- Many casting fixes, and the volume buttons control the speaker on every
  page.
- Several fixes to downloads, covers, A–Z jumps, search, lyrics, the seek
  line, album and playlist menus, phone playlists, linking Plex and the
  colors as a screen opens.

### Under the hood

- Amp's license is now PolyForm Noncommercial 1.0.0: free for anything but
  commercial use. Light's SDK stays MIT, as do Amp 0.8.2 and earlier.
- Built on Light's SDK 0.2.3.
- A readability refactor removed about 4,500 lines, mostly outdated comments.
- Unit tests went from 276 to 732.
- Each kind of source (Subsonic, Plex, Jellyfin, the phone) and of casting
  lives in its own part of the code, behind a shared interface for each.
- Patches to Light's SDK went from 11 to 5, adding about 410 lines instead of
  1,540: speaker casting, the Wi-Fi Only guard and the database fallback now
  live in Amp's own code.
- The compile errors that stop Light's store builder from building Amp went
  from 164 in September to 46.
- Contributions now come as issues, with pull requests by invitation.

## 0.8.2

### Fixed

- Local music no longer disappears when there's no connection (#24, thanks
  @bgmeulem).

## 0.8.1

### Fixed

- Large libraries no longer crash Amp or make playback stutter (#17, thanks
  @kitschmensch).
- Syncing a large library is much faster.

## 0.8.0

### Fixed

- Jellyfin 12: streaming in other formats and downloads work again.
- Renaming a Jellyfin playlist emptied it.
- Plex no longer sees a new session for every song, which could stop shared
  users from playing (#20, thanks @itscrowtime).
- Amp could crash when reopened after sitting paused in the background.
- Some Plex songs wouldn't play or download at Original quality.
- A newly added server could take minutes to start syncing.
- On the keyboard's number page, the arrow in place of DONE did nothing.
- Plays made while a server was unreachable are no longer lost, plus several
  playlist and download fixes.

### Changed

- Built on Light's SDK 0.2.0.
- Signing in to a server now says whether the address or the login was wrong.
- Log Out asks first, since it deletes that server's downloads.
- Linking Plex goes straight on when your account has one server, and
  connects faster.
- Changes a server refuses, like a like or a playlist rename, now say so
  instead of failing silently.
- Downloads say why they're waiting, respect a server's download permission,
  and no longer run in the background while a server is down or downloads are
  paused.
- Hidden libraries are now hidden everywhere, and aren't synced.
- Songs edited on your server now update in Amp, not only new albums.

### Added

- Choose which libraries to show when adding a server.
- A first sync shows how far it has got, instead of empty pages.

## 0.7.3

### Added

- Bandcamp is its own choice when adding a source, with the address filled in
  and directions to your Bandcamp Subsonic login.
- Scan a QR code to fill in a username and password.

### Fixed

- A newly added source could show an empty library until it was synced again.
- Some descriptions in Settings were cut off.

## 0.7.2

### Fixed

- A Bandcamp library never loaded ("Unexpected response from server").
- Leaving Amp just after starting a song could crash it.
- Reopening Amp after a long pause could leave the play button doing nothing.
- Saving a server with the wrong password could look like it had worked.

### Changed

- Features your server doesn't support, like ratings and song radio on Bandcamp,
  are now hidden.
- Sync Now has moved to the top of More → Source, and always syncs the source
  you're using.
- While typing, hold the text to clear it, as in Notes.
- Passwords show while you type them and stay hidden after.
- Groundwork toward getting Amp into Light's Tool Library.

## 0.7.0

### Added

- Batch editing: select several songs in a playlist or the queue and move
  them together. Thanks to @wsturgiss.
- Album covers are saved while you're on Wi-Fi, so they show up on cellular
  without using data.

### Changed

- Switching between Wi-Fi and cellular is faster and more reliable: music
  keeps playing, and the library and queue update right away.
- Songs start faster on slow connections.

### Fixed

- Wi-Fi Only could still use cellular data in some cases.
- Several playlist and download bugs.

## 0.6.1

### Fixed

- Switching source could leave the library looking empty for a long while,
  or narrowed by a filter chosen on the previous server. The genre, composer
  and liked filters now clear on a switch, a narrowed page says so in its
  title, and a set filter can always be cleared from More.
- Large Plex playlists were fetched as one response the phone couldn't hold,
  which failed in the background on every download check. They are fetched a
  page at a time now, and a playlist that won't answer is left alone for a
  while rather than asked again immediately.
- Download checks wait a few seconds after a source switch, so the screen
  refills before the background work starts.

## 0.6.0

### Added

- Cast to Plex players from the Output page when the active source is Plex.
  The player plays the queue itself; Amp steers and mirrors, and takes
  playback back where the player left it.
- Replay Gain, under Settings → Playback, on by default. Navidrome, Jellyfin
  and the phone's own files; Plex has nothing to read yet. Only ever turns a
  track down.

### Changed

- Background audio uses the SDK's own detached audio service. A paused queue
  winds down after 15 minutes.
- Downloads run for every source at once, whichever source you're browsing.
  Each server's Auto-Download setting applies to that server, and switching
  source no longer clears the queue.
- The keyboard follows the phone's keyboard settings: swipe typing, key
  animation. No emoji key.
- SDK updated to 0.1.1. Audio-focus handling (ducking, resuming after a call)
  now comes from Media3.

### Fixed

- Likes, ratings, lyrics, timelines and now-playing reports went out on
  cellular in Wi-Fi Only. They wait for Wi-Fi now, like plays.
- Streamed tracks around the edges: a restored track read 0:00, Previous
  couldn't reach the previous track, a streamed queue didn't park at its start,
  and repeat could stop playback.
- Switching source could leave downloads asking the new server for the old
  one's tracks, and retrying forever.
- Downloaded MP3s from Plex showed the wrong length, played on in silence past
  the end and seeked to the wrong place. Existing downloads are repaired at
  the next launch.
- A Plex library was re-fetched in full on every sync.
- Lyrics were never stored with a downloaded Plex track.
- Every playlist's contents were fetched twice at launch.
- The Downloads page sat still while songs were downloading.
- Downloading an album fetched its cover with artwork turned off.
- The Output page searched for players with Wi-Fi off.
- Stopping the queue while casting to a Plex player left it subscribed.

## 0.5.0

### Fixed

- Data modes now hold everywhere. Downloads and cover fetches never run on
  metered data (cellular, or a phone-hotspot Wi-Fi).
- The network check reads the connection the phone is actually using, through
  the SDK's new ConnectivityManager hooks (light-sdk #163). A Wi-Fi that had
  lost internet used to still count as Wi-Fi while every byte rode cellular.
- The whole UI now sizes itself from the panel's real width, the way the
  phone's own tools do. Changing Android's "smallest width" (density) setting
  used to shrink every control and font while other apps stayed put; now Amp
  renders the same pixels at any setting, and scales properly on any future
  panel.

### Changed

- Low Data is now the default for new installs. It was Wi-Fi Only — which,
  now that Wi-Fi Only really means no network, would have left a first
  sign-in over cellular with nothing synced and no visible reason.


## 0.4.1

### Fixed

- Playing to the end of a queue closed the app, and reopening put you back at
  the same spot to do it again. Present since 0.3.0.

## 0.4.0

The first launch trims the artwork cache to 200 MB in the background; covers
come back as you browse.

### Added

- Start Song Radio, in every song's menu, on Navidrome, Plex and Jellyfin.
  Started from the playing song, it keeps the song and replaces what follows.
- Save Queue as Playlist, in the + menu.
- Hold the top-right button on any page, or on the player, to open Settings.
- Tap Random again in a sort menu for a new shuffle. The sort page says what a
  second tap does.
- Delete one server's downloads from the Offline page.
- An artist's popular songs are kept for a week and shown offline.

### Changed

- Settings is five pages: Appearance, Sources, Data, Offline and About.
  Streaming quality is under Data; auto-download and download quality are under
  Offline. A server's page keeps Connection, Player Name, Shown on Sources, Sync
  Now and Log Out.
- "Offline Mode" is now "Auto-Download".
- Album pages put track numbers in a gutter that fits three digits, and show the
  artist line only where the tracks' artists differ. The corner button opens the
  album's own menu, not a sort menu. Playlists likewise.
- The player's header is the same bar as everywhere else.
- Covers are fetched at 1080px.
- The "Plays" sort is "Frequently Played". Rating is offered only where the
  server can rate.
- Hide Artist Photos is on by default.

### Fixed

- Local Music said it had no access on phones where the permission was granted,
  and Sync Now led back to Allow Music Access.
- Switching from a cast back to This Device started the song over. It now
  picks up where the speaker was.
- While casting, dragging to the end of a song waited, then restarted it. It
  goes to the next song.
- Seeking while casting replayed the song from the top before jumping. It seeks
  in place.
- The clock flashed the previous song's time on Next while casting.
- A source switched during a sync could write one server's albums into
  another's library, where they showed in every library. Fixed, and the stray
  rows are removed on the next sync.
- Everything and Favorites never auto-downloaded playlist songs.
- Delete All Downloads emptied only the active source.
- The artwork cache grew without limit — 3 GB on one phone — keeping a copy of
  each cover per song. One per album now, 200 MB at most; the covers of
  downloaded albums are always kept.

### Removed

- The Monochrome Artwork setting. Color follows the artwork switch.

## 0.3.1

### Fixed

- Long tracks took minutes to start. A 29-minute track needed 68 seconds; the
  same 124-minute one now starts in under a second.
- Library tabs lost their place when you switched away and back.

### Added

- Album track rows show the length under the performer.

### Changed

- Full-screen artwork opens with the controls out of the way when you go to it;
  opening the player still brings them back.
- No artist pictures on the phone's own library, which has none to show.
- The Source row is hidden when there is one source with one library.

## 0.3.0

**Needs one online sync after updating.** Downloads are safe; the Downloads page
looks empty until the sync finishes.

### Fixed

- Artists listed track performers, so every "feat." guest became its own artist.
  Now album artists.
- Switching library while offline emptied the library.
- Playlists, Artists and Albums did nothing when pressed from an album page.
- The queue ended parked on the last song. It now returns to the first, stopped.
- Each source was measured against the size limit separately.
- The size limit now counts what is already downloaded.

### Added

- Search on the page you're in, results narrowing as you type.
- Genre and Composer filters on Albums and Songs.
- Offline browsing — every list shows what you can play.
- The Downloads page lists every library and source. Read-only.
- Liked is a single switch.
- The queue header says "3 of 12".
- Album pages show who plays on each song, not its length.
- Pressing the current tab returns to the top of it.

### Changed

- The expanded tab bar is the default again. The setting is now "Simplified
  Library View"; existing installs keep their layout.
- One storage limit for the whole app, in Settings.
- The bottom bar's fifth button is the player; search moved to the header.
- Every library stays cached, so switching is instant and works offline.

### Removed

- The Compilations page.
- The Genres and Composers pages, now filters.
- The More page.
- Each source's separate Downloads page.
- The per-source download library setting, and the Include Lyrics toggle.
