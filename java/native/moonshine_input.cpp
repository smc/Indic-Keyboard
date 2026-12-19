// SPDX-License-Identifier: Apache-2.0
#include "moonshine-c-api.h"
#include <jni.h>
#include <cstring>

#define JNI_FN(n) Java_org_smc_inputmethod_indic_voice_MoonshineStream_##n
namespace {
bool failed(JNIEnv* env, int rc) {
    if (rc >= 0) return false;
    env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), moonshine_error_to_string(rc));
    return true;
}
}
extern "C" {
JNIEXPORT jint JNICALL JNI_FN(load)(JNIEnv* env,jclass,jstring path) {
    const char* dir=env->GetStringUTFChars(path,nullptr);
    if (!dir) return -1;
    int h=moonshine_load_transcriber_from_files(dir,MOONSHINE_MODEL_ARCH_SMALL_STREAMING,
                                                 nullptr,0,MOONSHINE_HEADER_VERSION);
    env->ReleaseStringUTFChars(path,dir);
    failed(env,h);
    return h;
}
JNIEXPORT jint JNICALL JNI_FN(start)(JNIEnv* env,jclass,jint h) {
    int s=moonshine_create_stream(h,0);
    if(failed(env,s)) return -1;
    if(failed(env,moonshine_start_stream(h,s))) {moonshine_free_stream(h,s);return -1;}
    return s;
}
JNIEXPORT void JNICALL JNI_FN(feed)(JNIEnv* env,jobject self,jint h,jint s,jfloatArray audio,jboolean end) {
    const int n=env->GetArrayLength(audio);
    if(n) {
        auto pcm=env->GetFloatArrayElements(audio,nullptr);
        if(!pcm) return;
        int rc=moonshine_transcribe_add_audio_to_stream(h,s,pcm,n,16000,0);
        env->ReleaseFloatArrayElements(audio,pcm,JNI_ABORT);
        if(failed(env,rc)) return;
    }
    if(end && failed(env,moonshine_stop_stream(h,s))) return;
    transcript_t* result=nullptr;
    if(failed(env,moonshine_transcribe_stream(h,s,0,&result)) || !result) return;
    auto emit=env->GetMethodID(env->GetObjectClass(self),"line","(J[BZ)V");
    if(!emit) return;
    for(uint64_t i=0;i<result->line_count;i++){
        auto &line=result->lines[i];
        if(!line.is_updated && !line.is_new && !line.has_text_changed && !line.is_complete && !end) continue;
        const char* text=line.text?line.text:"";
        auto data=env->NewByteArray(strlen(text));
        if(!data) return;
        env->SetByteArrayRegion(data,0,strlen(text),reinterpret_cast<const jbyte*>(text));
        env->CallVoidMethod(self,emit,(jlong)line.id,data,(jboolean)(line.is_complete||end));
        env->DeleteLocalRef(data);
        if(env->ExceptionCheck()) return;
    }
}
JNIEXPORT void JNICALL JNI_FN(release)(JNIEnv*,jclass,jint h,jint s) {
    if(s>=0) moonshine_free_stream(h,s);
    else moonshine_free_transcriber(h);
}
}
