# Running Minecraft on Android ARM64: what is needed, what NexLauncher does now

This document is the engineering answer to "why can't the Play button render the game yet,
and what exactly is missing?" It also documents everything NexLauncher now automates.

## 1. The five layers a Java launcher needs on Android

| Layer | What it is | Status in NexLauncher |
| --- | --- | --- |
| 1. Game files | Minecraft jar, libraries, assets, version JSON | **Automated** (Mojang, SHA-1 verified) |
| 2. Android JVM | OpenJDK built for Android arm64 (`libjvm.so`, `libjava.so`, `lib/modules`, `bin/java`) | **Automated**: download, XZ/TAR extraction, ELF validation, in-process boot |
| 3. JNI bridge | Native code that calls `JNI_CreateJavaVM` inside the app process | **Implemented and compiled** (`app/src/main/cpp/nex_jni.c`, `libnexlauncher_jni.so`, arm64 + x86_64) |
| 4. Android LWJGL + GLFW/EGL glue | LWJGL 3.4.3 Android build, plus a native/host bridge that maps GLFW window creation, input and swap-buffer calls onto `ANativeWindow` + EGL | **LWJGL automated**; **GLFW/EGL glue is the remaining blocker** |
| 5. GL translation | GL4ES (GL 1.x/2.x → GLES), Zink (GL → Vulkan), VirGL | Libraries are detected/importable, not bundled (see §4) |

Android forbids `exec()` of files in app-writable storage (API 29+), so layer 3 must be
in-process JNI. That is why the bridge exists — a `ProcessBuilder` `java` launch cannot work
on a modern phone.

## 2. What NexLauncher now does automatically

**Setup screen** (first run) and the **Play** button: both call `GameRuntimeManager.prepareForLaunch(javaMajor)`, which downloads the right Java pack and LWJGL when they are missing, waits for them, unpacks them and validates the result before Minecraft starts. No manual step is needed; a machine that already has them returns at once.

Settings → **Game runtime**:

1. **Java runtime** — downloads a real Android OpenJDK pack
   (`jre8/jre17/jre21/jre25-pojav.zip`, 28–43 MB each). Each zip contains
   `universal.tar.xz` + `bin-arm64.tar.xz`; both are extracted, then the app verifies
   `bin/java`, `lib/server/libjvm.so` and `lib/modules` exist and that `libjvm.so` is a valid
   **ELF aarch64** shared object before marking the runtime healthy. Everything is downloaded
   through the normal download manager (progress, resume, retry, history).
2. **LWJGL for Android** — downloads the `unilwjgl3` 3.4.3 module jars (`lwjgl`,
   `lwjgl-glfw`, `lwjgl-opengl`, `lwjgl-stb`, `lwjgl-tinyfd`) and the
   `*-natives-linux-arm64` jars, extracting their `.so` files.
3. **In-process JVM self-test** — boots `libjvm.so` through the bridge and reports
   `java.version`, `java.vm.name` and `os.arch`. This is the on-device proof of layer 2+3.
4. **Pack import** — two document-picker buttons accept a ZIP of jars/`.so` files and install
   them as either the **GLFW/EGL glue pack** or a **renderer pack**.
5. **Preflight** — the Play button now reports missing runtime layers by name instead of a
   generic "no Java runtime" error.

Launch planning switches automatically to in-process mode when a validated JVM pack and the
bridge are present: the Android LWJGL jars go first on the classpath, desktop `org.lwjgl`
artifacts are dropped, `-Djava.library.path`/`-Dorg.lwjgl.librarypath` point at the extracted
natives, and the JVM's stdout/stderr are piped into the launch log dialog.

## 3. Artifact sources (verified reachable)

| Component | Source | Approx. size | License |
| --- | --- | --- | --- |
| Android JVM packs | `github.com/MojoLauncher/android-openjdk-build-multiarch` releases (`rolling`, tags `jre8/17/21/25-pojav.zip`) | 28–43 MB | OpenJDK: GPLv2 + Classpath Exception |
| LWJGL 3.4.3 Android | `github.com/MojoLauncher/unilwjgl3-builder` release `v3.4.3-r6` (jars + `natives-linux-arm64`) | ~3 MB total for the modules used | LWJGL: BSD-3-Clause; Android patches: see repo |
| Renderer plugins (optional) | `MojoLauncher/ZinkPlugin` (`MJZinkPlugin-debug.apk`), Mesa/Zink builds, GL4ES sources | 1–20 MB | MIT (GL4ES), Mesa licenses (Zink) |

Verified by inspection: `bin-arm64.tar.xz` → 43 entries including
`./bin/java` and `./lib/server/libjvm.so`, both ELF aarch64; `universal.tar.xz` → 264 entries
including `lib/modules` and `conf/security/java.security`.

## 4. The remaining blocker: GLFW/EGL glue

Minecraft's window layer is GLFW. Desktop LWJGL ships `libglfw.so` (Linux x86_64) — useless
on Android. The Android LWJGL build used here publishes **no** `glfw-natives-linux-arm64`,
because on Android the GLFW entry points must be implemented by the launcher: create an
`ANativeWindow`/`Surface`, set up EGL, forward input events, and implement
`glfwCreateWindow`, `glfwPollEvents`, `glfwSwapBuffers`, `glfwGetFramebufferSize`,
`glfwSet*Callback`, and monitor/video-mode queries. PojavLauncher/MojoLauncher do this with a
patched LWJGL plus Java/native callback bridges (their GLFW stub) and their renderer wrapper
(LTW) — code that is GPLv3 and tied to their app-side Java classes.

Consequences, stated plainly:

- With layers 1–3 complete, **the JVM starts and Java code runs on-device**. Minecraft gets
  as far as initialising LWJGL and then fails, correctly reported, at the window/GL stage.
- Rendering cannot work until a GLFW/EGL glue implementation exists for this app.
- NexLauncher therefore refuses to advertise renderers as available until both a renderer
  library **and** glue are installed.

### Options to finish it

1. **Supply a glue pack** (fastest): a ZIP containing the GLFW/EGL implementation jars and
   `libglfw.so` (arm64) that you have the right to use. Import it in
   Settings → Game runtime → *Import glue pack*; the launcher places the jars on the
   classpath and adds the libraries to `java.library.path`, and the renderer selector unlocks
   automatically.
2. **Authorise porting the GPLv3 glue**: I can integrate PojavLauncher/Amethyst-Android's
   GLFW bridge and renderer wrapper. That makes NexLauncher a derivative work of GPLv3 code,
   so the whole app must then be distributed under GPLv3 with source — a licensing decision
   only you can make.
3. **Build the glue from scratch** (cleanest licensing, largest effort): implement the GLFW C
   ABI against Android EGL/ANativeWindow plus an input bridge, then wire it through the
   existing JNI library. This is roughly a week of native work and requires a physical arm64
   device to test.

## 5. Expected glue pack layout

```
glue-pack.zip
├── glfw-android.jar              # Java-side GLFW implementation / callbacks
├── lwjgl-glfw-patch.jar          # optional patched LWJGL classes
└── lib/arm64-v8a/
    ├── libglfw.so                # GLFW ABI implemented over EGL/ANativeWindow
    └── libglbridge.so            # optional EGL/surface helper
```

Renderer pack layout (`Import renderer`):

```
renderer-pack.zip
├── libgl4es_114.so               # GL4ES (GL 1.x/2.x on GLES)
├── libOSMesa_8.so                # Zink/Mesa path (optional)
├── libvulkan.so                  # only if the device lacks a Vulkan loader
└── libvirglrenderer.so           # VirGL (optional)
```

The importer accepts flat archives or nested folders, validates only the file extensions, and
places libraries under app-private storage where `dlopen` is permitted.

## 6. How to verify on a device

1. Install the APK and open **Setup** (the Home screen shows a *Finish setup* card until it is
done). Press **Run automatic setup**: it downloads Java, LWJGL and the newest Minecraft release.
2. To pick another version or repeat one step, use the four cards on that screen, or
   **Settings → Game runtime**. Downloads show progress and resume after an interruption.
3. Tap **Test in-process JVM**. Expected output:
   `JVM booted in-process: Java 21.x, OpenJDK 64-Bit Server VM, os.arch=aarch64`.
   If this fails, the message contains the exact `dlopen`/`JNI_CreateJavaVM` error.
4. Import a glue pack and a renderer, then press Play. The preflight dialog lists anything
   still missing; the launch dialog streams the real JVM/Minecraft output and writes
   `logs/nexlauncher-*.log` in the instance folder.
5. Send me that log and the self-test output — the next step (GLFW ABI details, input
   mapping, surface lifecycle) depends on the exact failure line.

## 7. Rebuilding the JNI bridge

```bash
export NDK=$ANDROID_HOME/ndk/27.0.12077973
export JAVA_HOME=/path/to/jdk17
$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang \
  -shared -fPIC -O2 -o app/src/main/jniLibs/arm64-v8a/libnexlauncher_jni.so \
  app/src/main/cpp/nex_jni.c -I$JAVA_HOME/include -I$JAVA_HOME/include/linux -ldl
```

The x86_64 variant uses `x86_64-linux-android26-clang` (useful for emulators). A host build
with `gcc` is used by `NativeBridgeTest` to verify the JNI signatures without a device.

## 8. Why the app still does not ship the JVM itself

Shipping 3 × ~40 MB JRE packs inside the APK is unnecessary: they are downloaded on demand,
verified, and stored in app-private storage. That also keeps the APK at ~14 MB and lets the
user pick Java 8/17/21/25 per Minecraft version.
