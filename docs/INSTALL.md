# Install on Android

## What you need

- Android 8.0 (API 26) or newer. An arm64 phone is recommended.
- About 800 MB of free space (Minecraft plus its Java runtime).
- Internet access.
- A Microsoft account that owns Minecraft: Java Edition, for online play. An offline profile is
  enough for single player.

## Install the APK

1. Open the [Releases](../../releases) page on the phone and download `NexLauncher-1.3.0.apk`.
2. If your browser warns about the file type, allow the download.
3. Open the file. Android asks you to allow installs from that app (browser or file manager). Allow
   it, then press **Install**.
4. Start **NexLauncher**. Android 13 and newer may ask for notification permission; it is used only
   for download progress.

The APK is signed with the Android debug key. It installs and updates normally, but it is not a Play
Store build. Because the key is not unique to this project, any build signed with the same standard
debug key can replace it. Install only files from this repository's Releases page.

Optional, with a computer and USB debugging:

```bash
adb install -r NexLauncher-1.3.0.apk
```

## First run

1. **Setup** opens, or use the *Finish setup* card on Home.
2. **Account** — sign in with Microsoft, or create an offline profile.
3. **Run automatic setup** — it downloads the Java runtime Minecraft needs (about 40 MB), the
   Android LWJGL build, and the newest Minecraft release. Each step shows real progress and can be
   restarted.
4. Choose a version in **Versions** if you want another one, then press **Play**.

Files are downloaded from Mojang, Fabric, Quilt and Modrinth servers. Nothing is bundled in the APK.

## Expected result today

Setup, downloads, sign-in, mods and the launch plan all work. The game then stops at the graphics
stage, because the GLFW/EGL bridge is not part of this project. The launch log shows the real error.
See [NATIVE_RUNTIME.md](NATIVE_RUNTIME.md) for the exact missing piece.

## Update

Install the newer APK over the old one. Instances, accounts and downloads stay in app-private
storage and are kept.

## Remove

Uninstall the app normally. This deletes Minecraft versions, instances and the Java runtime with it.

## Verify a download

```bash
sha256sum NexLauncher-1.3.0.apk
# 41325d9e0e6ec061013d5bea05fe13e7df31e271b66a9c67033ce3c855e704dd
```

On Windows: `certutil -hashfile NexLauncher-1.3.0.apk SHA256`.

## Troubleshooting

| Symptom | What to try |
| --- | --- |
| "App not installed" | Remove an older build signed with another key, then install again |
| Download stops at 0% | Check the connection, then press retry in Downloads; the queue resumes from the last byte |
| "No Java runtime" | Open Setup and press the Java step |
| Setup step fails | Press the step again. Runtime sources are public GitHub release files |
| Game stops at the graphics stage | Expected at this time — the GLFW/EGL glue is missing |
| Sign-in window closes | The device-code flow needs an external browser; set a default browser and retry |
