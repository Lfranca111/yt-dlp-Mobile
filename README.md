# yt-dlp Mobile 1.0.92

An Android Studio project that runs yt-dlp directly on an Android phone. It uses
the `youtubedl-android` wrapper, bundled Python, and bundled FFmpeg; no desktop,
Termux, or server is required.
## Changes since 1.0.87

The current source update is **1.0.92**. It includes the 1.0.88–1.0.90 compatibility work, the later diagnostics/clean-session changes grouped under **1.0.91**, and the 1.0.92 server-discovery additions. Check [GitHub Releases](https://github.com/Lfranca111/yt-dlp-Mobile/releases) for published APK availability.

- **Current website servers:** eligible h123-family pages can be recognized from compatible configuration and detail controls without requiring one particular provider hostname. Server destinations can use new domains, embed prefixes and numbers beyond six. Same-origin scripts and module-preload references are inspected without depending on a fixed filename.
- **Static and rendered recovery:** existing specialized/native methods are retained. Missing compatible server mappings can use the website's selected control and player frame, and unfamiliar eligible providers can use bounded background-browser preparation. Explicit server/audio choices are not silently replaced; the intended movie/episode still has to match.
- **Newer AniWaves layouts:** additional episode/audio/server-control discovery supplements the earlier methods. A listed server is not a guarantee of successful playback or download.
- **Subtitle presets:** choose a language, an Original variant such as `en-orig`, or all available languages while retaining the editable subtitle expression.
- **Optional clean sessions:** Main's checkbox below the two Browser Assist buttons applies to assisted downloading and recording. Monitoring rules can separately exclude saved cookies and website data. The normal saved session is preserved.
- **Clearer diagnostics:** Google cookie-error detection, HTTP/WebView errors, server mapping and preparation evidence, and local FFmpeg/finalization reporting help separate recognition, access, transfer and saving failures.
- **Media validation:** header-only MP4 output is not treated as a completed video. Retained material can still be available for local recovery, subject to validation.

These additions reduce dependence on specific current layouts and links; they do not guarantee support for every future website change, nested player, sign-in flow or protected stream. See [website support and caveats](docs/USER_GUIDE.md#website-support-and-dedicated-handlers).

## Earlier additions through 1.0.87

These features were introduced in **1.0.75–1.0.87** after the 1.0.74 baseline and remain part of the app. See the [changelog](CHANGELOG.md) for release history. New users can start with the [User Guide contents](docs/USER_GUIDE.md#contents); there is no need to read each historical update first.

- **Save post as text** on Main opens a browser for exporting a readable post as **Plain text (.txt)** or **HTML copy (.html)**. Exports include the title and body. HTML keeps supported basic formatting and links for offline reading.
- Save post supports identifiable Reddit posts, X posts, compatible article/post pages and scoped Facebook detail posts. Supported Facebook Reel detail pages can supply an authored caption for review. The exported file contains text rather than the post's images or video.
- **Review selected text** lets you check or edit a draft, paste copied text, go **Back to page**, or **Retry auto**. Expand **More / See more** yourself before saving a truncated post. Selection happens on the page with the review dialog dismissed.
- Saved TXT/HTML exports appear alongside completed media in **Queue & history**, ordered by saved time, with **Open saved file**. Existing saved-post history is migrated where a save date can be recovered.
- Browser Assist, monitoring browsers, custom-source setup and background monitoring rendering block requests to open extra windows or tabs. Links that navigate the current browser still work.
- Collections prefer a verified larger image for the same page when available, retain page identity/order and fall back to the earlier URL when needed. Tailspace duplicate-preview handling was improved.
- Comic monitoring keeps routine no-new-page checks quiet. New-page/download activity still alerts, and check results and errors remain in history/logs.
- **Add images to existing PDF** lets you choose a PDF, select and reorder additional image pages, and save an updated copy.
- AstalaVR has a verified MP4 range-download fallback for eligible 403 failures and additional mobile request diagnostics. **Stop & save** has shutdown-race, finalization and export-stability improvements.

Install a published APK over the existing app using the same signing identity. Developers should merge the applicable source patches into the complete project.

Download video/audio, record supported live streams, save image/comic collections, and create or append image pages to PDFs. Monitoring can check supported upload/live sources and comic updates, with notifications or automatic media tasks according to the saved rule.

Media processing runs on the device. The app uses yt-dlp for regular downloads, an embedded browser for assisted capture, and FFmpeg for media processing.

[Get started](#download-and-install) · [User Guide](docs/USER_GUIDE.md) · [Website and monitoring support](docs/USER_GUIDE.md#website-support-and-dedicated-handlers) · [Build Guide](docs/BUILDING.md) · [Changelog](CHANGELOG.md)

## Download and install

1. Open [GitHub Releases](https://github.com/Lfranca111/yt-dlp-Mobile/releases).
2. Download the **.apk** from the releases page.
3. Open the APK on your Android device. If Android asks, allow installation from the browser or file manager you used.
4. Open **yt-dlp Mobile** and allow the permissions needed for the operation you choose.

**Requirements:** Android 10 or newer, an internet connection for downloads, and enough free space for downloaded media and temporary processing files.

The APK is the installable app. GitHub's **Source code (zip)** and **Source code (tar.gz)** downloads are for developers, not APK installers. Updates must use the same application ID and signing key as the installed app. Install over the existing app to retain settings, rules, queue history, and retained recovery files; do not clear app storage. A changed-files source ZIP is a patch for a complete project, not an installable app.

## Features

- Paste/share a supported video or playlist URL
- Best-quality, MP4-compatible, MP3, M4A, and original-format presets
- Playlist toggle
- Manual/automatic subtitle options, editable language expressions and normal/Original language presets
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
- Optional isolated clean Browser Assist for Main downloads and recording
- Per-rule monitoring choice to exclude saved cookies and website data
- Upload/live monitoring with shared media task preparation and queue controls
- Supported comic/image collections with larger same-page image selection
- Comic update monitoring with quiet no-new-page checks
- Ordered image-to-PDF conversion and appending new images to an existing PDF copy
- TXT/HTML post export and shared Queue & history entries
- Clear validation for missing or Android-incompatible custom arguments
- Background stream recording from continuous HLS/DASH playlists or a YouTube live page
- Stop-and-save or cancel-and-discard recording controls
- Network/VPN change detection and one automatic fresh-link retry
- Automatic single-connection fallback after parallel 403/429/fragment failures
- Offline instructions and troubleshooting, plus copyable diagnostic logs
- System-bar inset handling on the main, browser, and instructions screens
- Continue-or-discard warning if a recording starts without an audio track
- Validate captured/retained media before reporting a saved result; an empty error message alone does not establish success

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

### Clean Browser Assist

The optional checkbox below **Browser-assisted download** and **Browser-assisted stream recording** on Main applies to both buttons. Leave it off to use the normal shared embedded-browser profile; enable it to start with a fresh isolated profile without the existing shared cookies/storage and with no-cache mode. The existing imported cookie file is excluded from the related clean operation, and the flag follows the related media handoff. Normal Download, Save post, Collections and comic checks are not globally converted to clean operations by this Main option.

A clean page can receive fresh cookies or let you sign in during that browser session. It does not replace the normal saved login or provide a persistent account session for future clean monitoring checks. Clean-profile cleanup is attempted without deleting the shared profile; WebView may defer profile deletion, and temporary profiles are never reused.

Clean mode requires isolated-profile support in Android System WebView. If unsupported, the app reports that instead of silently reusing the normal saved profile. Update WebView or knowingly turn clean mode off. Clean mode does not guarantee access or working Google sign-in.

If Google displays a cookie-settings error in Main or monitoring Browser Assist, the app can report that specific page and sanitized host/stage evidence. One user-reported case recovered after clearing app cache/data; that is an observed workaround, not proof of the exact cause. Prefer a clean-session comparison before considering an app-data reset. **Clear storage/data resets app-private settings and sessions and can remove rules, history and retained recovery material; it is not the same action as Clear cache.**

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

## Subtitles and Original language presets

Enable **Download subtitles**, then use **Choose subtitle language** or edit the expression directly. Choosing a preset fills the field and does not start a download.

| Expression | Request |
| --- | --- |
| `en.*` | Available English subtitle variants |
| `en-orig` | The English track labeled `en-orig`, when exposed by the extractor |
| `ja-orig` | The Japanese track labeled `ja-orig`, when exposed |
| `en.*,es` | English variants plus Spanish |
| `all` | All exposed subtitle languages |

Original presets do not automatically detect the original spoken language or create an unavailable track. **Include automatic subtitles** is a separate option. Use the webpage link rather than only a direct media URL when requesting captions. **Subtitles file only** can export captions without downloading the video.

## Monitoring and saved sessions

Use a supported channel/profile/series link in Monitoring for uploads, live streams or both. Detection, media preparation, recording/download and final saving are separate stages. Test a short task through saving before relying on unattended automation. Failed checks retain the prior baseline; unknown is not offline. Comic update monitoring has separate collection/baseline controls and does not automatically rebuild an existing PDF.

With normal session behavior, applicable imported cookies or the saved embedded-browser session can support access. Importing cookies does not log you into the embedded browser, and signing into that browser does not replace your imported file. Credentials should be configured only where the website needs them.

In Add/Edit monitoring rule, **Do not use saved cookies or website data for this link** saves a clean policy for that rule. Use the existing **Test link / Check now** after saving. The clean policy follows related download/recording tasks and clean browser inspection; it does not clear the normal profile or change another rule. Account-only sources may fail without the saved session. A separate one-off Check without cookies button and separate persistent imported-cookie files per website are not part of the confirmed update.

Schedules initially use the device's time-zone identifier; saved rules retain their stored zone. Check the zone shown by the editor, especially after travel. Android background limits, website access and network availability can delay checks.

See [the monitoring instructions](docs/USER_GUIDE.md#monitoring), [clean monitoring checks](docs/USER_GUIDE.md#clean-monitoring-checks) and the [per-website tables](docs/USER_GUIDE.md#website-support-and-dedicated-handlers) for supported routes, account requirements and test evidence.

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
2. Open the complete project root containing `app/`, the root Gradle files and the Gradle wrapper in Android Studio.
3. Allow Gradle to sync.
4. Connect an Android 10+ device and select **Run**.

The first Gradle sync resolves dependencies. Use the project's configured JDK/SDK/NDK; the [Build Guide](docs/BUILDING.md) describes the reviewed configuration and complete release checks. The current packaging uses Android NDK C++ runtimes; CMake is not required for the supplied prebuilt overlay. The APK is intentionally large because it includes Python, yt-dlp and FFmpeg.

The supplied 1.0.92 source patch sets `versionName = "1.0.92"` and `versionCode = 151` in `app/build.gradle.kts`. Use a larger code if 151 or higher has already been distributed. An update also needs the same application ID and signing key. Updating the yt-dlp engine or a GitHub tag does not change an already installed app's version label.

A changed/new-files ZIP is not the full project. Apply the 1.0.92 source ZIP at the repository root over complete 1.0.91. The earlier revised clean-session ZIP used app-relative `src/main/...` paths and belongs inside `app/`; inspect each package's layout before merging. Keep all earlier features, assets, classes and dependencies, and build the complete merged tree.

### Testing scope

The 1.0.92 work passed **21 focused JUnit tests** in a desktop Kotlin harness using production helper sources with facades for unrelated Android/rendering/logging/native dependencies, plus injected-JavaScript syntax checks for eight boolean variants. These check the supplied public configuration and compatibility rules; they are not end-to-end provider downloads.

No full 1.0.92 Android build, emulator session, real-provider completed download or exact signed-APK/device playback result was established during that patch work. Preserve the successful local-phone reports for the workflows and versions actually tested. A new server or current layout still needs its own playback/result check. See [the changelog](CHANGELOG.md) for historical evidence and limitations.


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

For dependency notices and the pending application-license review, see [Third-party notices](THIRD_PARTY_NOTICES.md) and the [Build Guide](docs/BUILDING.md#dependencylicense-review).
