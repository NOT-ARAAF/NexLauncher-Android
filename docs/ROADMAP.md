# Roadmap

Ordered by what unlocks the most value. Dates are not promised.

## Next

1. **GLFW/EGL glue and one renderer.** This is the only thing between the current build and a
   playable game. Options: import a pack with clear rights, port a GPLv3 glue (makes the app GPLv3,
   needs the maintainer's decision and your approval), or write the EGL window and event loop from
   scratch against `ANativeWindow`.
2. **Device test pass.** Install on arm64 hardware, capture real screenshots, record cold start,
   FPS and memory, and fix what the test finds.
3. **Private signing key** for release builds, and a documented rotation plan.

## Then

4. Minecraft version picker inside Setup, with an "already installed" shortcut.
5. Import and export of instances, so a setup can move between devices.
6. Background downloads with a foreground notification and a resume after process death.
7. Log viewer with copy and share, so a bug report needs no file manager.
8. World backup before an update, with one-tap restore.

## Later

9. Shader and resource-pack compatibility hints before install.
10. Optional keyboard and mouse mapping presets for touch devices.
11. Accessibility pass: larger touch targets, screen-reader labels, reduced motion.
12. Localisation.

## Not planned

- Bundling Minecraft files, Java runtimes or third-party launcher code in the APK.
- Account generators, offline-mode auth servers, or anything that bypasses ownership checks.
- A store with purchases.
