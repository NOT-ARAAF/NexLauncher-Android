# Features

Every item here is in the source tree. Nothing is a mock.

## Setup and runtime

| Feature | How it works |
| --- | --- |
| Setup screen | Four steps: account, Java runtime, LWJGL, Minecraft files. Each has its own state and can run alone; *Run automatic setup* queues all of them |
| Java runtime | Downloads an Android OpenJDK pack (8, 17, 21 or 25) from a public GitHub release, extracts `universal.tar.xz` and `bin-arm64.tar.xz`, then checks `bin/java`, `lib/modules` and an ELF-aarch64 `lib/server/libjvm.so` |
| Version choice | Minecraft 1.20 and newer, and calendar versions (`25.x`, `26.x`), get Java 21; 1.18–1.19 get 17; older releases get 8 |
| LWJGL | LWJGL 3.4.3 Android build (jars plus arm64 natives), extracted into the runtime folder and placed first on the classpath |
| Play auto-fix | The Play button calls the same provisioning path, so a missing runtime is downloaded instead of reported as an error |
| Storage panel | Sizes for versions, libraries, assets, instances, runtime and cache, with a cache clean that never touches worlds or accounts |

## Game files

- Live Mojang version manifest, cached for offline use.
- Client jar, all allowed libraries including `natives-linux` classifiers, the asset index and every
  asset object.
- SHA-1 verification for each file; a valid file is skipped, a bad one is downloaded again.
- Shared `libraries` and `assets` folders, so a second version downloads only what is missing.
- Repair re-hashes what is on disk.
- Natives are extracted per instance into its own `natives` folder.

## Accounts

- Microsoft OAuth **device-code** flow: Xbox Live → XSTS → Minecraft services → profile. No password
  is ever collected.
- Tokens are stored in app-private storage and refreshed automatically.
- Offline profiles with a deterministic UUID, for single player and LAN.

## Loaders

| Loader | State |
| --- | --- |
| Fabric | Loader list from `meta.fabricmc.net`, profile merged per instance, libraries verified |
| Quilt | Same flow through `meta.quiltmc.org` |
| Forge / NeoForge | Installer downloaded from the official Maven and run with an imported Java 17+ runtime. The vendor installer's own exit code and output are shown |

## Content

- **Installer** page with five categories: mods, modpacks, resource packs, shaders and worlds.
- Modrinth search with categories, loaders, Minecraft versions and sorting.
- Required dependencies resolved and installed first; optional dependencies listed.
- Install, update and uninstall; installed state is read from the instance folder, not from a list.
- World manager: import, export, rename and delete world ZIP files.
- **Mods** screen for the selected instance: enable/disable, delete, import from device storage,
  duplicate-id detection, loader and game-version mismatch warnings, missing-dependency warnings.

## Downloads

Persistent queue in `downloads.json`: HTTP Range resume, pause/resume/cancel/retry, speed and ETA,
duplicate suppression, history, and concurrency from 1 to 6. Minecraft installs, runtime packs and
content go through the same queue.

## Interface

- Dark-first Compose UI, adaptive shell (bottom bar on phones, rail at 840 dp and wider).
- Home hero with the selected instance, RAM/FPS/render distance, Play, quick actions and news.
- Versions, Installer, Downloads, Accounts, Settings, instance detail and Setup screens.
- Settings merge into the instance's `options.txt` and keep keybinds, resource packs and unknown
  keys.

## Translation of settings into the game

`core/MinecraftOptions.kt` merges launcher settings into `options.txt`: render distance, simulation
distance, FPS cap, VSync, fullscreen, GUI scale and resolution scale. The merge keeps everything it
does not own.

## Not implemented

- The GLFW/EGL glue and a renderer, so Minecraft cannot draw yet.
- A desktop GUI and a Windows installer (see the separate PC repository).
- Bundled Minecraft files. None, by design.
