#include <jni.h>
#include <stdint.h>

#ifdef SONORA_HAS_MEDIORA
#include "mediora_bridge.h"
#endif

JNIEXPORT jstring JNICALL
Java_com_muaraai_sonora_data_native_MedioraBridge_nativeVersionJson(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
#ifdef SONORA_HAS_MEDIORA
    const char *res = mora_sonora_version_json();
    if (res == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":false,\"error\":\"null response\"}");
    }
    return (*env)->NewStringUTF(env, res);
#else
    return (*env)->NewStringUTF(
        env,
        "{\"ok\":false,\"error\":\"libmediora.so not bundled for this ABI\"}"
    );
#endif
}

JNIEXPORT jstring JNICALL
Java_com_muaraai_sonora_data_native_MedioraBridge_nativeSearchYouTubeJson(
    JNIEnv *env,
    jobject thiz,
    jstring query,
    jlong limit
) {
    (void)thiz;
    if (query == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":true,\"items\":[]}");
    }
#ifdef SONORA_HAS_MEDIORA
    const char *c_query = (*env)->GetStringUTFChars(env, query, NULL);
    if (c_query == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":false,\"error\":\"oom\",\"items\":[]}");
    }
    const char *res = mora_sonora_search_youtube_json(c_query, (int64_t)limit);
    (*env)->ReleaseStringUTFChars(env, query, c_query);
    if (res == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":false,\"error\":\"null response\",\"items\":[]}");
    }
    return (*env)->NewStringUTF(env, res);
#else
    (void)limit;
    return (*env)->NewStringUTF(
        env,
        "{\"ok\":false,\"error\":\"libmediora.so not bundled for this ABI\",\"items\":[]}"
    );
#endif
}

JNIEXPORT jstring JNICALL
Java_com_muaraai_sonora_data_native_MedioraBridge_nativeExtractAudioJson(
    JNIEnv *env,
    jobject thiz,
    jstring url_or_id
) {
    (void)thiz;
    if (url_or_id == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":false,\"error\":\"Empty YouTube URL or ID\"}");
    }
#ifdef SONORA_HAS_MEDIORA
    const char *c_target = (*env)->GetStringUTFChars(env, url_or_id, NULL);
    if (c_target == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":false,\"error\":\"oom\"}");
    }
    const char *res = mora_sonora_extract_audio_json(c_target);
    (*env)->ReleaseStringUTFChars(env, url_or_id, c_target);
    if (res == NULL) {
        return (*env)->NewStringUTF(env, "{\"ok\":false,\"error\":\"null response\"}");
    }
    return (*env)->NewStringUTF(env, res);
#else
    return (*env)->NewStringUTF(
        env,
        "{\"ok\":false,\"error\":\"libmediora.so not bundled for this ABI\"}"
    );
#endif
}
