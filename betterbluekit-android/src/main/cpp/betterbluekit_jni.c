#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "betterbluekit_c.h"

#define LOG_TAG "BetterBlueKitJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static JavaVM *g_vm = NULL;
static pthread_mutex_t g_registry_mutex = PTHREAD_MUTEX_INITIALIZER;

typedef struct EventCtx {
    uint64_t handle;
    jobject callback_ref;
    struct EventCtx *next;
} EventCtx;

static EventCtx *g_client_events = NULL;
static EventCtx *g_global_log_event = NULL;

typedef struct CompletionCtx {
    jobject callback_ref;
} CompletionCtx;

static bool attach_jni(JNIEnv **out_env, bool *did_attach) {
    *did_attach = false;
    if (g_vm == NULL) return false;
    jint status = (*g_vm)->GetEnv(g_vm, (void **)out_env, JNI_VERSION_1_6);
    if (status == JNI_OK) return true;
    if (status == JNI_EDETACHED) {
        if ((*g_vm)->AttachCurrentThread(g_vm, out_env, NULL) == JNI_OK) {
            *did_attach = true;
            return true;
        }
    }
    LOGE("Failed to attach JVM thread (status=%d)", status);
    return false;
}

static void detach_jni(bool did_attach) {
    if (did_attach && g_vm != NULL) {
        (*g_vm)->DetachCurrentThread(g_vm);
    }
}

static void on_completion_trampoline(void *raw_ctx, bool ok, const char *json_payload) {
    if (raw_ctx == NULL) return;
    CompletionCtx *ctx = (CompletionCtx *)raw_ctx;

    JNIEnv *env = NULL;
    bool did_attach = false;
    if (attach_jni(&env, &did_attach)) {
        jclass cls = (*env)->GetObjectClass(env, ctx->callback_ref);
        if (cls != NULL) {
            jmethodID mid = (*env)->GetMethodID(env, cls, "onComplete", "(ZLjava/lang/String;)V");
            if (mid != NULL) {
                jstring jpayload = (*env)->NewStringUTF(env, json_payload ? json_payload : "{}");
                (*env)->CallVoidMethod(env, ctx->callback_ref, mid, ok ? JNI_TRUE : JNI_FALSE, jpayload);
                if ((*env)->ExceptionCheck(env)) {
                    (*env)->ExceptionDescribe(env);
                    (*env)->ExceptionClear(env);
                }
                if (jpayload != NULL) (*env)->DeleteLocalRef(env, jpayload);
            }
            (*env)->DeleteLocalRef(env, cls);
        }
        (*env)->DeleteGlobalRef(env, ctx->callback_ref);
        detach_jni(did_attach);
    }
    free(ctx);
}

static void on_event_trampoline(void *raw_ctx, const char *event_type, const char *json_payload) {
    if (raw_ctx == NULL) return;
    EventCtx *ctx = (EventCtx *)raw_ctx;

    JNIEnv *env = NULL;
    bool did_attach = false;
    if (attach_jni(&env, &did_attach)) {
        jclass cls = (*env)->GetObjectClass(env, ctx->callback_ref);
        if (cls != NULL) {
            jmethodID mid = (*env)->GetMethodID(env, cls, "onEvent", "(Ljava/lang/String;Ljava/lang/String;)V");
            if (mid != NULL) {
                jstring jtype = (*env)->NewStringUTF(env, event_type ? event_type : "");
                jstring jpayload = (*env)->NewStringUTF(env, json_payload ? json_payload : "{}");
                (*env)->CallVoidMethod(env, ctx->callback_ref, mid, jtype, jpayload);
                if ((*env)->ExceptionCheck(env)) {
                    (*env)->ExceptionDescribe(env);
                    (*env)->ExceptionClear(env);
                }
                if (jtype != NULL) (*env)->DeleteLocalRef(env, jtype);
                if (jpayload != NULL) (*env)->DeleteLocalRef(env, jpayload);
            }
            (*env)->DeleteLocalRef(env, cls);
        }
        detach_jni(did_attach);
    }
}

static CompletionCtx *make_completion_ctx(JNIEnv *env, jobject callback) {
    if (callback == NULL) return NULL;
    CompletionCtx *ctx = (CompletionCtx *)calloc(1, sizeof(CompletionCtx));
    if (ctx == NULL) return NULL;
    ctx->callback_ref = (*env)->NewGlobalRef(env, callback);
    return ctx;
}

static jstring consume_c_string(JNIEnv *env, char *cstr) {
    if (cstr == NULL) return (*env)->NewStringUTF(env, "");
    jstring result = (*env)->NewStringUTF(env, cstr);
    bbk_string_free(cstr);
    return result;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    g_vm = vm;
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeInit(
    JNIEnv *env,
    jobject thiz,
    jstring ca_bundle_path
) {
    (void)thiz;
    const char *path = ca_bundle_path ? (*env)->GetStringUTFChars(env, ca_bundle_path, NULL) : NULL;
    bool ok = bbk_init(path);
    if (path != NULL) {
        (*env)->ReleaseStringUTFChars(env, ca_bundle_path, path);
    }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeSetLogCallback(
    JNIEnv *env,
    jobject thiz,
    jobject callback
) {
    (void)thiz;
    pthread_mutex_lock(&g_registry_mutex);
    EventCtx *old = g_global_log_event;
    g_global_log_event = NULL;
    if (callback != NULL) {
        EventCtx *ctx = (EventCtx *)calloc(1, sizeof(EventCtx));
        if (ctx != NULL) {
            ctx->handle = 0;
            ctx->callback_ref = (*env)->NewGlobalRef(env, callback);
            g_global_log_event = ctx;
            bbk_set_log_callback(on_event_trampoline, ctx);
        }
    } else {
        bbk_set_log_callback(NULL, NULL);
    }
    pthread_mutex_unlock(&g_registry_mutex);

    if (old != NULL) {
        (*env)->DeleteGlobalRef(env, old->callback_ref);
        free(old);
    }
}

JNIEXPORT jstring JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)thiz;
    return consume_c_string(env, bbk_version());
}

JNIEXPORT jstring JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeSupportedRegions(
    JNIEnv *env,
    jobject thiz,
    jstring brand
) {
    (void)thiz;
    const char *c_brand = brand ? (*env)->GetStringUTFChars(env, brand, NULL) : NULL;
    char *res = bbk_supported_regions(c_brand);
    if (c_brand != NULL) (*env)->ReleaseStringUTFChars(env, brand, c_brand);
    return consume_c_string(env, res);
}

JNIEXPORT jstring JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeBetaRegions(
    JNIEnv *env,
    jobject thiz,
    jstring brand
) {
    (void)thiz;
    const char *c_brand = brand ? (*env)->GetStringUTFChars(env, brand, NULL) : NULL;
    char *res = bbk_beta_regions(c_brand);
    if (c_brand != NULL) (*env)->ReleaseStringUTFChars(env, brand, c_brand);
    return consume_c_string(env, res);
}

JNIEXPORT jboolean JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeRequiresPin(
    JNIEnv *env,
    jobject thiz,
    jstring brand,
    jstring region
) {
    (void)thiz;
    const char *c_brand = brand ? (*env)->GetStringUTFChars(env, brand, NULL) : NULL;
    const char *c_region = region ? (*env)->GetStringUTFChars(env, region, NULL) : NULL;
    bool res = bbk_requires_pin(c_brand, c_region);
    if (c_brand != NULL) (*env)->ReleaseStringUTFChars(env, brand, c_brand);
    if (c_region != NULL) (*env)->ReleaseStringUTFChars(env, region, c_region);
    return res ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeCreateClient(
    JNIEnv *env,
    jobject thiz,
    jstring config_json,
    jobject event_callback,
    jobjectArray error_out
) {
    (void)thiz;
    const char *c_cfg = config_json ? (*env)->GetStringUTFChars(env, config_json, NULL) : NULL;
    EventCtx *ectx = NULL;
    if (event_callback != NULL) {
        ectx = (EventCtx *)calloc(1, sizeof(EventCtx));
        if (ectx != NULL) {
            ectx->callback_ref = (*env)->NewGlobalRef(env, event_callback);
        }
    }

    char *err = NULL;
    uint64_t handle = bbk_client_create(
        c_cfg,
        ectx ? on_event_trampoline : NULL,
        ectx,
        &err
    );
    if (c_cfg != NULL) (*env)->ReleaseStringUTFChars(env, config_json, c_cfg);

    if (handle == 0) {
        if (ectx != NULL) {
            (*env)->DeleteGlobalRef(env, ectx->callback_ref);
            free(ectx);
        }
        if (error_out != NULL && (*env)->GetArrayLength(env, error_out) > 0) {
            jstring jerr = consume_c_string(env, err);
            (*env)->SetObjectArrayElement(env, error_out, 0, jerr);
            (*env)->DeleteLocalRef(env, jerr);
        } else if (err != NULL) {
            bbk_string_free(err);
        }
        return 0;
    }

    if (err != NULL) bbk_string_free(err);

    if (ectx != NULL) {
        pthread_mutex_lock(&g_registry_mutex);
        ectx->handle = handle;
        ectx->next = g_client_events;
        g_client_events = ectx;
        pthread_mutex_unlock(&g_registry_mutex);
    }

    return (jlong)handle;
}

JNIEXPORT void JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeDestroyClient(
    JNIEnv *env,
    jobject thiz,
    jlong handle
) {
    (void)thiz;
    uint64_t h = (uint64_t)handle;
    bbk_client_destroy(h);

    EventCtx *removed = NULL;
    pthread_mutex_lock(&g_registry_mutex);
    EventCtx **cur = &g_client_events;
    while (*cur != NULL) {
        if ((*cur)->handle == h) {
            removed = *cur;
            *cur = removed->next;
            break;
        }
        cur = &(*cur)->next;
    }
    pthread_mutex_unlock(&g_registry_mutex);

    if (removed != NULL) {
        (*env)->DeleteGlobalRef(env, removed->callback_ref);
        free(removed);
    }
}

JNIEXPORT jstring JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeOptionalFeatures(
    JNIEnv *env,
    jobject thiz,
    jlong handle
) {
    (void)thiz;
    return consume_c_string(env, bbk_client_optional_features((uint64_t)handle));
}

JNIEXPORT void JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeRegisterDevice(
    JNIEnv *env,
    jobject thiz,
    jlong handle,
    jobject callback
) {
    (void)thiz;
    CompletionCtx *ctx = make_completion_ctx(env, callback);
    bbk_client_register_device((uint64_t)handle, ctx, on_completion_trampoline);
}

JNIEXPORT void JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeLogin(
    JNIEnv *env,
    jobject thiz,
    jlong handle,
    jobject callback
) {
    (void)thiz;
    CompletionCtx *ctx = make_completion_ctx(env, callback);
    bbk_client_login((uint64_t)handle, ctx, on_completion_trampoline);
}

#define DEFINE_ASYNC_JSON_CALL(JavaName, CFn)                                      \
    JNIEXPORT void JNICALL                                                         \
    Java_dev_payton_betterblue_bridge_BetterBlueNative_##JavaName(                 \
        JNIEnv *env,                                                               \
        jobject thiz,                                                              \
        jlong handle,                                                              \
        jstring request_json,                                                      \
        jobject callback                                                           \
    ) {                                                                            \
        (void)thiz;                                                                \
        const char *c_req = request_json                                           \
            ? (*env)->GetStringUTFChars(env, request_json, NULL) : NULL;           \
        CompletionCtx *ctx = make_completion_ctx(env, callback);                   \
        CFn((uint64_t)handle, c_req, ctx, on_completion_trampoline);               \
        if (c_req != NULL) {                                                       \
            (*env)->ReleaseStringUTFChars(env, request_json, c_req);               \
        }                                                                          \
    }

JNIEXPORT jstring JNICALL
Java_dev_payton_betterblue_bridge_BetterBlueNative_nativeTroubleshootingMarkdown(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    return consume_c_string(env, bbk_troubleshooting_markdown());
}

DEFINE_ASYNC_JSON_CALL(nativeSendMfaCode, bbk_client_send_mfa_code)
DEFINE_ASYNC_JSON_CALL(nativeVerifyMfaCode, bbk_client_verify_mfa_code)
DEFINE_ASYNC_JSON_CALL(nativeCompleteMfaLogin, bbk_client_complete_mfa_login)
DEFINE_ASYNC_JSON_CALL(nativeFetchVehicles, bbk_client_fetch_vehicles)
DEFINE_ASYNC_JSON_CALL(nativeFetchVehicleStatus, bbk_client_fetch_vehicle_status)
DEFINE_ASYNC_JSON_CALL(nativeSendCommand, bbk_client_send_command)
DEFINE_ASYNC_JSON_CALL(nativeFetchEvTripSummary, bbk_client_fetch_ev_trip_summary)
DEFINE_ASYNC_JSON_CALL(nativeRequestSurroundViewCapture, bbk_client_request_surround_view_capture)
DEFINE_ASYNC_JSON_CALL(nativeFetchSurroundViewCaptures, bbk_client_fetch_surround_view_captures)
DEFINE_ASYNC_JSON_CALL(nativeFetchSurroundViewImagery, bbk_client_fetch_surround_view_imagery)
