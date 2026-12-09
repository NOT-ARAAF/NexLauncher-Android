cmake_minimum_required(VERSION 3.22.1)
project(nexlauncher_jni C)

add_library(nexlauncher_jni SHARED nex_jni.c)
target_compile_options(nexlauncher_jni PRIVATE -O2 -Wall)
find_library(log-lib log)
target_link_libraries(nexlauncher_jni ${log-lib} dl)

# Build with:
#   ./gradlew :app:externalNativeBuildDebug -PwithNativeBridge
# or directly (no Gradle integration needed):
#   $NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang \
#     -shared -fPIC -O2 -o ../jniLibs/arm64-v8a/libnexlauncher_jni.so nex_jni.c \
#     -I$JAVA_HOME/include -I$JAVA_HOME/include/linux -ldl
