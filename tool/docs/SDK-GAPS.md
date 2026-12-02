# What Amp needs from the SDK

Amp ships today, but parts of it are built around the SDK because there is no
supported route. Each item below is a workaround we would delete the day an API
exists. Checked against SDK 0.2.15 (`caf6f41`, 2 Dec 2026), which is where the
`light-sdk` submodule is pinned. 0.2.0 closed plain `http://` (see Data modes
below), 0.2.1 brought single-item queue edits and 0.2.3 let a tool configure its
Room database. 0.2.14 merged Amp's own player additions (light-sdk#390): playback
state, a start position, multi-item queue edits, pausing when headphones
disconnect, player volume, repeat mode, the phone's media volume, and the
detached-player crash fix (#299). That retired `audio-player.patch`. The rest
stand.

Built the way Light's store builder builds it (a pristine SDK, via
`scripts/store-build-check.sh`), Amp stops at 9 compile errors on 0.2.15
(checked 2 Dec), every one a call into the patches still left:
`hasRuntimePermission`, the transfer service, `LightDisplayColor` and
`lightOsVersion`. It was 164 on 21 Sep and 47 on 1 Dec.

## Workarounds we would drop

### Background audio — CLOSED, adopted 31 Aug 2026

The gap that started the spikes is gone: Amp declares
`capabilities = ["detached-audio"]` and plays through the SDK's own
`LightAudioService`. The `LightMediaService` spike was deleted in full.
Nothing of ours is left in it since 0.2.14: the SDK now pauses music and speech
when headphones disconnect, and reads the phone's media volume itself. The session's `sessionActivity` patch was
dropped on 20 Oct 2026; since 0.2.3 the SDK sets one itself, to the tool's
launch intent, and marks the session as music, which LightOS reads to pick its
now-playing layout. One
behavioural trade accepted: the SDK stops a paused, unheld session after 15
minutes, where the spike held on indefinitely.

### Background downloads

- **Need:** finish downloading an album after the user leaves the app.
- **Now:** a `dataSync` foreground service (`LightTransferService`) held for the
  length of a transfer.
- **Measured:** without it, a backgrounded tool is throttled about 9x on the LP3.
- **Would replace it:** an SDK transfer primitive — fetch this URL to this file,
  keep going in the background. A podcast or photo tool would want the same.
- **Requested upstream:**
  [lightphone/light-sdk#187](https://github.com/lightphone/light-sdk/issues/187)
  (31 Aug 2026) proposes a `background-transfer` capability in detached audio's
  shape, with the throttle measurements attached. Light agrees in principle,
  but is waiting on a LightOS way to show and cancel work in progress; no
  movement since 1 Sep.
- **Revert:** delete `LightTransferService.kt`, its calls in `Downloader.kt`, and
  the service and permission from the SDK manifest.

### Hardware volume keys — CLOSED by LightOS, 16 Nov 2026

The rocker used to turn the ringer when a tool forwarded it, so Amp kept the
keys from LightOS and let Android turn media volume, without the LightOS panel
([#189](https://github.com/lightphone/light-sdk/issues/189)). On the LightOS
that shipped with SDK 0.2.7 a forwarded press turns media volume and shows the
panel, in front and behind. The pass-through is gone; Amp forwards the keys like
any tool. #189 is still open upstream.

### Opening on the player from the lock screen — to ask

- **Need:** tapping the song or artist on LightOS's lock-screen now-playing
  opens the tool on its player, the way the stock Music tool does.
- **Now:** the tool opens wherever it was left. The SDK's `sessionActivity` is
  the plain launch intent, the same one the launcher sends, and a tool never
  sees intents, so it can't tell the two apart.
- **Would fix it:** the SDK tags the `sessionActivity` intent and tells the tool
  when a launch carries the tag (the activity is `singleTask`, so a warm launch
  arrives in `onNewIntent`). For example a `StateFlow` the tool watches and
  consumes, or a screen callback. Built and tested on the phone 16 Nov 2026,
  then removed: it added four store-build errors.
- **Requested upstream:** not yet.

### Colour

- **Need:** album art in colour. The LP3's greyscale is a device-wide
  accessibility filter, not the panel — a screenshot comes out in full colour.
- **Now:** `LightDisplayColor` writes `Settings.Secure` to switch the filter off
  while Amp is in the foreground, with a marker file so a crash cannot strand the
  phone in colour. Needs `WRITE_SECURE_SETTINGS`, granted once over adb.
- **Not in a submitted build:** it lives in the debug and release manifest
  overlays, never in `src/main`.
- **Would replace it:** a per-tool exemption requested in `lighttool.toml`. A
  photo, camera or maps tool would want it too.
- **Requested upstream:**
  [#190](https://github.com/lightphone/light-sdk/issues/190).
  Light was checking with its designer (3 Sep 2026); nothing since.
- **Revert:** delete `display/LightDisplayColor.kt`, its two calls in
  `LightActivity`, the app's toggles, and the permission from the debug manifest.

### Bluetooth

- **Need:** see paired devices, connect and disconnect, and start pairing, from
  the tool's own output screen.
- **Now:** nothing. Amp's Output screen lists "This device" and any network
  speakers it finds, with a Bluetooth row that is permanently disabled and a note
  saying Light handles the routing.
- **Why not in the tool:** `BluetoothManager` needs `getSystemService`, which the
  sandbox blocks. So does handing off — opening the system Bluetooth screen needs
  `Intent` and `startActivity`, both blocked too. There is no route at all, not
  even a bad one.
- **Would replace it:** either would help, smallest first —
  - an SDK call that opens the system Bluetooth screen, or
  - paired devices with connect and disconnect, alongside the audio API.
- **Requested upstream:**
  [#191](https://github.com/lightphone/light-sdk/issues/191),
  on Light's backlog since 3 Sep 2026.
- **Why it belongs in a music tool:** choosing where sound comes out is part of
  playing it. Today, connecting headphones means leaving Amp for Settings and
  coming back.

### Casting — not a gap (since 15 Oct 2026)

- **Need:** play to a speaker on the network.
- **Now:** `DlnaCast` in the tool (`playback/output/dlna/`) — SSDP discovery
  and SOAP control written by hand. It only needs `java.net`, which the sandbox
  allows, so it ships in store builds. It used to sit in the SDK as a spike on
  the mistaken belief that a tool couldn't do this.
- **AirPlay too:** `playback/output/airplay/` needs `java.net` and
  `android.media` (MediaExtractor, MediaCodec), both allowed. mDNS goes out as
  legacy-unicast queries, so it needs neither NsdManager nor a multicast lock.

### The media session while casting

- **Need:** whatever reads the media session sees and steers the speaker
  while Amp casts: a launcher's playback controls, Bluetooth buttons, and
  LightOS if it ever shows them.
- **The gap:** the session belongs to the SDK's player, and a tool can't put
  a remote player behind it. Left alone, the session showed the phone's paused
  player at 0:00 on the song casting began with, and its buttons went to that
  player. With that player paused, media3 also dropped the foreground service:
  Android froze Amp ten seconds after it left the screen, and the speaker
  played out its song and stopped.
- **Now:** while an output has the sound, the phone's player plays a silent
  stand-in (`playback/StandIn.kt`). It is one silent MP3, named and timed like
  the output's song and kept at its position and play state. A press that
  reaches it goes to the output. Playing, it keeps the service in the
  foreground, so the speaker is steered with Amp off screen.
- **Costs:** the phone's audio path runs, playing silence, for as long as a
  cast plays. A pause the phone makes on its own (a call, headphones unplugged,
  another app) pauses the speaker too. The volume keys still can't reach the
  speaker when Amp isn't in front.
- **Would fix it:** a way to hand the session a remote player, which is
  media3's own route for casting: a player with `PLAYBACK_TYPE_REMOTE`,
  swapped in with `MediaSession.setPlayer`.
- **Requested upstream:** drafted, not posted.

### Allow-listed libraries in the store build

- **Need:** a dependency on the plugin's allow-list builds in Light's store
  builder too.
- **Was:** the builder ran offline, and its cache held only what the SDK's
  sample tool resolves. `material-icons-extended` is allow-listed but was not
  in it, so the 46 glyphs Amp uses are vendored in
  `ui/components/MaterialGlyphs.kt` and held against the library by
  `MaterialGlyphsTest`.
- **Since SDK 0.2.0:** the builder fetches anything else a tool declares
  through a build-time Maven proxy (`light-sdk/builder/README.md`), so the
  artifact should now resolve there. Kept vendored until a real dashboard
  build proves it.
- **To revisit:** after Amp's first build on Light's dashboard. If it
  resolved `material-icons-extended`, revert as below.
- **Revert:** delete `MaterialGlyphs.kt`, and restore the `implementation` line
  in `tool/build.gradle.kts` and the icon imports in `Primitives.kt`.

### The detached player is bound to the activity, not the app — FIXED in 0.2.14

Fixed upstream by Amp's own commit in light-sdk#390 (2 Dec 2026): the controller
is built from the application context. Proven on Audio Demo on LightOS 606, with
and without the fix. Amp's `LateUnbindGuard` can go once that's confirmed in
everyday use; the history below is kept for reference.


- **Need:** a detached player that outlives its screens — the feature's whole
  point — without the process dying when the activity behind it goes.
- **The fault:** `DefaultLightAudio.newPlayer` hands `sealedActivity.activity`
  to `LightAudioPlayer`, which builds the media3 `MediaController` against it
  (`connectDetachedPlayer`). media3 keeps that Context raw and unbinds through
  it. Proven on the phone on 9 Oct 2026, and again on 19 Oct on Light's own
  Audio Demo at 0.2.1 with nothing forced, every step in the log with the same
  connection id: Android destroys the activity while the process lives, and
  logs that it has *leaked ServiceConnection
  …MediaControllerImplBase$SessionServiceConnection*, dropping the binding.
  Amp keeps the handle. Paused, media3's 10-minute foreground timeout lets the
  service out of the foreground, Android stops it as an idle background
  service (`am_stop_idle_service`), media3 releases the controller and posts
  its unbind against the dead activity, and the process dies with
  `IllegalArgumentException: Service not registered` on the main looper,
  where no caller can catch it. The SDK's own 15-minute idle stop never fires
  while a handle is open. Seen on three days in a row in ordinary use
  (6–8 Oct 2026), noticed on a reopen because the process was frozen.
  Repro, which works on Audio Demo too: play detached, press Home, then
  `adb shell am stack remove <root task id>` *while it plays* (the leak is
  logged at once), `adb shell input keyevent KEYCODE_MEDIA_PAUSE`, and leave
  the phone alone: about 11 minutes later Android stops the idle service and
  the tool crashes. Removed while paused, media3 stopped the service first
  and nothing crashed on our try. (A 2026-09-22
  diagnosis blamed a double unbind; media3 1.10.1 cannot do that.)
- **Ask Light to fix it — and first, if the mitigation below is ever judged
  to break SDK compliance.** The mitigation absorbs an exception on the main
  thread, which a reviewer could read as hiding crashes; the author's rule is
  that the moment it counts against the tool, getting this fixed upstream is
  the priority. Not yet reported: the issue is drafted with the Audio Demo
  repro and its log (19 Oct 2026). Light dropped a Disconnected state on 13 Oct
  (`5fd46e5`), reasoning that an established connection can't drop; the repro
  shows it can.
- **Would replace it:** two or three lines in the SDK — build the detached
  controller against `context.applicationContext`, as `LightServiceConnection`
  and `LightNfcReader` already do for their own bindings.
- **Now:** two halves, both in `tool/`. `playback/LateUnbindGuard.kt`,
  installed as the first line of `App.boot`, posts one message that runs the
  main looper inside a try. It absorbs an `IllegalArgumentException` only when
  `isLateMediaUnbind` (`playback/LateUnbind.kt`) recognises it — the
  *Service not registered: …MediaControllerImplBase$SessionServiceConnection@*
  message, thrown in `LoadedApk.forgetServiceDispatcher` under
  `ContextImpl.unbindService`, then media3's controller frames and directly
  beneath them `Handler.handleCallback` — and rethrows everything else as it
  was. Each absorb is logged under `AmpLife` with a count, the full stack the
  first time. It matches class names, so it relies on the `-dontobfuscate` in
  `assets/r8/keep-names.txt`, and `scripts/release-mapping-check.sh` fails a
  release build whose mapping renamed `SessionServiceConnection` or moved
  media3's posted release out of a `MediaControllerImplBase` class. It is run
  after every local release build, before tagging, since those are the builds
  that ship; `store-build-check.sh` runs it on the store build too, which only
  gets that far once the store build compiles. The other half:
  `PlaybackController.attach` replaces a handle still held when a new activity
  boots — releases it and makes the new one in the same main-thread turn,
  with no back-out teardown, so playback, the queue and any cast
  carry on (`AmpLife: new activity: handle moved over`). Around it: a pending
  start plays whatever handle is current when the server answers, an old
  screen's back-out can't release a newer activity's handle, and the deferred
  Main blocks that steer the service as a whole read the handle again instead
  of using the one they captured. The ones tied to the handle they checked
  still drop on a change: a missed seek's reload (`verifyNativeSeek`,
  `serverSeek`) and the stream-died retry. The queue's re-resolution drops its
  edits too, but puts its memo back to what the service holds and asks again,
  so the next connected handle still gets them. And a new handle's collectors
  wait for it to connect, where they used to copy its placeholders over the
  screen: a reopen or a handover flashed 0:00, showed paused (a press then
  resumed instead of pausing), and on the last second of the last track could
  rewind the live service. A service that moved to another track while no
  handle listened is landed on before they start, at its own position
  (`connectLanding`); the index collector used to zero it, and paused, the
  reopen showed 0:00 for good. A handle the SDK releases because its
  connection failed is dropped (`AmpLife: player handle released before it
  connected`) rather than kept to throw at the next press.
- **Revert,** once the pinned SDK builds the detached controller from
  `context.applicationContext`: delete `playback/LateUnbind.kt`,
  `playback/LateUnbindGuard.kt`, `LateUnbindTest.kt` and
  `scripts/release-mapping-check.sh`, and take the mapping check out of the
  release steps; take `LateUnbindGuard.install()`, its comment and import out
  of `App.boot`; drop the late-unbind paragraph above `-dontobfuscate` in
  `keep-names.txt` (the line stays, for readable traces); drop the call to the
  mapping check from `store-build-check.sh`, with its comment and header
  paragraph, and set its help range back to `2,27p`. The handover can stay,
  as it is harmless with a fixed SDK; reword the `attach` and `handOver` KDoc,
  which justify it by the stranded activity binding and the crash
  `LateUnbindGuard` absorbs — with a fixed SDK it is a tidy swap. To drop it
  as well, `App.boot` calls `playback.bind` again (public, with its
  `if (player != null) return` back), `attach`, `handOver`, `handleOwner` and
  the first-reading rule in the `deviceVolume` collector go, and `release`,
  `App.shutdown` and `BootScreen` lose the owner. The handover's mentions go
  with it: the `player` KDoc, `[handOver]` in the `handleJob` KDoc, the last
  sentence of the `bindJob` KDoc, the parenthetical in `release`, the
  `attachHandle` KDoc, and the comments in `attachHandle` that name it
  (`git grep -n -i handover` on `PlaybackController.kt` lists them all; the
  one in `fallBackOffline` is a Wi-Fi handover and stays), and the handover
  in the player-handle paragraph of `ARCHITECTURE.md`. The kept re-reads,
  and `reresolveQueue`'s dropped edits, give a new activity taking the player
  over as a reason; without the handover it is a back-out releasing the
  handle in between. Keep the rest either way: `@Volatile player`, the
  current-handle reads, the handle collectors waiting for the connection, the
  landing at connect, `reresolveQueue` putting its memo back, and
  `handleLost` each fix something a plain reopen after a back-out gets wrong
  too (a handle read across threads or after its release, the 0:00 flash,
  0:00 on a service that moved on, a re-resolution lost to a back-out, a
  crash after a failed connection), and the `bind`/`attachHandle` split is
  where that wait lives.

### Copy and paste in text entry — light-sdk#45, in progress at Light

- **Need:** paste what was copied in LightOS (Notes, Messages) into a field —
  Bandcamp's generated logins are too long to type — through LightOS's own
  hold-the-text menu of Copy, Paste and Clear.
- **Now (24 Nov 2026):** fields type in LightOS's keyboard app through the SDK's
  `editText` (0.2.9); search keeps the LP3 keyboard in its own page, driven by
  the keyboard library's public `TextFieldKeyboardCallback`. Neither offers paste
  or a hold menu yet; Amp's own editor and its Clear menu are gone.
- **Would replace it:** #45 — copy/paste in the SDK's text inputs and to and
  from LightOS. Light is doing it internally and asks for no duplicates or PRs.
  It comes in a "big keyboard push" once the Backups work (#285) ships
  (10 Oct 2026).
- **Revert:** nothing left to revert.

## Answered upstream, not yet adopted

### Tool Manager — Bandcamp Login IN USE; music from a computer PARKED until the Tool Manager is finished (24 Nov 2026)

Amp declares `tool-manager-provider` with two folders, Music and Playlists
(`data/ToolManagerFolders.kt`). For now only the Bandcamp Login form is
offered: Local Music stays on `Music/Amp` until the Tool Manager is finished
(user, 24 Nov), and the Music and Playlists folders come back then (commits
6c7f60a, 19b0cca, b6342f4). The Tool Manager (0.0.18) can't make folders or
upload into one; asked of Light. Light confirmed on
[#350](https://github.com/lightphone/light-sdk/issues/350) that uploads only go
to the tool's private folder; LightOS lists SDK tools in its Tool Manager from
the beta after 600. The notes below are from before.


- **What it is:** a tool that declares `tool-manager-provider` in
  `lighttool.toml` shows up in LightOS's Tool Manager, a page the user opens in
  a computer's browser to move files to and from the phone
  (`light-sdk/docs/tool_manager/README.md`). Light's own example of a use is a
  music tool taking a user's library.
- **For Amp:** upload albums straight into Local Music, with no cable and no
  storage permission. Uploads land in the tool's own `files/shared/<path>`,
  and LightOS calls `onToolManagerDataUpdate()` on the entry point once they
  settle, where Amp would rescan.
- **On the phone (LightOS 582):** Tool Manager sits under Settings → Debug →
  File Manager, as a QR code. From a computer, open `scan.thelightphone.com`
  and show the code to the webcam; a link from Light's dashboard is next on
  their list ([#264](https://github.com/lightphone/light-sdk/issues/264)).
- **Why not yet:** the Tool Manager's own README still calls support for SDK
  tools "soon", so check that LightOS lists a tool before building it; Light's
  `examples/tool-manager-demo` is the quick test. It also means a second root
  beside `Music/Amp` for `LocalLibrary` to scan.

### Detached audio — PR #148: ADOPTED, 31 Aug 2026

`newPlayer(playback = Detached)` + `capabilities = ["detached-audio"]`; the
plugin emits the service and its permissions into the tool manifest. Every one
of our player additions rides the `Player` interface, which the detached
`MediaController` implements. The background-audio section above has what
little remains ours. Volume keys: see Hardware volume keys above (closed).

### Connectivity — PR #166: adopted, gap closed

`LightConnectivity` gives connected/Wi-Fi/metered and an observer. Amp took it
in 0.5.0 (as a verbatim backport, replacing an interface-polling heuristic);
since the 0.1.1 pin it is plain upstream code and the backport patch is gone.
The tool's `Connectivity.kt` remains only as a thin metered-ness wrapper for
the data-mode gates.

## Data modes — what "Wi-Fi Only" cannot be given today

Amp has a mode whose promise is that no cellular data is used. Everything the
tool's own code sends goes through one wall (`NetworkGate`) and is store-legal
as it stands. Two things it cannot reach from inside the sandbox, as of
0.2.1. None of them is a dependency: Amp works around each, and says below
what the workaround costs. **These are requests, not blockers.**

| Request | Why | What Amp does meanwhile |
|---|---|---|
| ~~**A network policy for the player**~~ — **not needed since 20 Oct 2026.** | The player fetches with its own HTTP stack, and a tool has no say over it. | Amp never hands the player a server's address: it streams only through `StreamProxy`, which asks the rule at every request and while it serves. When the door isn't up, nothing streams and Now Playing says so. The SDK patch is gone. |
| **Sockets bound to a network** — e.g. `LightConnectivity.unmeteredNetwork(): Network?`, or a `SocketFactory` bound to it. | The rule can only be asked about the phone's *default* network. If the default moves from Wi-Fi to cellular between the check and `connect()`, one TLS handshake (a few KB) leaves on cellular before the request is refused. `Network.bindSocket` closes that race; it needs `ConnectivityManager`, which a tool is not given. | Check before DNS, before the socket, and again on the wire; close every socket when the rule closes. No request or response byte leaks; one handshake can. |
| **The default-network callback in `observeNetworkStatus()`** | `registerNetworkCallback(request)` hears networks appear, change and vanish, but is not guaranteed to fire when the default moves from a weak Wi-Fi to cellular while both stay up — the one change that flips `isMetered`. | Re-read `currentStatus` every 3 s while playing or waiting, once a second while a download queue is held, and when the window regains focus. |
| ~~**A resume hook for screens**~~ — **not a gap.** `SimpleLightScreen.willShow()` already fires from `LightActivity.onResume`, for whichever screen is showing. | A process frozen in the background hears of a network change late or not at all; returning to the tool is the moment to look again. | Still `LocalWindowInfo.isWindowFocused` on `BootScreen`, which only fires when the library is the screen showing. To do: move it to `willShow`. |
| ~~**Cleartext to LAN servers and to loopback**~~ — **closed in SDK 0.2.0.** | The `cleartext-http` capability (light-sdk PR #223) writes `usesCleartextTraffic` into the generated manifest, so store builds reach `http://` servers too. | Declared in `tool/lighttool.toml`. The manifest-overlay line and `data/Cleartext.kt`, which explained the refusal, are gone. |

## Smaller additions

Already written as patches; see [SDK-PATCHES.md](SDK-PATCHES.md), which is the
authority. The player rows went upstream in 0.2.14 (light-sdk#390, merged 2 Dec
2026), and Amp now uses the SDK's own names. The last column
says what we mean to do about each: some are worth asking Light for, and some
Amp could stop needing on its own.

**Plan (changed 2026-10-19):** light-sdk's CONTRIBUTING closes PRs without an
issue Light has okayed, so each ask goes in as a small issue first, and a PR
follows the green light. The asks went in on 23 Oct 2026: issues
[#298](https://github.com/lightphone/light-sdk/issues/298),
[#299](https://github.com/lightphone/light-sdk/issues/299) and
[#300](https://github.com/lightphone/light-sdk/issues/300), and comments on
#217 and #218.

| Gap | Why | Next |
|---|---|---|
| ~~Playback state, `playWhenReady`~~ — **closed in 0.2.14** | `isPlaying` is false both when paused and while rebuffering, so a tool can't tell a pause from a wait, nor see a finished queue (Amp infers it from the position). Amp reads `playWhenReady` in nine places. | Amp reads `playWhenReady.value`; `playbackState` is there too. |
| ~~`repeatMode`~~ — **closed in 0.2.14** | Repeat off / all / one. Done in the tool it isn't gapless, and it stops once you leave a detached tool. | Amp sets `LightRepeatMode`. |
| ~~`setMediaQueueAt`~~ — **closed in 0.2.14** | Restoring a queue mid-song: `seekTo` right after `setMediaQueue` lands at 0, because the duration isn't known yet. | `setMediaQueue(items, index, startPositionMs)`. |
| ~~`playbackGain`~~ — **closed in 0.2.14** | ReplayGain, which Amp has taken out until this exists: there is no other way to set a player's volume. | `LightAudioPlayer.volume`. ReplayGain can come back; not done yet. |
| ~~`deviceVolume`, `setSystemVolume`~~ — **closed in 0.2.14** | The Output page's fader on This device. A tool can't reach `AudioManager`. | `deviceVolume` and `setDeviceVolume`. |
| ~~`setHandleAudioBecomingNoisy(true)`~~ — **closed in 0.2.14** | One line on the builder. Without it, unplugging headphones leaves music playing out of the speaker. Doing it by hand needs a `BroadcastReceiver`, which the sandbox blocks. | The SDK sets it for music and speech. |
| ~~`replaceRange()`~~ — **closed in 0.2.14** | One queue update instead of one per item; an empty range appends. Reordering by repeated `moveMediaItem` rebuilds the session queue per move, and a few hundred moves exhausts memory. | `replaceMediaItems` and `addMediaItems`. |
| ~~Room migrations~~ — **closed in 0.2.3** | `buildDatabase` took no builder, so a tool could not register a migration. [#281](https://github.com/lightphone/light-sdk/pull/281) added a `configure` block; `App.kt` now sets `fallbackToDestructiveMigration` itself and the patch is gone. Every schema change still wipes the user's cache and download index. | Amp's own call: real migrations are possible now. |
| `hasRuntimePermission` | LightOS answers music access from its policy, and can say Blocked to a phone that granted it. | Could drop: any audio file visible in `Music/Amp` proves access. |
| ~~`TextInputKeyboardCallback`~~ — **dropped 24 Nov 2026** | Was copied to put a keyboard under the search results. Search now uses the keyboard library's public `TextFieldKeyboardCallback`. | Nothing copied any more. |

## Blocked above the API

- **Physical buttons.** The side buttons and dimmer wheel are behind a LightOS
  token trust-gate. A side-loaded tool cannot bind them and no SDK patch changes
  that.
- **The stock Music tool's library.** Not the storage — the metadata. Corrected
  2026-09-03, having actually looked: the files sit in
  `/storage/emulated/0/Download/Persisted/Music/` (shared storage, alongside a
  `Podcasts/` sibling) and *are* indexed in MediaStore, so reading them is
  probably possible today. What is missing is anything to show. The filenames
  are UUIDs, the files carry no real tags (only ffmpeg's `TSSE`/`TXXX`
  leftovers — no `TIT2`, `TPE1` or `TALB`), and MediaStore holds
  `title=<the UUID>, artist=<unknown>, album=Music`. The real titles live only
  in `com.lightos`'s private database. So a tool could list six tracks named
  after their UUIDs, which is not a library. Amp reads its own folder, which is
  why local files go in `Music/Amp`. Worth re-checking after the Music tool
  rework: if it starts writing real tags, this closes by itself.
