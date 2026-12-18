# Building yt-dlp Mobile

## 1.0.92 release update

This update covers the development work after **1.0.87**, including 1.0.88–1.0.90 compatibility changes, the diagnostics/clean-session work grouped under 1.0.91, and 1.0.92 dynamic server discovery. Earlier test statements retain their historical scope.

The supplied **yt-dlp-Mobile-v1.0.92-changed-files-from-v1.0.91.zip** updates **app/build.gradle.kts** to:

```kotlin
versionCode = 151
versionName = "1.0.92"
```

Use a higher versionCode if 151 or greater has already been distributed. A version change alone does not apply source changes. Build and inspect the complete merged project and the actual APK.

### Source patch sequence and documentation placement

Start from a complete project containing 1.0.87, then merge the applicable 1.0.88–1.0.90 compatibility changes, Browser Assist diagnostics and revised clean-session update grouped under 1.0.91. Then apply the 1.0.92 changed/new-files ZIP over that complete 1.0.91 base, at the repository root. Compare overlapping files against the intended base before replacing them; package names alone do not establish that all changes coexist.

| Package layout | Destination |
| --- | --- |
| Numbered compatibility patches containing app/src/... and app/build.gradle.kts | Repository root |
| Browser Assist diagnostics patch containing app/src/... | Repository root |
| 1.0.92 ZIP containing app/... and UPDATE-1.0.92.md | Repository root |
| Revised clean-session patch containing src/main/... | app/ directory, producing app/src/main/... |
| Documentation files | Locations listed below |

Keep the complete project's wrapper, dependencies, runtime assets and earlier features. Do not delete the app directory or extract app-relative src/main files into a new repository-root src directory. Check that the final browsers contain both the cookie-error diagnostics and clean-session changes; do not assume replacing an overlapping file preserves both.

| File | Repository location |
| --- | --- |
| README.md, when updated separately | README.md |
| CHANGELOG.md | CHANGELOG.md |
| USER_GUIDE.md | docs/USER_GUIDE.md |
| BUILDING.md | docs/BUILDING.md |
| THIRD_PARTY_NOTICES.md | THIRD_PARTY_NOTICES.md |

Use one canonical User Guide. Retain the existing 1.0.87 additions when merging. Do not publish both as competing guides or create filenames such as USER_GUIDE (2).md or CHANGELOG (2).md. Review any existing root-level USER_GUIDE.md and README links before removing or redirecting it; do not delete unique content blindly.

### New dependency and runtime assets

The PDF append feature adds this application dependency.

~~~kotlin
implementation("com.tom-roush:pdfbox-android:2.0.27.0")
~~~

Keep **ComicPdfAppender.kt**, the updated conversion activity/service and the PdfBox dependency together. The 1.0.82 source patch also contains an updated **THIRD_PARTY_NOTICES.md** with the PdfBox entry. Retain it when merging the source patch.

Save post requires the updated **PostTextContent.kt**, **PostTextExport.kt**, **BrowserSessionActivity.kt**, Main controls and **TransferQueueActivity.kt**. The later review/selection flow requires **app/src/main/assets/post-text-selection.js**. Verify that the asset is packaged in the APK.

Popup blocking also updates **MonitoringBrowserSessionActivity.kt**, **CustomSourceActivity.kt** and **MonitoringPageRenderer.kt**. Apply the entire patch set so all embedded-browser routes receive it.

For 1.0.88–1.0.92, keep the new helper classes with their callers: SubtitleLanguagePresets, WatchPageIdentity, H123ServerConfig, AniModernCatalog, H123RenderedServer, BrowserCookiePageDiagnostic and CleanWebsiteSession. Merge the corresponding selector, renderer, resolver, validator, task-handoff and monitoring changes as a coherent update. The reviewed clean-session ZIP is not proof that the earlier separate diagnostics class is also present.

The reviewed app configuration includes AndroidX WebKit 1.15.0, WorkManager 2.10.1, Jsoup 1.18.3 and PdfBox-Android 2.0.27.0. Keep the resolved dependencies required by the source. Clean profiles use AndroidX WebKit multi-profile APIs and require runtime WebView support; the declared library version alone does not guarantee support on a device. No new third-party dependency is established solely by adding the clean-session helper.

### Verification for the new release

Run the documented Gradle build, unit and lint checks on the complete merged **1.0.92** source. Inspect the exact APK's version, signing identity, assets and native libraries. Report actual results and failures with the tested revision; do not infer passing checks from the existence of tests or earlier release results.

Retain and run the existing Save post, popup, recording, collection and PDF tests. The historical post-text fixture command remains:

```bash
python tests/post-text-browser-fixtures.py
```

Run the added compatibility fixtures where present, including GenericPageEvidenceTest, SubtitleLanguagePresetsTest, WebsiteCompatibilityAdditionsTest, CurrentPlayerCatalogTest and DynamicWebsiteServersTest. Retain the minimal public fixture at app/src/test/resources/h123/current-server-config.js. The 1.0.92 tests require that resource; do not package captured cookies, full HARs or private logs as fixtures. Check test-runtime prerequisites against the actual project rather than adding fixture tools to APK dependencies.

On an emulator/device, test current AniWaves and h123 pages with more than one offered server, explicit audio/server choices, legacy paths and Browser Assist. Confirm saved media has playable video/audio; label a deliberately shortened download as partial evidence rather than full-title completion. Test unmapped-server, DNS, access and local-finalization failures separately.

For clean sessions, verify normal saved-session reuse with the option off; isolation with it on; Main download and recording handoff; monitoring Add/Edit, Check now, browser inspection and resulting task policy; preservation of another normal session/rule; unsupported-WebView behavior; cleanup on close/restart; and the Google cookie-error diagnostic in both browser surfaces.

The separate 1.0.92 focused results are recorded below; these release instructions do not establish additional tests as passed. Historical 1.0.71/1.0.74/1.0.87 evidence remains historical. Successful local-phone reports should be retained with their tested workflow and version, alongside separate automated/host/emulator evidence.

This guide covers the **1.0.92 update**. Earlier release/test records below are historical. Use the checked-in Gradle configuration and the built APK as the authority for actual version values.

## Required project files

The repository must contain the complete project, not only a changed-files ZIP:

```text
app/
  build.gradle.kts
  src/main/AndroidManifest.xml
  src/main/java/
  src/main/res/
  src/main/cpp/
  src/main/jniLibs/arm64-v8a/libmedia_arm64.so
gradle/wrapper/
gradlew
gradlew.bat
build.gradle.kts
settings.gradle.kts
gradle.properties
tools/build_arm64.py
tools/verify_arm64.py
```

Keep the Gradle wrapper JAR and properties file. Merge the documentation ZIP at this root: `README.md` and `CHANGELOG.md` belong beside `app/`; `USER_GUIDE.md` and `BUILDING.md` belong under `docs/`. The relative links rely on that layout.

### Changed-files updates

Development update ZIPs should contain only files changed or added against the explicitly stated base. Each package should identify that base and whether its paths are relative to the repository root or app/. Do not include untouched files merely to make the update look complete, and do not treat a changed-files ZIP as a full source checkout.

Merge matching paths over the complete expected project. Keep a backup or commit first. Compare overlapping changes before replacement and retain all earlier features, new classes, assets and dependencies. An APK user can update directly to a compatible newer signed APK; they do not need to install each development source patch.

The revised clean-session ZIP uses app-relative src/main/... paths. Its presence does not update app/build.gradle.kts. Verify the actual merged diff and release version separately. Do not commit generated release outputs, Python caches, cookies or signing secrets.

## Build environment

- Android Studio with the SDK components required by the project.
- JDK 17 for the checked Gradle/Android plugin configuration; configure the Gradle JDK accordingly.
- Android SDK Platform 35 for the documented `compileSdk`/`targetSdk`.
- Android NDK: the current app Gradle task uses its shared C++ runtime for FFmpeg packaging.
- Python 3 if rebuilding or verifying the custom ARM64 library.
- Internet access to resolve Gradle dependencies and download the wrapper distribution on the first build.

The app source reviewed here specifies minimum SDK 29, compile/target SDK 35, Java/Kotlin JVM target 17 and ABI filters `arm64-v8a`, `armeabi-v7a`, and `x86_64`. The earlier repository documentation recorded Android Gradle Plugin 8.7.3, Gradle 8.9 and Kotlin plugin 2.1.0; read the actual root plugin files and `gradle-wrapper.properties` for the project's current values. Do not overwrite a newer working configuration to match an older documentation snapshot or a temporary validation environment.

The ARM64 overlay itself ships a prebuilt library and does not introduce an NDK requirement for that binary. The full app's existing C++ runtime packaging task does require the NDK.

For clean-browser runtime tests, use an Android System WebView implementation supporting MULTI_PROFILE. Test unsupported devices as well: an explicit unavailable result is required instead of automatic shared-profile reuse. Isolation is a runtime capability separate from the app's Android minimum SDK.

## Open and build

1. Open the project root in Android Studio.
2. Install missing SDK/NDK components using SDK Manager.
3. Allow Gradle sync to finish.
4. Connect an Android 10+ device or use a suitable emulator.
5. Build and run a debug APK first.

From the root, on Windows:

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

On Linux/macOS:

```bash
chmod +x gradlew
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Unit tests do not substitute for WebView login, recording, SAF file access, theme/orientation changes, or PDF attachment tests on a device.

Some network fixtures use `jdk.httpserver`. The Gradle configuration makes that API available to unit-test compilation without adding it to the Android app. Use a full JDK 17 that includes its module files.

### 1.0.92 focused validation and remaining checks

Twenty-one focused JUnit tests passed in a desktop Kotlin harness using production parser/fingerprint/resolver sources and limited facades for unrelated Android/rendering/logging/native dependencies. The supplied configuration fixture verifies six captured mappings without a moviesapi.to requirement; other tests cover changed domains/path prefixes/numbers, content identity, explicit versus Automatic behavior, rendered fallback, module-preloaded scripts and cancellation. All eight injected-script boolean variants passed Node syntax checks. The original AniWaves, WCOStream and h123 native method bodies were compared with the reviewed base and are unchanged.

These results do not establish a full Android build, actual WebView callbacks, real-provider playback or a final signed-device result. The available full GitHub project inspected during the patch work still declared 1.0.87; the source patch was assembled against the reviewed later updates. Build your complete merged 1.0.92 project and test its exact APK.

Extend release checks to a compatible moved h123-family domain, a newly declared provider, a server beyond six, static-map and rendered-only recovery, explicit failure without substitution, wrong movie/episode rejection, current subtitle/audio choices, normal/clean sessions and a previously working legacy route. Verify playable media with audio and expected duration. A deliberately shortened test is partial evidence, not proof of full-title completion.

### What development validation establishes

The full debug build and canonical unit suite passed on 1.0.71 (651 passed, two skipped). Later patches had focused source checks; 1.0.74 passed 22 focused tests and a host VK replay decode. A full Android build, unit suite and lint run for the final release revision, and checks of the exact signed APK, remain separate. See the [website coverage tables](USER_GUIDE.md#website-support-and-dedicated-handlers) for test evidence and limitations.

For 1.0.92, record source/fixture checks, builds, unit/lint runs, emulator results and signed-phone results separately. Preserve the user's successful manual mobile testing statements without extending them to every current server, website layout or monitoring workflow. The reported cache/data-reset workaround is one observed device result; it does not prove the root cause or universal recovery. Do not publish requested tests as completed tests.

## Version and launcher icon

The supplied 1.0.92 patch sets these fields in **app/build.gradle.kts**:

```kotlin
versionCode = 151
versionName = "1.0.92"
```

Use a larger code if 151 or higher has already been distributed. Compatible updates also require the application ID and signing key. Rebuild and install the new APK; changing a GitHub tag or the yt-dlp engine version does not change the installed app's version label. The earlier separate 1.0.91 diagnostics/clean-session ZIPs did not update these fields themselves.

Inside `<application>` in `app/src/main/AndroidManifest.xml`, use the generated launcher resources:

```xml
android:icon="@mipmap/ic_launcher"
android:roundIcon="@mipmap/ic_launcher_round"
```

Keep `ic_download.xml` if buttons or notifications use it. The new icon resources belong in `app/src/main/res/mipmap-*` and their referenced drawable resources.

## ARM64 assembly library

The custom library is packaged from:

```text
app/src/main/jniLibs/arm64-v8a/libmedia_arm64.so
```

Its Kotlin adapter is `NativeMedia.kt`, its C bridge is `media_jni.c`, and its assembly files are under `app/src/main/cpp`.

Normal Gradle builds package the prebuilt `.so`; they do **not** automatically recompile the assembly. After changing `.S`, bridge, or header files, rebuild from the project root:

```bash
python tools/build_arm64.py --ndk "PATH_TO_INSTALLED_NDK"
```

For example, supply the full path to the installed NDK version directory, not the SDK root. Build the APK after the native build succeeds.

The optional `media_arm64.cmake` can be integrated into a CMake-based native build. Do not package duplicate versions of the same library through both prebuilt and externalNativeBuild paths.

Other supported ABIs use managed implementations for these helpers. Native loading failures can fall back, but a crash after entering native code is not handled by that loading fallback.

If enabling a custom R8/minification configuration, preserve the JNI names, including:

```proguard
-keep class com.linfranca.ytdlpmobile.NativeMedia { *; }
```

The reviewed release configuration has minification disabled.

### Native verification

```bash
python -m pip install unicorn pyelftools
python tools/verify_arm64.py
```

Prior verification of the supplied library passed 8,666 emulated native behavior checks. JVM adapter tests exercise managed fallbacks. These checks do not certify the release APK's packaging, signing, native loading, or recording behavior.

Native helpers target selected parsing, sorting, and serialization operations. Download speed remains dependent on the network/server, and media encoding remains backed by FFmpeg/platform codecs; no overall speed multiplier is claimed.

## Signed release APK

1. Select **Build → Generate Signed App Bundle or APK → APK**.
2. Use the existing application signing key for an update to an installed release.
3. Choose the release variant and complete the build.
4. Locate the generated APK and label the distribution copy consistently with the actual release, for example `yt-dlp-Mobile-VERSION.apk`. If the release instructions name `ytdlpMobile.apk`, upload that filename or update the instructions to match.
5. Install and test that exact signed file.

Keep the signing keystore and credentials outside the public repository. Keep a private backup: losing the signing key prevents compatible updates to existing installations signed with it.

## Release validation

Use the final release source and the exact signed APK intended for distribution.

- Test regular video/audio downloads, playlists, subtitle-only output, automatic captions, extra options/preset apply behavior, cookie import/removal, share links and normal fallback on a page without a dedicated handler.
- Test dedicated website options and explicit server/audio choices without silently substituting another selection. Check the warning/export case for inconclusive language metadata.
- Test Browser Assist single-source and Download all queueing, zoom buttons, web recovery for app-opening links, sign-in/verification, and expired media rediscovery.
- Test queue concurrency, priority, pause/resume, held preparation countdowns, fresh retry, retained fragments and partial export. Check recovery after an interrupted process without assuming missing live time can be recreated.
- Test recording start, stop/save, discard, stall recovery, unattended timeout, audio timing and the saved file. Start a second recording after the first finishes.
- Test upload baseline/new-item handling, live discovery/preparation, notify-only/automatic actions, independent rule schedules, allowed windows/time zones, network failures, foreground restrictions, restart restoration, and full log export.
- Test YouTube complete-audio selection, player-data HLS recovery, and startup fallback. Check VK upload monitoring with both link forms and verify live recording separately. Test Rumble with signed-in cookies and Vimeo playlist pairing in Browser Assist. A fixture or host check does not verify phone recording.
- Run `lintDebug`; verify the full recording through the last frame and isolate the resume-cache fixture failures before treating them as app regressions.
- Test saved-session reuse and visible agreement/login/verification prompts. Prompts must not be accepted automatically or misclassified as offline. Test uploads/live sections separately for custom monitoring sources.
- Test comic initial/future-page behavior, failed checks retaining the baseline, pending-page retry, and no automatic PDF rebuilding or destructive page reorder/overwrite.
- Test supported collections/listings, page order, folder permissions, linked/embedded PDF videos, and viewer limitations.
- Test Dark/Light/Follow device and all orientation modes while scrolling, typing, opening dialogs, and running a media task. Main navigation should remain pinned only on the three main pages. Check form/browser state, landscape scroll stability and the next task after completion.
- Test notifications, exact/background scheduling access, screen-off behavior and normal app reopening. Android/vendor battery settings and server access remain external constraints.

Verify the APK includes `lib/arm64-v8a/libmedia_arm64.so` when distributing the native overlay and the C++ runtimes required by the existing recorder packaging for supported ABIs. Build from the same source revision that will be tagged.

Additional 1.0.88–1.0.92 cases:

- Subtitle normal/Original presets, custom language editing, missing -orig track and automatic-subtitle toggle.
- Current and legacy AniWaves routes; h123 current server list and explicit-server fallback; provider timing and unavailable/mismatched player behavior. A visible server is not a passing download result.
- Generic modern-page diagnostic evidence without false dedicated-handler recognition.
- MP4 headers without media, transfer versus finalization failures, retained-source preservation and playable local recovery.
- Normal versus clean Main Browser Assist for both download and recording; fresh cookies created within the clean profile; related queue task policy; normal-session preservation and supported/unsupported WebView profiles.
- Monitoring clean-rule persistence/edit/check/inspection/job handoff, and normal authenticated rules continuing to work with clean mode off.
- Google cookie-error status/logging on Main and monitoring; sanitized HTTP/DNS/TLS/timeout reporting. Record what was observed without asserting an unconfirmed IP/session cause.

## Review, commit and push the update

Run commands from the repository root. First review working changes and confirm the ZIP was applied at the correct directory:

```bat
git status
git --no-pager diff --stat
git add -- CHANGELOG.md docs/USER_GUIDE.md docs/BUILDING.md THIRD_PARTY_NOTICES.md
```

The add command above stages documentation only. For a complete app update, review and stage the intended app source/tests/configuration as well. If all remaining working changes are intended and exclusions are correct, git add . can stage them together. Do not commit cookies, keystores, private logs, build output or Python caches.

```bat
git diff --cached --check
git --no-pager diff --cached --name-only
git --no-pager diff --cached --stat
git commit -m "Document 1.0.92 update"
git pull --no-rebase
git push
```

Use a commit message matching the actual staged scope; for source plus docs, describe the full app update. Stop if the whitespace check or pull reports errors. Fix trailing whitespace in the working file and stage it again. If pull reports conflicts, resolve and inspect them before finishing the merge and pushing. Do not force-push merely to bypass a rejected push.

If Git opens its pager and shows (END), press **Q**. If a merge-message editor opens, keep or edit the intended message, save and close it to complete the merge. LF-to-CRLF warnings are line-ending notices and are distinct from a failing trailing-whitespace check.

If GitHub has work you do not yet have, pulling incorporates it; review what was merged. Keep the canonical documentation filenames and inspect accidental duplicates instead of creating a second changelog/guide. Source commits and pushes do not create a GitHub release or upload its APK.

### Publish the verified build

Use a new version/tag for a new release rather than replacing source history under an unrelated existing tag. Attach the verified signed APK under release Assets, make the documented filename match, and retain the source/notices belonging to that exact revision. GitHub's automatically generated source archives are not APK installers. Publishing is a separate maintainer step; preparing these documents does not upload an APK or create a release.

For this update, use the intended 1.0.92 release/tag (for example V1.0.92) and an APK whose inspected versionName is 1.0.92. The Gradle versionCode must increase independently. Confirm the release contains all merged 1.0.88–1.0.92 work and matching documentation; do not retag 1.0.87 as though it were the new build.

## Repository contents and exclusions

Include source, resources, Gradle wrapper/configuration, native source, native rebuild tools, and the required bundled native library. Exclude generated build output, `.gradle/`, `local.properties`, signing secrets, cookies, account/API credentials, personal recordings, and private logs.

Do not blanket-ignore all `.so` files: the custom prebuilt native library is part of this project. Keep APK downloads in release assets rather than committing them to the source tree.

Also exclude __pycache__/ and *.pyc generated by fixture runs, and app/release/ output if that is your generated release folder. Ignoring a path does not untrack files already committed; review tracked/staged files before removing anything from Git. Keep release APKs as release assets. Verify exclusions with git check-ignore and the staged file list rather than treating .gitignore as proof that nothing private is staged.

## Dependency/license review

Read [Third-party notices](../THIRD_PARTY_NOTICES.md) and resolve the pending [application license](../LICENSE) before publication. The wrapper declares GPL-3.0. An app source ZIP alone is not proof that all corresponding-source and notice requirements for bundled binaries are satisfied.
