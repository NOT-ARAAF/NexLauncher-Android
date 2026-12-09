<div align="center">

<img src="branding/nexlauncher-logo.png" width="120" alt="NexLauncher logo">

# NexLauncher for Android

**A Minecraft: Java Edition launcher for Android — real installs, real accounts, real files.**

[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7f52ff?logo=kotlin&logoColor=white)](#requirements)
[![Version](https://img.shields.io/badge/version-1.3.0-5bea9b)](CHANGELOG.md)

[Download](#download) · [Features](#features) · [Install](docs/INSTALL.md) · [Build](docs/BUILD.md) · [Known issues](docs/KNOWN_ISSUES.md) · [Roadmap](docs/ROADMAP.md)

</div>

---

## What this is

NexLauncher is an **unofficial Minecraft: Java Edition launcher for Android**, written in Kotlin
and Jetpack Compose. It does not ship Minecraft. It downloads the game files from Mojang's own
servers, keeps the Java runtime and LWJGL for you, signs you in to a Microsoft account, and starts
the game in an in-process JVM.

It is not a store, not a mod marketplace front end, and not an account generator. Online play needs
a Microsoft account that owns Minecraft: Java Edition.

**Honest status:** every file, account and download path is real and tested against the live
services. One layer is missing: the GLFW/EGL bridge that Minecraft needs to draw on Android.
Without it the game boots and then stops at the graphics stage. Read
[§ Status](#status) before you install.

## Download

The newest APK is on the [Releases](../../releases) page.

| | |
| --- | --- |
| Version | 1.3.0 (versionCode 4) |
| Size | 2,019,912 bytes (2.0 MB) |
| Android | 8.0 (API 26) and newer |
| ABI | ARM64 focus; `libnexlauncher_jni.so` ships for `arm64-v8a` and `x86_64` |
| SHA-256 | `41325d9e0e6ec061013d5bea05fe13e7df31e271b66a9c67033ce3c855e704dd` |

The release APK is signed with the Android debug key. It installs and updates normally, but it is
not a Play Store build. Steps: [docs/INSTALL.md](docs/INSTALL.md).

## Features

All items below are implemented in this source tree. "Tested" means unit tests or a verified build;
no physical Android device was available to the author, so on-device behaviour is unverified unless
you test it.

| Area | State | Notes |
| --- | --- | --- |
| Mojang version manifest | Working | Live `version_manifest_v2.json`, cached for offline use |
| Game install | Working | Client jar, libraries (with `natives-linux` classifiers), asset index, every asset object; SHA-1 verified |
| Resume and repair | Working | HTTP Range resume, persistent queue, re-hash and re-download of bad files, shared library and asset store |
| Multiple instances | Working | Separate `mods`, `resourcepacks`, `shaderpacks`, `saves`, `logs`, `natives` per instance |
| Microsoft sign-in | Working | Official OAuth device-code flow → Xbox Live → XSTS → Minecraft services; tokens refreshed automatically |
| Offline profiles | Working | Deterministic offline UUID, single-player and LAN only |
| Automatic setup | Working | Setup screen: account, Java runtime, LWJGL, Minecraft files, with progress and per-step retry |
| Java runtimes | Working | Downloads Android OpenJDK packs (8, 17, 21, 25), extracts XZ + TAR, validates `bin/java`, `lib/modules` and an ELF-aarch64 `libjvm.so` |
| In-process JVM | Working | `libnexlauncher_jni.so` calls `JNI_CreateJavaVM`, runs a main class, streams JVM logs to the UI |
| Android LWJGL | Working | LWJGL 3.4.3 Android jars and arm64 natives, placed first on the classpath |
| Fabric / Quilt | Working | Loader list from the official meta APIs, profile merged per instance, libraries verified |
| Forge / NeoForge | Partial | Installer is downloaded and run with an imported Java 17+ runtime; its own output is reported |
| Mod manager | Working | Reads `fabric.mod.json`, `quilt.mod.json`, `mods.toml`, `neoforge.mods.toml`, `mcmod.info`; enable/disable, duplicate and version checks |
| Resource packs and shaders | Working | List, enable, delete, import from device storage |
| Installer (Modrinth) | Working | Five categories: mods, modpacks, resource packs, shaders, worlds; dependencies, update and uninstall |
| Downloads | Working | Pause, resume, retry, speed and ETA, history |
| Storage panel | Working | Real sizes for versions, libraries, assets, instances, runtime and cache; safe cache clean |
| News | Working | Mojang launcher content, cached |
| Rendering the game | **Blocked** | Needs a GLFW/EGL glue pack and a renderer; see below |

Details and screenshots: [docs/FEATURES.md](docs/FEATURES.md).

## Status

Minecraft on Android needs five layers. Four are in place:

1. **Game files** — downloaded from Mojang, SHA-1 verified.
2. **Android JVM** — downloaded and validated automatically.
3. **JNI bridge** — original C code in `app/src/main/cpp/nex_jni.c`, prebuilt for arm64 and x86_64.
4. **Android LWJGL** — downloaded, de-duplicated against desktop `org.lwjgl` artifacts.
5. **GLFW/EGL glue + renderer** — **not included**. Android has no `glfw-natives-linux-arm64`;
   the window, event loop and buffer swap must be written on top of `ANativeWindow` + EGL, with a
   GL translation layer (GL4ES, Zink or VirGL) behind it.

So the Play button boots the JVM and starts Minecraft, and the game stops at the graphics stage with
the real error in the launch log. Renderers are shown as "Not integrated" instead of being
advertised. You can import a glue pack you have the rights to use, or authorise porting GPLv3 glue
code (which makes the app GPLv3). Full pack layout and device test steps:
[docs/NATIVE_RUNTIME.md](docs/NATIVE_RUNTIME.md).

Nothing in this repository redistributes Minecraft files or third-party launcher code.

## Screenshots

The images below are **previews of the NexLauncher website**, not captures of the running app. There
is no Android device or emulator in the author's build environment, so no honest in-app screenshot
exists yet. They show the product design and can be replaced by real captures later.

<p align="center">
  <img src="docs/screenshots/website-home-mobile.png" width="240" alt="Website home page on a phone">
  <img src="docs/screenshots/website-home-desktop.png" width="420" alt="Website home page on a desktop">
</p>

## Requirements

- Android 8.0 (API 26) or newer, arm64 device recommended.
- About 700 MB of free space for a modern Minecraft install, plus 40 MB for the Java runtime.
- Internet access for the first install and for sign-in.
- For building: JDK 17, Android SDK Platform 34, Build-Tools 34.0.0. See [docs/BUILD.md](docs/BUILD.md).

## Build from source

```bash
./gradlew :app:testDebugUnitTest     # 27 unit tests
./gradlew :app:assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease       # R8 + resource shrinking
```

`local.properties` needs `sdk.dir`. Nothing else is required. The Gradle wrapper is pinned (8.7), and
AGP 8.4.0 with Kotlin 1.9.24.

Automatic builds: [`.github/workflows/android.yml`](.github/workflows/android.yml).

## Links

- Website: <https://nexlauncher-apk-download-4pznb2-preview.freebuff.site>
- Changelog: [CHANGELOG.md](CHANGELOG.md)
- Issues: [open an issue](../../issues/new/choose)
- Contribution guide: [CONTRIBUTING.md](CONTRIBUTING.md)
- Third-party services and licences: [ATTRIBUTIONS.md](ATTRIBUTIONS.md)

## Legal

Minecraft is a trademark of Mojang Studios. NexLauncher is unofficial and is not affiliated with
Mojang, Microsoft, Modrinth, CurseForge/Overwolf, FabricMC, Quilt, MinecraftForge or NeoForged. Game
files are downloaded from official servers at install time and are never redistributed.

**License: none granted yet.** This source is published for review and contribution, but no
open-source licence has been chosen, so all rights are reserved. Ask the maintainer before you
reuse it.
