# Changelog

Version numbers follow the APK `versionName`. Dates are release dates.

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
