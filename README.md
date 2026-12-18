# yt-dlp Mobile 0.5.3

An Android Studio project that runs yt-dlp directly on an Android phone. It uses
the `youtubedl-android` wrapper, bundled Python, and bundled FFmpeg; no desktop,
Termux, or server is required.

## Features

- Paste/share a supported video or playlist URL
- Best-quality, MP4-compatible, MP3, M4A, and original-format presets
- Playlist toggle
- Manual/automatic subtitle options and language selection
- Additional yt-dlp arguments with quoted-value support
- Live progress, ETA, logs, cancellation, and a foreground notification
- Final files exported to `Downloads/yt-dlp Mobile`
- In-app nightly yt-dlp updater
- Automatic YouTube EJS challenge components and retry handling
- Browser-assisted fallback for websites that reject non-browser requests
- Browser cookies, user agent, and referrer passed to captured media streams
- Strict direct-stream validation with in-video ad, preview, wrapper, and tracking rejection
- Fresh signed-stream selection and forwarding of the WebView request context
- Optional maximum-speed mode using eight concurrent HLS/DASH fragments
- Stable cumulative ETA based on observed progress over transfer time
- Automatic nightly engine check once per fresh app process while idle
- App and yt-dlp version display
- Import/remove a protected Netscape-format `cookies.txt`
- Clear validation for missing or Android-incompatible custom arguments
- Background stream recording from continuous HLS/DASH playlists or a YouTube live page
- Stop-and-save or cancel-and-discard recording controls
- Network/VPN change detection and one automatic fresh-link retry
- Automatic single-connection fallback after parallel 403/429/fragment failures
- Offline instructions and troubleshooting, plus copyable diagnostic logs
- System-bar inset handling on the main, browser, and instructions screens
- Continue-or-discard warning if a recording starts without an audio track
- Treat an empty recording error as success while streaming capture chunks

## Browser-assisted mode

If an ordinary download reports HTTP 403 or says that no impersonation target
is available, tap **Browser-assisted download**. The protected page opens in an
Android WebView. Complete any sign-in, age check, or website challenge, start
playing the video briefly, then tap **Detect and download**.

The app uses the real browser session to detect a direct MP4/HLS/DASH request,
then sends that stream plus its cookies, user agent, and referrer to yt-dlp and
FFmpeg. This is a fallback for sites whose webpage blocks the bundled Python
network stack. It cannot capture DRM-encrypted streams or every `blob:` player.
API wrappers, preview clips, analytics requests, and common in-video ad streams
are ignored. If an ad is visibly playing, the app asks you to wait for the actual
video before detection.
For short-lived signed streams, the newest valid candidate is selected and its
safe request headers are passed through to yt-dlp.
SABR/UMP control requests and incomplete media output are rejected rather than
reported as successful browser-assisted downloads.

## Download speed and ETA

**Maximum download speed** is enabled by default. It asks yt-dlp to download up
to eight HLS/DASH fragments simultaneously. A server can still impose its own
speed limit, and ordinary single-file downloads may remain single-connection.
Turn the option off if a site rejects parallel fragment requests.

The displayed ETA uses cumulative progress over elapsed active transfer time.
It waits for a useful sample instead of repeating the rapidly changing
instantaneous ETA reported by individual network updates.

If a VPN, Wi-Fi, or mobile-data switch invalidates a signed media URL, an
ordinary webpage download waits briefly and retries extraction once on the new
connection. Browser-captured direct links cannot be refreshed automatically;
open Browser Assist and capture them again. Maximum-speed downloads also retry
once without parallel fragments after common server rejection errors.

## Stream recording

Tap **Browser-assisted stream recording**, wait for any advertisement to end,
start the actual video, unmute it, then tap **Find stream & record**. For most
sites this requires a continuous HLS or DASH playlist; the app does not treat
single segments or ordinary MP4 clips as ongoing streams. A YouTube live page
can be handed to yt-dlp directly when a playlist is not visible. The browser
stays open while the foreground service records. Keep the player running on
that page, and tap **Stop & save** there when finished. The notification and
main screen can also stop the recording. Closing the browser page or putting
it in the background may interrupt the live session on some sites. Files are exported to
`Downloads/yt-dlp Mobile/Recordings` in their actual container format.
When stopping a live recording, the app saves MPEG transport-stream packets
already written even if yt-dlp leaves a temporary filename. It names these
files `.ts` according to their contents. Interrupted MP4 files with incomplete
container metadata are not reported as successful recordings.
When the captured playlist looks video-only and no matching audio playlist is
found, you may continue or cancel. The app reads the selected HLS playlist to
find a declared audio rendition or a matching low-latency HLS rendition report.
For separate HLS playlists with compatible request headers, the recorder
serves a temporary master playlist on the phone's loopback interface and
opens both renditions on one FFmpeg HLS
timeline. This uses each source's actual media timestamps; no fixed delay is
assumed. When separate credentials or a manual adjustment require two FFmpeg
inputs, the recorder retains the original source timestamps instead of
resetting each input to zero. If a site's timestamps do not match its sound
and picture, the browser recorder
has an Audio sync adjustment in seconds (range -10 to +10). Positive values
delay audio; negative values advance it. The value is remembered per website
and applies to the next recording, so check a short sample first.
For live playlists that switch CDN hosts, FFmpeg opens new HTTP connections
instead of reusing one host's connection on another. If the shared HLS input
fails before saving media, the recorder retries with separate inputs and
timestamp discontinuity correction. Low-latency mmcdn streams use this stable
path immediately; their shifting source timestamps can otherwise create large
jumps in the saved video. This may leave a small constant audio offset on
sites with unreliable source timestamps; the per-site manual adjustment
can correct a constant offset in a subsequent recording.
The mmcdn low-latency HLS path uses persistent connections and overlapping
segment requests to reduce per-segment network overhead. Other HLS sites keep
their original connection settings. The URL-free diagnostic counters report
request attempts, which do not necessarily mean successful segment downloads.
For paired mmcdn low-latency streams, the app now follows both live media
playlists itself, fetches complete video and audio segments, and serves a
short local playlist to FFmpeg. Temporary failures are retried while the
segment remains in the live window. If this path cannot start, the previous
direct FFmpeg capture remains available. The full URL-free request timeline
is exported beside the recording as `recording-...-http-log.txt`; the Copy
diagnostic log button still includes a short summary and recent requests.
The HTTP timeline records request status, bytes and time, and never records
full playback URLs or cookies. The full log is capped at 10 MiB to avoid
filling phone storage. Once a live segment has fallen out of the
server's window, the app cannot reconstruct it.
While a direct stream recording is active, a bounded CPU wake lock keeps the
phone from suspending capture when the screen turns off. The recorder shows
elapsed wall time and media time reported by FFmpeg separately. If media time
stalls, the recording is not receiving the full live stream. On Stop & save,
a large difference is flagged as a partial recording in the app status and
diagnostic log; adjusting timestamps cannot reconstruct missed live segments.
The paired recorder's diagnostic log also reports URL-free counts of playlist
and segment fetch attempts for each track, the age of the last media progress,
and categorized request issues. A capture that stalls without exiting now
produces useful diagnostics after Stop & save; these counts do not prove a
request succeeded, but show where to investigate a partial recording.
The paired recorder locates FFmpeg's unpacked native libraries and supplies
their directory to Android's linker; if the bundle is incomplete it reports
the missing dependency instead of a generic process exit.
The APK includes `libc++_shared.so` for FFmpeg's C++ dependency. Gradle
copies the runtime for each ABI directly from the installed Android NDK;
this project no longer runs CMake or Ninja.
Before recording, the app checks FFmpeg's native startup with the library paths
from every unpacked package (including Python). If a package omitted a versioned
library symlink, it provides a matching filename from the packaged library in
a private cache. An unresolved native dependency is reported before capture.
A filename like `master.m3u8` alone is never treated as proof of audio. When
audio is still uncertain, Continue or Cancel appears before recording. After
Stop & save, Android checks the saved file for an audio track and reports if
none was found. Always check a short recording for sound.
Some sites have no accessible continuous playlist or reject the native download
request; the app cannot record those streams reliably in the background. DRM
video is unsupported. Closing or force stopping the app through Android system
settings also stops its foreground service.

## Updates, cookies, and diagnostics

On each fresh launch, the app checks the nightly yt-dlp engine if no download
or recording is active. An offline or failed check does not prevent use of the
installed engine. The manual update button remains available.

Use **Import cookies.txt** only for a Netscape-format cookie export from your
own browser session. It is copied into private app storage and can be removed
from the main screen. Treat cookie files like passwords. Custom `--cookies` and
`--cookies-from-browser` switches are blocked so a missing value cannot reach
yt-dlp as an opaque Python traceback.

The bottom **Instructions and troubleshooting** screen explains format choices,
403/410 failures, YouTube bot checks, browser assistance, network changes,
recording, and limitations. It never opens automatically. **Copy diagnostic
log** copies the current engine output for troubleshooting.

## Open and build

1. Extract this project.
2. Open the extracted `ytdlpMobile-v0.6.3` folder in Android Studio.
3. Allow Gradle to sync.
4. Connect an Android 10+ device and select **Run**.

The first Gradle sync downloads the Android wrapper and FFmpeg dependencies.
Install the Android NDK from Android Studio SDK Manager if prompted. CMake is
not required. When updating an already extracted older source tree, remove
`app/.cxx` and `app/build` before building; a newly extracted folder has no
cached Ninja state.
The APK is intentionally large because it contains Python, yt-dlp, and FFmpeg.

## Custom arguments

Enter only the part after `yt-dlp`, for example:

```text
--write-thumbnail --embed-thumbnail --embed-metadata
```

YouTube EJS components and normal retries are enabled automatically. The app
owns `-o`/`--output` and output paths so it can safely export completed
files through Android's MediaStore. Executable/config options are also blocked.

Only download media you are authorized to save, and follow the applicable
site terms and copyright law.
