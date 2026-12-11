# Changelog

Version numbers follow the APK `versionName`. Dates are release dates.

## 1.6.0 — 11 December 2026

**Poster art, colour and a background picker.**

- Seven poster artworks ship in `assets/art` (about 760 KB): the Home hero, a new Featured row
  and every instance card use them, so the launcher shows art with no network request.
- New Background setting in Appearance: **Poster** (with a thumbnail picker), **Aurora** or
  **Plain**. The whole app background follows it, with diagonal streaks and a vignette.
- The Play button is now a bright green gradient with a gloss line and a coloured glow.
  Shortcut and content tiles use violet, cyan, pink, green and amber.
- Ten accent colours (violet, blue, cyan, teal, green, lime, amber, orange, pink) replace seven.
- Cards carry a faint accent wash and every section title has a colour bar, so the new palette
  reaches every screen, not only Home.
- Java 17, Java 21 and the Nex HUD are still inside the APK.
- APK: 89,111,925 bytes (85.0 MB), SHA-256
  `60077964b77e3929198713cac9d2306d9bb5a1c2a779092bef23535675049a89`.
- Builds with `./gradlew assembleRelease`; unit tests pass. The new UI was not viewed on a
  device or emulator: none was available in this build environment.

## 1.5.0 — 11 December 2026

**Lunar-style home and a runtime inside the APK.**

- New home screen: a wide hero panel with the selected version, a turning skin render, a glow
  behind the character and a large Play button. Instance cards and a content grid sit below it.
- New violet palette, larger 20 dp cards, a floating bottom dock with an animated active pill,
  and slide/fade transitions on every route.
- Java 17 and Java 21 runtimes now ship in `assets/runtime`. The first launch copies and unpacks
  the bundled archive, so no runtime download is needed. Missing versions still download.
- The Nex HUD mod jar (`nexlauncher-hud-1.2.0.jar`) ships in `assets/hud`. An instance page can
  install or remove it for Fabric 1.20.x.
- APK: 88,325,972 bytes (84.2 MB), SHA-256
  `f54e0ba6254359a2271e12a28206ea71e6055cd3859062c23396a1801a78966e`.
- Unit tests pass. The game launch path was not run here: no Android device or emulator was
  available in this build environment.

## 1.3.0 — 9 December 2026

**Setup does the work.**

- New **Setup** screen with four steps: account, Java runtime, LWJGL, Minecraft files. Each step
  shows its real state and can be run alone; *Run automatic setup* does all of them in order.
- The **Play** button now downloads a missing Java runtime and LWJGL before it builds the launch
  plan, so a fresh install no longer stops with "no Java runtime".
- Runtime packs are unpacked and validated (`bin/java`, `lib/modules`, ELF-aarch64 `libjvm.so`)
  before they are marked ready.
- New **Storage** section in Settings: sizes for versions, libraries, assets, instances, runtime and
  cache, plus a safe cache clean.
- World lists are read once per change instead of on every redraw.
- Home shows a *Finish setup* card until setup is complete.
- APK: 2,019,912 bytes, SHA-256 `41325d9e0e6ec061013d5bea05fe13e7df31e271b66a9c67033ce3c855e704dd`.

## 1.2.0 — 9 December 2026

**One Installer for content.**

- New **Installer** page replaces the separate Mods navigation entry: mods, modpacks, resource
  packs, shaders and worlds.
- Modrinth search with categories, loaders and Minecraft-version filters; required dependencies are
  installed automatically.
- Install, update and uninstall per project; installed state comes from the instance's own files.
- World manager: import, export, rename and delete world zips.
- The old mod list stays available at its own route.

## 1.1.0

**Comfort release.**

- Redesigned dark-first interface, adaptive navigation (bar on phones, rail on wide screens), page
  transitions and consistent cards.
- Download centre with pause-all, resume-all, retry and history.
- Instance detail page with content counts, repair and delete.
- Launcher settings merged into each instance's `options.txt` without losing keybinds or resource
  packs.
- Store and purchase surfaces removed; content is imported from device storage.

## 1.0.0

**First installable build.**

- Mojang install pipeline with SHA-1 verification, repair and shared library/asset store.
- Microsoft device-code sign-in, offline profiles, token refresh.
- Java runtime import and automatic download of Android OpenJDK packs.
- Fabric and Quilt profiles; Forge and NeoForge installers.
- Mod, resource pack and shader management with loader and dependency checks.
- In-app JVM bridge (JNI) with on-device self-test.

## Known limits (all versions)

- Rendering Minecraft needs a GLFW/EGL glue pack that this project does not redistribute. See
  [docs/NATIVE_RUNTIME.md](docs/NATIVE_RUNTIME.md).
- No physical device test has been done by the maintainers, so on-device behaviour is unverified.
- The release APK is signed with the Android debug key.
