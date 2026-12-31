/*
 * MEETUBE(offline voice search): the engine of the add-on, tinyasr (Apache-2.0, github.com/dkaraush/tinyasr),
 * for com.newtube.mobile.voice.TinyAsr. Built by build.sh; the .so files in jniLibs come from it.
 */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include "tinyasr.h"
#include "tinylid.h"

#define JNI(ret, name) JNIEXPORT ret JNICALL Java_com_newtube_mobile_voice_TinyAsr_##name

/* The engine's text is real UTF-8, NewStringUTF wants Java's own kind (and aborts on an emoji): bytes go up. */
static jbyteArray bytes(JNIEnv *env, const char *text) {
    if (!text) return NULL;
    size_t n = 0;
    while (text[n]) n++;
    jbyteArray out = (*env)->NewByteArray(env, (jsize) n);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, (jsize) n, (const jbyte *) text);
    return out;
}

static void fail(JNIEnv *env, const char *why) {
    jclass io = (*env)->FindClass(env, "java/io/IOException");
    if (io) (*env)->ThrowNew(env, io, why);
}

JNI(jlong, load)(JNIEnv *env, jclass c, jstring asr, jstring vad, jint threads) {
    (void) c;
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    char err[200] = "out of memory";
    tinyasr_models *m = a && v ? tinyasr_load_file(a, v, err, sizeof err) : NULL;
    if (a) (*env)->ReleaseStringUTFChars(env, asr, a);
    if (v) (*env)->ReleaseStringUTFChars(env, vad, v);
    if (!m) fail(env, err);
    else tinyasr_set_threads(m, (uint32_t) threads);
    return (jlong) (intptr_t) m;
}

JNI(void, free)(JNIEnv *env, jclass c, jlong m) {
    (void) env; (void) c;
    tinyasr_free((tinyasr_models *) (intptr_t) m);
}

JNI(jlong, open)(JNIEnv *env, jclass c, jlong m, jstring lang) {
    (void) c;
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    if (!l) return 0;
    char err[200] = "";
    tinyasr_session *s = tinyasr_session_new((tinyasr_models *) (intptr_t) m, l, NULL, 0, 0, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!s) fail(env, err);
    return (jlong) (intptr_t) s;
}

JNI(jbyteArray, push)(JNIEnv *env, jclass c, jlong s, jfloatArray pcm, jint n) {
    (void) c;
    if (n < 0 || n > (*env)->GetArrayLength(env, pcm)) return NULL;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!p) return NULL;
    const char *events = tinyasr_session_push((tinyasr_session *) (intptr_t) s, p, (size_t) n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return bytes(env, events);
}

JNI(jbyteArray, finish)(JNIEnv *env, jclass c, jlong s) {
    (void) c;
    return bytes(env, tinyasr_session_finish((tinyasr_session *) (intptr_t) s));
}

JNI(void, close)(JNIEnv *env, jclass c, jlong s) {
    (void) env; (void) c;
    tinyasr_session_free((tinyasr_session *) (intptr_t) s);
}

/* The language spoken, one of `among`; null when none is likely enough. */
JNI(jbyteArray, language)(JNIEnv *env, jclass c, jbyteArray model, jbyteArray vad, jfloatArray pcm,
                          jint n, jstring among) {
    (void) c;
    if (n < 0 || n > (*env)->GetArrayLength(env, pcm)) return NULL;
    jbyteArray out = NULL;
    jbyte *m = (*env)->GetByteArrayElements(env, model, NULL);
    TinylidModel *lid = m ? tinylid_load((const uint8_t *) m, (size_t) (*env)->GetArrayLength(env, model)) : NULL;
    if (m) (*env)->ReleaseByteArrayElements(env, model, m, JNI_ABORT);
    jbyte *v = lid ? (*env)->GetByteArrayElements(env, vad, NULL) : NULL;
    if (v) { // it then listens to the speech alone
        tinylid_set_vad(lid, (const uint8_t *) v, (size_t) (*env)->GetArrayLength(env, vad));
        (*env)->ReleaseByteArrayElements(env, vad, v, JNI_ABORT);
    }
    const char *l = lid ? (*env)->GetStringUTFChars(env, among, NULL) : NULL;
    jfloat *p = l ? (*env)->GetFloatArrayElements(env, pcm, NULL) : NULL;
    if (p) {
        char lang[32];
        float sure = 0;
        if (tinylid_detect(lid, p, (size_t) n, l, lang, sizeof lang, &sure) == 1 && sure >= 0.6f) out = bytes(env, lang);
        (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    }
    if (l) (*env)->ReleaseStringUTFChars(env, among, l);
    if (lid) tinylid_free(lid);
    return out;
}
