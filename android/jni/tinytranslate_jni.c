#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include "tinytranslate.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "TinyTranslateJNI", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "TinyTranslateJNI", __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_com_babaramin_sub_TinyTranslateNative_nativeLoad(
        JNIEnv *env, jclass clazz,
        jstring corePathJ, jstring srcLangPathJ, jstring srcInPathJ,
        jstring tgtLangPathJ, jstring tgtOutPathJ) {
    const char *corePath = (*env)->GetStringUTFChars(env, corePathJ, NULL);
    const char *srcLangPath = (*env)->GetStringUTFChars(env, srcLangPathJ, NULL);
    const char *srcInPath = (*env)->GetStringUTFChars(env, srcInPathJ, NULL);
    const char *tgtLangPath = (*env)->GetStringUTFChars(env, tgtLangPathJ, NULL);
    const char *tgtOutPath = (*env)->GetStringUTFChars(env, tgtOutPathJ, NULL);

    char err[512] = {0};
    tinytranslate_core *core = tinytranslate_core_load_file(corePath, err, sizeof(err));
    tinytranslate_translator *tr = NULL;
    if (!core) {
        LOGE("tinytranslate_core_load_file failed: %s", err);
    } else {
        tr = tinytranslate_load_file(core, srcLangPath, srcInPath, tgtLangPath, tgtOutPath, err, sizeof(err));
        tinytranslate_core_free(core); /* translator retains internal Arc ref */
        if (!tr) {
            LOGE("tinytranslate_load_file failed: %s", err);
        } else {
            tinytranslate_set_threads(tr, 4);
            LOGI("tinytranslate_load_file OK");
        }
    }

    (*env)->ReleaseStringUTFChars(env, corePathJ, corePath);
    (*env)->ReleaseStringUTFChars(env, srcLangPathJ, srcLangPath);
    (*env)->ReleaseStringUTFChars(env, srcInPathJ, srcInPath);
    (*env)->ReleaseStringUTFChars(env, tgtLangPathJ, tgtLangPath);
    (*env)->ReleaseStringUTFChars(env, tgtOutPathJ, tgtOutPath);

    return (jlong)(intptr_t)tr;
}

JNIEXPORT jstring JNICALL
Java_com_babaramin_sub_TinyTranslateNative_nativeTranslate(
        JNIEnv *env, jclass clazz, jlong handle, jstring textJ, jint beam, jint ctrlMask) {
    tinytranslate_translator *tr = (tinytranslate_translator *)(intptr_t)handle;
    if (!tr || !textJ) return (*env)->NewStringUTF(env, "");

    const char *utf = (*env)->GetStringUTFChars(env, textJ, NULL);
    size_t outLen = 0;
    char *res = tinytranslate_translate(tr, utf, 0, 0, (uint32_t)beam, (uint16_t)ctrlMask, &outLen);
    (*env)->ReleaseStringUTFChars(env, textJ, utf);

    if (!res) return (*env)->NewStringUTF(env, "");
    jstring jres = (*env)->NewStringUTF(env, res);
    tinytranslate_string_free(res);
    return jres;
}

JNIEXPORT void JNICALL
Java_com_babaramin_sub_TinyTranslateNative_nativeFree(JNIEnv *env, jclass clazz, jlong handle) {
    if (handle != 0) {
        tinytranslate_free((tinytranslate_translator *)(intptr_t)handle);
    }
}
