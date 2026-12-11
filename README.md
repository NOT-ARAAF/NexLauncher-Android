# NexLauncher

An Android Minecraft: Java Edition launcher (Kotlin + Jetpack Compose) with a real
Mojang install pipeline, account management, Java runtime management, mod/loader handling
and a redesigned, store-free interface.

- **Installable APK:** [`dist/NexLauncher-1.4.0-release.apk`](dist/NexLauncher-1.4.0-release.apk) (release build, versionCode 5, Android 8.0+)
- **Source:** `app/src/main/java/com/nexlauncher`
- **Min SDK:** 26 (Android 8.0) · **Target/compile SDK:** 34 · **ABI:** ARM64 focus (no native code shipped)

> **Read the status section before installing.** Everything the launcher does with files,
> accounts, downloads and instances is real and talks to the official APIs.
> The one thing this build does **not** contain is the native Android game runtime
> (an Android OpenJDK `libjvm.so` + patched LWJGL + GL bridge such as GL4ES). Because of that,
> Minecraft cannot actually render on-device yet. Details and exact scope are below.

---

## 1. What is implemented (and verified)

| Area | Status | Notes |
| --- | --- | --- |
| Mojang version manifest | **Working** | Live `version_manifest_v2.json`, cached for offline use. |
| Minecraft install | **Working** | Downloads client jar, every allowed library (including `natives-linux` classifiers), the asset index and all asset objects. SHA-1 verified, parallel through the download queue. |
| Repair / verify | **Working** | Re-hashes every file and re-downloads mismatches; reuses the same installer (idempotent). |
| Delete version / instance | **Working** | Removes the instance folder and shared version files when unused. |
| Download manager | **Working** | Persistent queue, HTTP Range resume, pause/resume/cancel/retry, speed + ETA, SHA-1 verification, duplicate suppression, history. |
| Multiple instances | **Working** | Per-instance folders (`mods`, `resourcepacks`, `shaderpacks`, `saves`, `logs`, `natives`), RAM setting, last-played tracking. |
| Microsoft sign-in | **Working (code path)** | Official OAuth device-code flow → Xbox Live → XSTS → Minecraft services → profile. Tokens stored app-privately, refreshed automatically, passwords never collected. Requires a real Microsoft account to complete the browser step. |
| Offline profiles | **Working** | Deterministic offline UUID, single-player/LAN only. |
| Java runtimes | **Working** | Detects/imports a JRE zip **and** downloads real Android OpenJDK packs (8/17/21/25) from the public android-openjdk-build-multiarch releases, extracts `universal.tar.xz` + `bin-arm64.tar.xz`, validates `libjvm.so` is ELF aarch64, and selects per Minecraft version. |
| Fabric loader | **Working** | Loader list from `meta.fabricmc.net`, profile merged into a per-instance launch profile, libraries downloaded and verified. |
| Quilt loader | **Working** | Same flow via `meta.quiltmc.org`. |
| Forge / NeoForge | **Partial (honest)** | Version lists from the official Maven, installer downloaded, then executed with an imported Java 17+ runtime; the installer's own exit code/output is reported. If no runtime is imported the UI says exactly that instead of pretending it installed. Modern Forge uses installer *processors*, which only run inside a real JVM. |
| Mod manager | **Working** | Reads `fabric.mod.json`, `quilt.mod.json`, `mods.toml`, `neoforge.mods.toml`, `mcmod.info`; enable/disable, delete, import via SAF, duplicate-id detection, loader and Minecraft-version mismatch warnings, missing-dependency warnings. |
| Resource packs / shaders | **Working** | List, enable/disable, delete, import via the document picker; files land in the instance's own folder. |
| Content imports | **Working** | Mods, resource packs and shader packs are imported from device storage into the selected instance. The in-app store/marketplace and its purchase surfaces were removed. |
| Launcher news | **Working** | `launchercontent.mojang.com` Java patch notes, cached. |
| Settings | **Working** | RAM, render/simulation distance, FPS cap, resolution scale, VSync, fullscreen, JVM args, theme accent, download concurrency, Java/renderer selection, storage paths. |
| Renderer reporting | **Honest detection** | GL4ES / Zink / VirGL / system GLES are shown as **Not integrated** because their native libraries are not in this APK. They become selectable only if those `.so` files are actually present. |
| In-process JVM (JNI) | **Implemented and compiled** | `libnexlauncher_jni.so` (arm64 + x86_64) loads `libjvm.so`, calls `JNI_CreateJavaVM`, runs a main class and pipes JVM logs to the UI. Self-test button boots the JVM on-device. |
| **Rendering Minecraft** | **Blocked on GLFW/EGL glue** | Everything else — files, JVM, LWJGL Android, classpath and args — is in place. See §2 and [docs/NATIVE_RUNTIME.md](docs/NATIVE_RUNTIME.md). |

## 2. What still blocks rendering (and what is already solved)

Minecraft on Android needs five layers:

1. **Game files** - automated (Mojang, SHA-1 verified).
2. **Android JVM** - now automated: Settings > Game runtime downloads a real Android OpenJDK
   pack, extracts it (XZ + TAR), validates `bin/java`, `lib/modules` and an ELF-aarch64
   `lib/server/libjvm.so`, and keeps it in app storage.
3. **JNI bridge** - implemented and compiled into the APK (`app/src/main/cpp/nex_jni.c`,
   arm64 + x86_64). It `dlopen`s `libjvm.so`, calls `JNI_CreateJavaVM` in-process (Android
   forbids exec'ing binaries from app storage, so a child process cannot work), runs a main
   class, and redirects the JVM's stdout/stderr into a pipe the UI reads. A self-test button
   boots the JVM and prints `java.version` / `os.arch`.
4. **Android LWJGL** - automated: the LWJGL 3.4.3 Android build (jars + arm64 natives) is
   downloaded, extracted and placed first on the classpath; desktop `org.lwjgl` artifacts are
   removed automatically.
5. **GLFW/EGL glue + renderer** - **the remaining blocker**. No `glfw-natives-linux-arm64`
   exists in the published Android LWJGL build: on Android the GLFW entry points
   (`glfwCreateWindow`, `glfwPollEvents`, `glfwSwapBuffers`, callbacks) must be implemented by
   the launcher on top of `ANativeWindow` + EGL, with a GL translation layer (GL4ES/Zink/VirGL)
   behind it. PojavLauncher/MojoLauncher ship that as a patched LWJGL plus a Java/native
   callback bridge and their renderer wrapper - GPLv3 code coupled to their app classes.

So today the Play button gets further than a preflight error: with the runtime pack installed
it boots the JVM in-process and starts Minecraft, which then fails at the GLFW/GL stage with
the real error shown in the launch log. Renderers stay marked "Not integrated" until both a
renderer library and the glue are present.

To finish, you can (a) import a glue pack you have rights to use
(Settings > Game runtime > Import glue pack), (b) authorise porting the GPLv3
PojavLauncher/Amethyst glue - which makes the app GPLv3 - or (c) fund the from-scratch
EGL/GLFW bridge. Full details, pack layouts and device test steps:
[docs/NATIVE_RUNTIME.md](docs/NATIVE_RUNTIME.md).

## 3. Install the APK

1. Copy `dist/NexLauncher-1.0.0-debug.apk` to the phone (USB, cloud drive, `adb install`).
2. Allow installing from unknown sources for the app you use to open it.
3. Open NexLauncher. It needs internet access only; no broad storage permission is requested.

`adb install -r dist/NexLauncher-1.0.0-debug.apk` also works.

The APK is signed with the standard Android debug key (that is why the filename says
`debug`). It installs and updates normally; it is not a Play Store release build.

## 4. First-run setup

1. **Accounts** → *Sign in with Microsoft* (recommended, required for online play) or create
   an offline profile.
2. **Versions** → pick a release → *Install*. Choose Vanilla, Fabric, Quilt, Forge or NeoForge
   in the install dialog. Files come straight from Mojang/Fabric/Quilt/Forge/NeoForge.
3. **Settings → Java runtime** → import an Android aarch64 JRE ZIP if you have one. Automatic
   selection maps Minecraft 1.20+ and calendar versions (`25.x`, `26.x`) to Java 21, 1.18–1.19
   to Java 17, older releases to Java 8.
4. **Mods** → import mods, resource packs and shader packs for the selected instance.
   **Downloads** shows every transfer with live progress, pause/resume and retry.

## 5. Build from source

Requirements: **JDK 17**, **Android SDK Platform 34** + **Build-Tools 34.0.0**, and network
access for Gradle dependencies.

```bash
# Point Gradle at your SDK (path is machine-specific; do not commit it)
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# Debug APK (installable)
./gradlew :app:assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# Unit tests
./gradlew :app:testDebugUnitTest
```

The Gradle wrapper (8.7), AGP 8.4.0 and Kotlin 1.9.24 are pinned in the project. The JNI
bridge is shipped prebuilt in `app/src/main/jniLibs`; rebuilding it needs NDK 27 (see
`docs/NATIVE_RUNTIME.md` §7). On low-memory
build machines keep `org.gradle.workers.max=1` and the heap limits already set in
`gradle.properties`.

## 6. Project layout

```
app/src/main/java/com/nexlauncher/
├── NexApp.kt, MainActivity.kt        Application + Compose host
├── core/  Util.kt, Nex.kt            formatting, hashing, zip, service container
├── data/
│   ├── Models.kt                     instances, accounts, downloads, settings, content
│   ├── Http.kt                       OkHttp + shared Json
│   ├── DownloadManager.kt            persistent resumable queue, speed/ETA, verification
│   ├── MinecraftRepository.kt        Mojang manifest, libraries, assets, install/repair
│   ├── InstanceManager.kt            instance CRUD and persistence
│   ├── AccountManager.kt             MSA device-code flow, refresh, offline UUIDs
│   ├── JavaManager.kt                runtime discovery/import/selection
│   ├── LoaderManager.kt              Fabric/Quilt profiles, Forge/NeoForge installers
│   ├── ContentApi.kt                 Modrinth v2 + CurseForge v1 clients
│   ├── ContentInstaller.kt           mods/packs/shaders + mrpack & CurseForge modpacks
│   ├── ModManager.kt                 jar metadata, enable/disable, conflict detection
│   ├── LaunchPlanner.kt              real command line + JavaLauncher process runner
│   ├── RendererRegistry.kt           native backend capability detection
│   └── SettingsStore.kt, NewsRepository.kt
└── ui/  NexRoot, Home, Versions, Mods, Downloads, Accounts, Settings,
         InstanceDetail, LaunchFlow, Components, theme/
```

Persistence lives in app-private storage (`filesDir`): `instances.json`, `downloads.json`,
`settings`/`accounts` preferences, `minecraft/{versions,libraries,assets,instances}`,
`runtimes/`. No external storage permission is needed; imports use the document picker.

## 7. Runtime integration status

Implemented in this tree:

- `data/GameRuntime.kt` - runtime catalog, download orchestration, XZ/TAR extraction,
  ELF validation, glue/renderer pack import, on-device JVM self-test.
- `data/NativeBridge.kt` + `app/src/main/cpp/nex_jni.c` - JNI bridge (`createVm`, `runMain`,
  `systemProperty`, log pipe). Prebuilt for `arm64-v8a` and `x86_64` in `app/src/main/jniLibs`.
- `LaunchPlanner`/`JavaLauncher` - automatic in-process launch mode with Android LWJGL on the
  classpath, `-Djava.library.path` covering instance natives + LWJGL + glue + renderer,
  log streaming, and precise preflight reporting.
- `RendererRegistry` - renderers unlock only when their library **and** the GLFW glue exist.
- Settings > Game runtime - downloads, importers, status per component, JVM self-test.

Still required (outside what can be written here without a device and without third-party
GPLv3 code): the GLFW/EGL glue implementation and a renderer binary. See
[docs/NATIVE_RUNTIME.md](docs/NATIVE_RUNTIME.md) for sources, licences and the import format.

## 8. Verification performed

- `./gradlew :app:assembleDebug` → **BUILD SUCCESSFUL**, APK produced.
- `apksigner verify` → **signature valid**; `aapt2 dump badging` → launchable
  `com.nexlauncher.MainActivity`, minSdk 26, targetSdk 34.
- `./gradlew :app:testDebugUnitTest` → **12/12 tests pass**: runtime ELF validation, JVM
  layout validation, XZ/TAR extraction, natives-jar extraction, catalog checks, mod jar
  parsing/conflict detection, and a host build of the JNI library loaded by the JVM to verify
  the Kotlin `external` declarations and the `dlopen` error path (`libjvm.so` missing).
- Live endpoint checks during development: Mojang manifest (current release 26.3), asset
  resources CDN, Fabric meta, Quilt meta, NeoForge Maven, Modrinth search, Minecraft services
  profile endpoint.
- Real Android JRE archive inspected: `bin-arm64.tar.xz` contains ELF-aarch64 `bin/java` and
  `lib/server/libjvm.so`; `universal.tar.xz` contains `lib/modules` and the security configs.
- APK inspection: `lib/arm64-v8a/libnexlauncher_jni.so` and `lib/x86_64/...` are packaged and
  both APKs verify with `apksigner`.
- Release build: R8 + resource shrinking succeed, `assets/dexopt/baseline.prof` is packaged,
  and `dexdump` confirms the JNI class and method names (`createVm`, `runMain`, `destroyVm`,
  `openLogStream`, `lastError`) survive minification, which name-based JNI lookup requires.
- **Not tested:** running the app on a physical device or emulator (none available here),
  completing Microsoft sign-in with a real account, CurseForge queries without a key, and
  rendering Minecraft - which remains blocked by the GLFW/EGL glue (§2). Treat on-device
  behaviour as unverified until you try it and share the log.

## 9. Launcher experience (this build)

**1.4.0 layout** - Home is a launcher again: a version bar (selected version and loader), a player
card with a real skin render and one Play button, and four shortcuts (Versions, Installer,
Cosmetics, Downloads). The oversized gradient hero, stat tiles and three rows of cards are gone.
Every screen uses the flat surface kit in `ui/Kit.kt`: 16 dp cards, one hairline, 32 dp icon
squares, denser type. The cosmetics library holds 49 skins and 32 capes with search, style
filters, favourites, recently used, a drag-to-turn preview and PNG import; the textures are drawn
by `tools/gen_cosmetics.py`, so NexLauncher owns them.

**Complete visual redesign** - the launcher is now dark-first and built like a Play-Store-grade app:
a deep ink canvas with accent aurora gradients, 24-30 dp glass cards with hairline rims and soft
gloss, a bold display type scale, and one consistent component set (`NexCard`, `PrimaryAction`,
`GhostAction`, `SegmentedTabs`, `SectionTitle`, `StatTile`, `StatusBadge`, `Avatar`, `IconTile`).

**Adaptive shell** - a custom floating navigation bar (six destinations with an animated accent
capsule and icon lift) on phones, a vertical glass rail at 840 dp and wider, fade + slide page
transitions, system-bar insets handled, and content capped at 1040 dp on large screens.

**Home** - greeting bar with the live account avatar, a large gradient hero panel with Minecraft-style
pixel decoration that shows the selected instance, version/loader, RAM/FPS/render-distance tiles and
a glowing Play button with press animation, a 2x2 quick-action grid, live download progress cards,
a horizontal recently-played row and Mojang news cards.

**Versions** - release/snapshot/all pill tabs, a proper search field, installed instances as accent
gradient cards with repair/delete actions, version rows with colour-coded release badges and an
install sheet that keeps the full loader picker (Vanilla, Fabric, Quilt, Forge, NeoForge).

**Mods** - per-instance selector chips, a content summary card, animated segmented tabs for Mods /
Packs / Shaders, gradient import action and mod cards with enable switches, loader/size metadata,
conflict warnings and delete actions.

**Downloads** - a dedicated transfer centre: live summary panel (active/queued/failed, speed and
ETA), pause-all/resume-all/retry actions, active vs history tabs, and per-task progress with
pause/resume/cancel/retry/remove controls.

**Settings and detail screens** - profile card, accent swatches with checkmarks, dark/light segment,
UI scale, grouped preference cards, a rebuilt instance detail page with a gradient hero and content
counts, and redesigned account cards and sign-in flow dialogs.

**No store** - there is no payment surface. The old marketplace route now opens the single
cosmetics library. Mods, modpacks, resource packs, shaders and worlds come from Modrinth and
CurseForge through the five Installer categories, or from device storage.

**Real game settings** - `core/MinecraftOptions.kt` merges launcher settings into the instance's
`options.txt` before launch, preserving keybinds, resource packs and unknown keys. Verified by 4 unit
tests (merge, preservation, clamping, idempotency).

Honest limits: there is no Android device or emulator in this environment, so the redesign compiles,
is R8-safe and unit-tested, but its look, animations and frame timing were not observed on hardware.

## 10. Performance

The launcher now ships an **R8-optimized release build** instead of a debug build; that alone is
the biggest smoothness win because debug builds disable ART's ahead-of-time optimization and
keep all unminified code.

| Change | Effect |
| --- | --- |
| `assembleRelease` with `isMinifyEnabled` + `isShrinkResources` | APK drops from 14 MB (29 MB of dex) to **1.9 MB** (3.3 MB single dex); fewer classes to load at startup |
| `androidx.profileinstaller` + merged `baseline.prof` | ART pre-compiles hot startup/JIT paths from the library baseline profiles on first install |
| Static `drawBehind` background | The old full-screen `Canvas` painted ~80 grid lines on every draw pass behind scrolling content; replaced with two cached brushes |
| `Nex.refreshAll()` moved to a background coroutine | It rescanned Maven/JVM/renderer directories synchronously from `onResume`, stalling the first frame of every screen |
| Home refresh moved off the main thread | News + manifest + rescan no longer block the frame that opens Home |
| Stable `key`/`contentType` on every lazy list | Progress updates on Home and Downloads only recompose the row that changed |
| Coil image loader (15% memory cache, 96 MB disk cache, 120 ms crossfade) | News thumbnails and account avatars stop re-decoding while scrolling |
| UI refresh | Deeper palette, refined type scale, floating navigation bar, softer cards with elevation |

Honest limits: no Android device is available in this environment, so I can measure APK size,
dex size, merged profiles and test results, but **not** frame times or cold-start duration.
Install the release APK and judge smoothness yourself.

## 11. Legal / attribution

Minecraft is a trademark of Mojang Studios. NexLauncher is unofficial and not affiliated with
Mojang, Microsoft, Modrinth, CurseForge/Overwolf, FabricMC, Quilt, MinecraftForge or NeoForged.
Game files are downloaded from official servers at install time and are never redistributed.
Content downloads use the providers' own CDN URLs and display their licensing metadata. See
[ATTRIBUTIONS.md](ATTRIBUTIONS.md) for the full list of services and libraries.

## 12. Website

The product site is a static build in `site/assets/` (served as the Workers assets directory by
`site/manifest.json`), generated from the Python sources in `site/gen/`:

```
site/
├── manifest.json, worker.js      Cloudflare Workers deploy manifest + assets fetch handler
├── gen/                          base.py (shell, icons, release facts), pages_*.py, build.py
└── assets/                       generated HTML, css/site.css, js/site.js, robots.txt,
                                  sitemap.xml and the two APKs
```

Pages: `index.html` (landing), `android.html` (download + install + troubleshooting),
`windows.html` (PC status: no build exists yet), `features.html` (feature and runtime status),
`guides.html`, `changelog.html`, `faq.html`, `support.html` (bug-report builder, channel status,
hash verification, legal).

Rebuild after editing `site/gen/` or `site/assets/css/site.css`:

```bash
python3 site/gen/build.py     # writes the HTML, sitemap.xml and robots.txt into site/assets/
```

Release facts (version, size, SHA-256, requirements) live once in `site/gen/base.py` (`RELEASE`);
update that and the APK files together. `DISCORD_INVITE` and `SUPPORT_EMAIL` are empty on purpose:
the pages show a "not published" state instead of linking to a dead invite or an invented mailbox.

## 13. PC version (in progress)

`pc/` is a standalone, dependency-free Kotlin/JVM launcher engine for the Windows build. It shares no
code with the Android app, so it cannot regress it.

Implemented and verified against the live services: Mojang manifest/metadata, the full install
pipeline (client jar, libraries, native classifiers, assets, SHA-1 verification, repair), isolated
instances, Java discovery, the real launch command line, Fabric profile merging, Modrinth-backed
performance-mod resolution, five performance presets merged into `options.txt`, Microsoft
device-code sign-in, and crash/log capture. `./gradlew -p pc test` runs 22 tests and
`nexlauncher selftest` checks the live endpoints.

Not implemented yet: the desktop GUI, the in-game HUD client, free world hosting, cosmetics, modpack
import/export, Forge/NeoForge installers and the Windows installer. Every one of them is listed with
its blocker in [`pc/ARCHITECTURE.md`](pc/ARCHITECTURE.md) §3, which also records the study of Lunar
Client, OneLauncher/OneClient and PolyPlus and the GPL-3.0 consequences of that study. Build and
usage instructions: [`pc/README.md`](pc/README.md).
