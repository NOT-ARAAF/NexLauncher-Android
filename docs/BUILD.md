# Build the Android app

## Toolchain

| Tool | Version used for 1.3.0 |
| --- | --- |
| JDK | 17 (Temurin or any JDK 17) |
| Gradle | 8.7 (wrapper included) |
| Android Gradle Plugin | 8.4.0 |
| Kotlin | 1.9.24 |
| Android SDK Platform | 34 |
| Android Build-Tools | 34.0.0 |
| NDK | 27, only if you rebuild the JNI bridge |

The app compiles to Bytes/JVM 17 (`minSdk 26`, `targetSdk 34`).

## Steps

```bash
git clone https://github.com/NOT-ARAAF/NexLauncher-Android.git
cd NexLauncher-Android

# 1. Point Gradle at your Android SDK (this file is git-ignored)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties     # Linux
# echo "sdk.dir=C\:\\Users\\you\\AppData\\Local\\Android\\Sdk" > local.properties   # Windows

# 2. Unit tests (27 tests, no device needed)
./gradlew :app:testDebugUnitTest

# 3. Debug APK
./gradlew :app:assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# 4. Release APK (R8 + resource shrinking)
./gradlew :app:assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

If you do not have an Android SDK, install the command-line tools, then:

```bash
sdkmanager "platforms;android-34" "build-tools;34.0.0" "platform-tools"
```

`gradle.properties` sets `org.gradle.jvmargs=-Xmx1024m` and `org.gradle.workers.max=1` so the build
also works on a small machine. Raise them if you have memory to spare.

## Signing

`app/build.gradle.kts` signs the release build with the standard Android **debug** key, so a release
APK installs with no extra setup. For a real distribution key:

1. Create a keystore: `keytool -genkeypair -keystore nexlauncher.jks -alias nexlauncher -keyalg RSA -keysize 2048 -validity 10000`
2. Add `NEX_KEYSTORE`, `NEX_KEY_ALIAS`, `NEX_KEYSTORE_PASSWORD` and `NEX_KEY_PASSWORD` as GitHub
   Actions secrets, or pass them as Gradle properties.
3. Replace the `signingConfig = signingConfigs.getByName("debug")` line with your own config.

Never commit a keystore or a password. `.gitignore` already excludes `*.jks` and `*.keystore`.

## Rebuilding the JNI bridge (optional)

The prebuilt `libnexlauncher_jni.so` for `arm64-v8a` and `x86_64` is in
`app/src/main/jniLibs`. Rebuild it only if you change `app/src/main/cpp/nex_jni.c`:

```bash
$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang \
  -shared -fPIC -O2 -o app/src/main/jniLibs/arm64-v8a/libnexlauncher_jni.so app/src/main/cpp/nex_jni.c -llog
```

`x86_64-linux-android26-clang` does the same for `app/src/main/jniLibs/x86_64/`.

## Automatic builds

`.github/workflows/android.yml` runs the unit tests and builds a debug APK on every push, and
attaches a release APK to a GitHub release when you push a tag such as `v1.3.0`.

The workflow was written for this repository but has **not been run on GitHub Actions yet**; the
first push is the test. It needs no secrets because the release build uses the debug key.
