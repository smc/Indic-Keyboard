// SPDX-License-Identifier: Apache-2.0
#include <jni.h>
#include <cstring>
#include <string>
#include "tinyasr.h"

namespace {
struct Recognizer {
    tinyasr_models* model = nullptr;
    tinyasr_session* stream = nullptr;
    std::string language;
    ~Recognizer() {
        tinyasr_session_free(stream);
        tinyasr_free(model);
    }
};

void fail(JNIEnv* env) {
    if (!env->ExceptionCheck())
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), "TinyASR recognition failed");
}

std::string utf(JNIEnv* env, jstring value) {
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_smc_inputmethod_indic_voice_TinyAsrStream_load(JNIEnv* env, jclass, jstring dir, jstring lang) {
    const auto path = utf(env, dir);
    if (env->ExceptionCheck()) return 0;
    auto* r = new Recognizer;
    r->language = utf(env, lang);
    if (!env->ExceptionCheck())
        r->model = tinyasr_load_file((path + "/model.tzf").c_str(),
                                    (path + "/vad.onnx").c_str(), nullptr, 0);
    if (!r->model) {
        delete r;
        fail(env);
        return 0;
    }
    tinyasr_set_threads(r->model, 2);
    return reinterpret_cast<jlong>(r);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_smc_inputmethod_indic_voice_TinyAsrStream_feed(JNIEnv* env, jclass, jlong handle, jfloatArray audio) {
    auto* r = reinterpret_cast<Recognizer*>(handle);
    if (!r) { fail(env); return nullptr; }
    if (!r->stream) {
        if (!audio) return nullptr;
        r->stream = tinyasr_session_new(r->model, r->language.c_str(), nullptr, 0, 0, nullptr, 0);
        if (!r->stream) { fail(env); return nullptr; }
    }
    const char* events;
    if (audio) {
        const jsize count = env->GetArrayLength(audio);
        auto* pcm = env->GetFloatArrayElements(audio, nullptr);
        if (!pcm) return nullptr;
        events = tinyasr_session_push(r->stream, pcm, count);
        env->ReleaseFloatArrayElements(audio, pcm, JNI_ABORT);
    } else {
        events = tinyasr_session_finish(r->stream);
    }
    // The engine owns the UTF-8 JSON until the next call or session teardown.
    jbyteArray copy = nullptr;
    if (!events) fail(env);
    else if (std::strcmp(events, "[]") != 0) {
        const auto size = static_cast<jsize>(std::strlen(events));
        copy = env->NewByteArray(size);
        if (copy) env->SetByteArrayRegion(copy, 0, size, reinterpret_cast<const jbyte*>(events));
    }
    if (!audio) {
        tinyasr_session_free(r->stream);
        r->stream = nullptr;
    }
    return copy;
}

extern "C" JNIEXPORT void JNICALL
Java_org_smc_inputmethod_indic_voice_TinyAsrStream_release(JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<Recognizer*>(handle);
}
