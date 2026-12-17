#include <jni.h>
#include <cstdlib>
#include <cstring>
#include <pthread.h>
#include <unistd.h>
#include <android/log.h>
#include "node.h"

static const char *TAG = "ChaoxingNode";
static int pipe_stdout[2];
static int pipe_stderr[2];

static void *redirect_stderr(void *) {
    char buf[4096];
    ssize_t n;
    while ((n = read(pipe_stderr[0], buf, sizeof(buf) - 1)) > 0) {
        if (buf[n - 1] == '\n') --n;
        buf[n] = 0;
        __android_log_write(ANDROID_LOG_ERROR, TAG, buf);
    }
    return nullptr;
}

static void *redirect_stdout(void *) {
    char buf[4096];
    ssize_t n;
    while ((n = read(pipe_stdout[0], buf, sizeof(buf) - 1)) > 0) {
        if (buf[n - 1] == '\n') --n;
        buf[n] = 0;
        __android_log_write(ANDROID_LOG_INFO, TAG, buf);
    }
    return nullptr;
}

static int start_log_redirect() {
    setvbuf(stdout, nullptr, _IOLBF, 0);
    if (pipe(pipe_stdout) == -1) return -1;
    dup2(pipe_stdout[1], STDOUT_FILENO);
    setvbuf(stderr, nullptr, _IOLBF, 0);
    if (pipe(pipe_stderr) == -1) return -1;
    dup2(pipe_stderr[1], STDERR_FILENO);
    pthread_t out_thread, err_thread;
    if (pthread_create(&out_thread, nullptr, redirect_stdout, nullptr) != 0) return -1;
    pthread_detach(out_thread);
    if (pthread_create(&err_thread, nullptr, redirect_stderr, nullptr) != 0) return -1;
    pthread_detach(err_thread);
    return 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_cn_openwtu_ichaoxingboard_NodeRunner_startNodeWithArguments(
        JNIEnv *env, jobject /* this */, jobjectArray arguments) {
    jsize argc = env->GetArrayLength(arguments);
    int bytes = 0;
    for (int i = 0; i < argc; i++) {
        const char *arg = env->GetStringUTFChars((jstring) env->GetObjectArrayElement(arguments, i), nullptr);
        if (arg) {
            bytes += static_cast<int>(strlen(arg)) + 1;
            env->ReleaseStringUTFChars((jstring) env->GetObjectArrayElement(arguments, i), arg);
        }
    }
    if (bytes == 0) bytes = 1;
    char *buffer = static_cast<char *>(calloc(bytes, sizeof(char)));
    if (!buffer) return -1;
    char **argv = static_cast<char **>(calloc(argc, sizeof(char *)));
    if (!argv) { free(buffer); return -1; }
    char *cursor = buffer;
    for (int i = 0; i < argc; i++) {
        jstring jarg = (jstring) env->GetObjectArrayElement(arguments, i);
        const char *arg = env->GetStringUTFChars(jarg, nullptr);
        argv[i] = cursor;
        if (arg) {
            strcpy(cursor, arg);
            cursor += strlen(arg) + 1;
            env->ReleaseStringUTFChars(jarg, arg);
        }
    }
    if (start_log_redirect() == -1) {
        __android_log_write(ANDROID_LOG_ERROR, TAG, "failed to redirect Node logs");
    }
    int result = node::Start(argc, argv);
    free(argv);
    free(buffer);
    return result;
}
