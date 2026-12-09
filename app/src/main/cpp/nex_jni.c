/*
 * NexLauncher native bridge.
 *
 * Android does not allow executing binaries from app-writable storage, so a launcher
 * cannot spawn `java` as a child process. Instead this library dlopen()s the Android
 * build of libjvm.so from the downloaded runtime pack and creates the JVM in-process.
 *
 * It also redirects the JVM's stdout/stderr into a pipe so the Kotlin UI can show logs.
 *
 * Build (arm64):
 *   $NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang \
 *     -shared -fPIC -O2 -o app/src/main/jniLibs/arm64-v8a/libnexlauncher_jni.so \
 *     app/src/main/cpp/nex_jni.c -I$JAVA_HOME/include -I$JAVA_HOME/include/linux -ldl
 */

#include <jni.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#define NEX_VERSION "nex-jni 1.0"

typedef jint (*CreateJavaVM_t)(JavaVM **, void **, void *);

static JavaVM *g_vm = NULL;
static void *g_jvm_handle = NULL;
static int g_log_read = -1;
static int g_log_write = -1;
static char g_error[1024];
static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;

static void set_error(const char *message) {
    pthread_mutex_lock(&g_lock);
    snprintf(g_error, sizeof(g_error), "%s", message ? message : "unknown error");
    pthread_mutex_unlock(&g_lock);
}

static void set_error2(const char *prefix, const char *detail) {
    pthread_mutex_lock(&g_lock);
    snprintf(g_error, sizeof(g_error), "%s%s", prefix, detail ? detail : "");
    pthread_mutex_unlock(&g_lock);
}

static const char *safe_utf(JNIEnv *env, jstring value, char *buffer, size_t size) {
    if (value == NULL) {
        buffer[0] = '\0';
        return buffer;
    }
    const char *chars = (*env)->GetStringUTFChars(env, value, NULL);
    if (chars == NULL) {
        buffer[0] = '\0';
        return buffer;
    }
    snprintf(buffer, size, "%s", chars);
    (*env)->ReleaseStringUTFChars(env, value, chars);
    return buffer;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void) vm;
    (void) reserved;
    return JNI_VERSION_1_6;
}

JNIEXPORT jstring JNICALL
Java_com_nexlauncher_data_NativeBridge_bridgeVersion(JNIEnv *env, jobject thiz) {
    (void) thiz;
#if defined(__aarch64__)
    const char *abi = "aarch64";
#elif defined(__arm__)
    const char *abi = "arm";
#elif defined(__x86_64__)
    const char *abi = "x86_64";
#elif defined(__i386__)
    const char *abi = "x86";
#else
    const char *abi = "unknown";
#endif
    char buffer[128];
    snprintf(buffer, sizeof(buffer), "%s (%s, %d-bit)", NEX_VERSION, abi, (int) (sizeof(void *) * 8));
    return (*env)->NewStringUTF(env, buffer);
}

JNIEXPORT jint JNICALL
Java_com_nexlauncher_data_NativeBridge_createVm(
        JNIEnv *env, jobject thiz, jstring javaHome, jstring classpath,
        jobjectArray jvmArgs, jstring workingDir, jstring tmpDir) {
    (void) thiz;
    char home[1024], cp[8192], work[1024], tmp[1024];
    safe_utf(env, javaHome, home, sizeof(home));
    safe_utf(env, classpath, cp, sizeof(cp));
    safe_utf(env, workingDir, work, sizeof(work));
    safe_utf(env, tmpDir, tmp, sizeof(tmp));

    if (home[0] == '\0') {
        set_error("javaHome is empty");
        return -1;
    }
    if (g_vm != NULL) {
        return 0; /* already created */
    }

    char libjvm[1200];
    snprintf(libjvm, sizeof(libjvm), "%s/lib/server/libjvm.so", home);
    g_jvm_handle = dlopen(libjvm, RTLD_NOW | RTLD_GLOBAL);
    if (g_jvm_handle == NULL) {
        char detail[512];
        const char *dl = dlerror();
        snprintf(detail, sizeof(detail), " (%s)", dl ? dl : "dlopen failed");
        set_error2("Could not load libjvm.so", detail);
        return -2;
    }

    CreateJavaVM_t create = (CreateJavaVM_t) dlsym(g_jvm_handle, "JNI_CreateJavaVM");
    if (create == NULL) {
        set_error("libjvm.so does not export JNI_CreateJavaVM");
        dlclose(g_jvm_handle);
        g_jvm_handle = NULL;
        return -3;
    }

    /* Redirect the JVM's stdout/stderr into a pipe the UI reads. Only after libjvm
       loaded successfully, so failures keep normal logging. */
    int fds[2];
    if (pipe(fds) == 0) {
        fcntl(fds[0], F_SETFD, FD_CLOEXEC);
        fcntl(fds[1], F_SETFD, FD_CLOEXEC);
        g_log_read = fds[0];
        g_log_write = fds[1];
        fflush(stdout);
        fflush(stderr);
        dup2(g_log_write, STDOUT_FILENO);
        dup2(g_log_write, STDERR_FILENO);
    }

    setenv("JAVA_HOME", home, 1);
    if (work[0] != '\0') {
        if (chdir(work) != 0) { /* non-fatal */ }
    }

    int user_count = jvmArgs != NULL ? (*env)->GetArrayLength(env, jvmArgs) : 0;
    int option_count = user_count + 8;
    JavaVMOption *options = (JavaVMOption *) calloc((size_t) option_count, sizeof(JavaVMOption));
    if (options == NULL) {
        set_error("Out of memory while preparing JVM options");
        return -4;
    }
    char **owned = (char **) calloc((size_t) option_count, sizeof(char *));
    if (owned == NULL) {
        free(options);
        set_error("Out of memory while preparing JVM options");
        return -4;
    }

    int index = 0;
    owned[index] = (char *) malloc(strlen(home) + 24);
    sprintf(owned[index], "-Djava.home=%s", home);
    options[index].optionString = owned[index];
    index++;

    owned[index] = (char *) malloc(strlen(cp) + 40);
    sprintf(owned[index], "-Djava.class.path=%s", cp);
    options[index].optionString = owned[index];
    index++;

    owned[index] = (char *) malloc(strlen(tmp) + 24);
    sprintf(owned[index], "-Djava.io.tmpdir=%s", tmp);
    options[index].optionString = owned[index];
    index++;

    owned[index] = (char *) malloc(strlen(work) + 20);
    sprintf(owned[index], "-Duser.home=%s", work);
    options[index].optionString = owned[index];
    index++;

    options[index++].optionString = "-Djava.awt.headless=true";
    options[index++].optionString = "-Dos.name=Linux";
    options[index++].optionString = "-Dfile.encoding=UTF-8";
    options[index++].optionString = "-XX:+UseSerialGC";

    for (int i = 0; i < user_count && index < option_count; i++) {
        jstring arg = (jstring) (*env)->GetObjectArrayElement(env, jvmArgs, i);
        char buffer[2048];
        safe_utf(env, arg, buffer, sizeof(buffer));
        owned[index] = strdup(buffer);
        options[index].optionString = owned[index];
    index++;
        (*env)->DeleteLocalRef(env, arg);
    }

    JavaVMInitArgs vm_args;
    memset(&vm_args, 0, sizeof(vm_args));
    vm_args.version = JNI_VERSION_1_6;
    vm_args.nOptions = index;
    vm_args.options = options;
    vm_args.ignoreUnrecognized = JNI_TRUE;

    JNIEnv *jni_env = NULL;
    jint result = create(&g_vm, (void **) &jni_env, &vm_args);

    for (int i = 0; i < option_count; i++) {
        if (owned[i] != NULL) free(owned[i]);
    }
    free(owned);
    free(options);

    if (result != JNI_OK) {
        char detail[128];
        snprintf(detail, sizeof(detail), "JNI_CreateJavaVM returned %d", (int) result);
        set_error(detail);
        g_vm = NULL;
        return result;
    }
    set_error("");
    return 0;
}

static JNIEnv *current_env(void) {
    if (g_vm == NULL) {
        set_error("JVM has not been created");
        return NULL;
    }
    JNIEnv *env = NULL;
    jint status = (*g_vm)->GetEnv(g_vm, (void **) &env, JNI_VERSION_1_6);
    if (status == JNI_EDETACHED) {
        if ((*g_vm)->AttachCurrentThread(g_vm, (void **) &env, NULL) != JNI_OK) {
            set_error("Could not attach thread to the JVM");
            return NULL;
        }
    } else if (status != JNI_OK) {
        set_error("Could not obtain JNIEnv");
        return NULL;
    }
    return env;
}

JNIEXPORT jint JNICALL
Java_com_nexlauncher_data_NativeBridge_runMain(
        JNIEnv *env, jobject thiz, jstring mainClass, jobjectArray args) {
    (void) thiz;
    (void) env;
    JNIEnv *jni = current_env();
    if (jni == NULL) return -1;

    char class_name[512];
    safe_utf(jni, mainClass, class_name, sizeof(class_name));
    if (class_name[0] == '\0') {
        set_error("main class is empty");
        return -2;
    }
    char dotted[512];
    snprintf(dotted, sizeof(dotted), "%s", class_name);
    for (char *p = dotted; *p; ++p) {
        if (*p == '.') *p = '/';
    }

    jclass clazz = (*jni)->FindClass(jni, dotted);
    if (clazz == NULL) {
        (*jni)->ExceptionDescribe(jni);
        (*jni)->ExceptionClear(jni);
        set_error2("Class not found: ", class_name);
        return -3;
    }
    jmethodID method = (*jni)->GetStaticMethodID(jni, clazz, "main", "([Ljava/lang/String;)V");
    if (method == NULL) {
        (*jni)->ExceptionDescribe(jni);
        (*jni)->ExceptionClear(jni);
        set_error2("No main(String[]) method in ", class_name);
        return -4;
    }

    int count = args != NULL ? (*jni)->GetArrayLength(jni, args) : 0;
    jclass string_class = (*jni)->FindClass(jni, "java/lang/String");
    jobjectArray java_args = (*jni)->NewObjectArray(jni, count, string_class, NULL);
    for (int i = 0; i < count; i++) {
        jstring value = (jstring) (*jni)->GetObjectArrayElement(jni, args, i);
        (*jni)->SetObjectArrayElement(jni, java_args, i, value);
        if (value != NULL) (*jni)->DeleteLocalRef(jni, value);
    }

    (*jni)->CallStaticVoidMethod(jni, clazz, method, java_args);
    if ((*jni)->ExceptionCheck(jni)) {
        (*jni)->ExceptionDescribe(jni);
        (*jni)->ExceptionClear(jni);
        set_error("Uncaught exception from main");
        return -5;
    }
    set_error("");
    return 0;
}

JNIEXPORT jstring JNICALL
Java_com_nexlauncher_data_NativeBridge_systemProperty(JNIEnv *env, jobject thiz, jstring key) {
    (void) thiz;
    (void) env;
    JNIEnv *jni = current_env();
    if (jni == NULL) return NULL;
    jclass system = (*jni)->FindClass(jni, "java/lang/System");
    if (system == NULL) return NULL;
    jmethodID get_property = (*jni)->GetStaticMethodID(
            jni, system, "getProperty", "(Ljava/lang/String;)Ljava/lang/String;");
    if (get_property == NULL) return NULL;
    jstring value = (jstring) (*jni)->CallStaticObjectMethod(jni, system, get_property, key);
    if ((*jni)->ExceptionCheck(jni)) {
        (*jni)->ExceptionClear(jni);
        return NULL;
    }
    return value;
}

JNIEXPORT jint JNICALL
Java_com_nexlauncher_data_NativeBridge_takeLogFd(JNIEnv *env, jobject thiz) {
    (void) env;
    (void) thiz;
    int fd = g_log_read;
    g_log_read = -1;
    return fd;
}

JNIEXPORT void JNICALL
Java_com_nexlauncher_data_NativeBridge_closeLogPipe(JNIEnv *env, jobject thiz) {
    (void) env;
    (void) thiz;
    if (g_log_read >= 0) {
        close(g_log_read);
        g_log_read = -1;
    }
    if (g_log_write >= 0) {
        close(g_log_write);
        g_log_write = -1;
    }
}

JNIEXPORT jstring JNICALL
Java_com_nexlauncher_data_NativeBridge_lastError(JNIEnv *env, jobject thiz) {
    (void) thiz;
    pthread_mutex_lock(&g_lock);
    char copy[1024];
    snprintf(copy, sizeof(copy), "%s", g_error);
    pthread_mutex_unlock(&g_lock);
    return (*env)->NewStringUTF(env, copy);
}

JNIEXPORT void JNICALL
Java_com_nexlauncher_data_NativeBridge_destroyVm(JNIEnv *env, jobject thiz) {
    (void) env;
    (void) thiz;
    if (g_vm != NULL) {
        (*g_vm)->DestroyJavaVM(g_vm);
        g_vm = NULL;
    }
    if (g_jvm_handle != NULL) {
        dlclose(g_jvm_handle);
        g_jvm_handle = NULL;
    }
}
