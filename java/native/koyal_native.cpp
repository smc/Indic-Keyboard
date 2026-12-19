// SPDX-License-Identifier: Apache-2.0
#include <jni.h>
#include <onnxruntime_cxx_api.h>
#include <algorithm>
#include <array>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstring>
#include <fstream>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <vector>

namespace {
using Clock = std::chrono::steady_clock;
double ms(Clock::time_point start) { return std::chrono::duration<double,std::milli>(Clock::now()-start).count(); }
Ort::Env& environment() {
    static Ort::Env env(ORT_LOGGING_LEVEL_WARNING,"KoyalLocal");
    static const bool disabled = [] { env.DisableTelemetryEvents(); return true; }();
    (void)disabled; return env;
}
Ort::SessionOptions options(int threads) {
    Ort::SessionOptions o; o.SetIntraOpNumThreads(threads); o.SetInterOpNumThreads(1); return o;
}
Ort::MemoryInfo memory() { return Ort::MemoryInfo::CreateCpu(OrtArenaAllocator,OrtMemTypeDefault); }
template<typename T> Ort::Value tensor(T* data,size_t size,std::initializer_list<int64_t> shape) {
    return Ort::Value::CreateTensor<T>(memory(),data,size,shape.begin(),shape.size());
}
std::vector<uint8_t> bytes(JNIEnv* e,jbyteArray a) {
    if(!a) throw std::invalid_argument("Missing model");
    std::vector<uint8_t> b(e->GetArrayLength(a));
    e->GetByteArrayRegion(a,0,b.size(),reinterpret_cast<jbyte*>(b.data())); return b;
}
void fail(JNIEnv* e,const std::exception& x) {
    if(!e->ExceptionCheck()) e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),x.what());
}
struct Recognizer {
    Ort::Session pre{nullptr},enc{nullptr},dec{nullptr};
    std::array<std::string,513> vocab;
    std::atomic<bool> cancelled{false};
    std::mutex runMutex;
    std::array<double,3> timing{};
    Recognizer(const std::string& path,const std::vector<uint8_t>& frontend) {
        auto o=options(2);
        pre=Ort::Session(environment(),frontend.data(),frontend.size(),o);
        enc=Ort::Session(environment(),(path+"/encoder-model.int8.onnx").c_str(),o);
        dec=Ort::Session(environment(),(path+"/decoder_joint-model.int8.onnx").c_str(),o);
        std::ifstream file(path+"/vocab.txt"); std::string line;
        while(std::getline(file,line)) {
            auto split=line.rfind(' '); if(split==std::string::npos) continue;
            int index=std::stoi(line.substr(split+1));
            if(index<0||index>=513) throw std::runtime_error("Invalid vocabulary index");
            vocab[index]=line.substr(0,split);
        }
        for(const auto& word:vocab) if(word.empty()) throw std::runtime_error("Incomplete vocabulary");
    }
    void check() { if(cancelled.load()) throw std::runtime_error("Recognition cancelled"); }
    std::string recognize(std::vector<float>& audio) {
        std::lock_guard<std::mutex> lock(runMutex); check();
        if(audio.size()<4000||audio.size()>160000) throw std::invalid_argument("Use 0.25-10 seconds of audio");
        int64_t length=audio.size();
        auto begin=Clock::now();
        std::array<Ort::Value,2> in{tensor(audio.data(),audio.size(),{1,length}),tensor(&length,1,{1})};
        const char* pi[]={"waveforms","waveforms_lens"}; const char* po[]={"features","features_lens"};
        auto features=pre.Run(Ort::RunOptions{nullptr},pi,in.data(),2,po,2);
        timing[0]=ms(begin); check();begin=Clock::now();
        const char* ei[]={"audio_signal","length"};const char* eo[]={"outputs","encoded_lengths"};
        auto encoded=enc.Run(Ort::RunOptions{nullptr},ei,features.data(),2,eo,2);
        timing[1]=ms(begin);check();begin=Clock::now();
        auto shape=encoded[0].GetTensorTypeAndShapeInfo().GetShape();
        if(shape.size()!=3||shape[0]!=1||shape[1]!=512) throw std::runtime_error("Unexpected encoder shape");
        int64_t padded=shape[2],frames=encoded[1].GetTensorData<int64_t>()[0];
        if(frames<0||frames>padded)throw std::runtime_error("Invalid encoded length");
        const float* encoding=encoded[0].GetTensorData<float>();
        std::array<float,512> vector{};std::array<float,640> hidden{},cell{};
        int32_t previous=512,count=1;
        std::array<Ort::Value,5> inputs{
            tensor(vector.data(),512,{1,512,1}),tensor(&previous,1,{1,1}),tensor(&count,1,{1}),
            tensor(hidden.data(),640,{1,1,640}),tensor(cell.data(),640,{1,1,640})};
        const char* di[]={"encoder_outputs","targets","target_length","input_states_1","input_states_2"};
        const char* dout[]={"outputs","output_states_1","output_states_2"};
        std::string text;int64_t frame=0;int emitted=0;
        while(frame<frames) {
            check();for(int c=0;c<512;c++)vector[c]=encoding[c*padded+frame];
            auto out=dec.Run(Ort::RunOptions{nullptr},di,inputs.data(),5,dout,3);
            if(out[0].GetTensorTypeAndShapeInfo().GetElementCount()!=518
                ||out[1].GetTensorTypeAndShapeInfo().GetElementCount()!=640
                ||out[2].GetTensorTypeAndShapeInfo().GetElementCount()!=640)
                throw std::runtime_error("Unexpected decoder shape");
            const float* scores=out[0].GetTensorData<float>();
            int token=std::max_element(scores,scores+513)-scores;
            int duration=std::max_element(scores+513,scores+518)-(scores+513);
            if(token!=512) {
                text+=vocab[token];previous=token;emitted++;
                std::copy_n(out[1].GetTensorData<float>(),640,hidden.begin());
                std::copy_n(out[2].GetTensorData<float>(),640,cell.begin());
            }
            if(duration>0){frame+=duration;emitted=0;}
            else if(token==512||emitted>=10){frame++;emitted=0;}
        }
        check();timing[2]=ms(begin);
        const std::string marker="\xe2\x96\x81";
        for(size_t p=0;(p=text.find(marker,p))!=std::string::npos;p++)text.replace(p,marker.size()," ");
        auto first=text.find_first_not_of(" \t\n\r\f\v");
        return first==std::string::npos ? "" : text.substr(first,text.find_last_not_of(" \t\n\r\f\v")-first+1);
    }
};
struct Vad {
    static constexpr int FRAME=512,PREROLL=4096,MAX=159744;
    Ort::Session session{nullptr};
    std::array<float,256> state{};std::array<float,576> input{};
    std::array<float,MAX> audio{};int64_t rate=16000;
    std::array<Ort::Value,3> inputs;
    float level=0;bool speaking=false;
    int used=0,speech=0,quiet=0,quietSamples;bool active=false;std::mutex mutex;
    Vad(const std::vector<uint8_t>& model,int quietMs):
      inputs{tensor(input.data(),576,{1,576}),tensor(state.data(),256,{2,1,128}),tensor(&rate,1,{})},
      quietSamples(((quietMs*16+511)/512)*512) {
        if(quietMs<160||quietMs>1500)throw std::invalid_argument("Invalid pause window");
        auto o=options(1);session=Ort::Session(environment(),model.data(),model.size(),o);
    }
    std::vector<float> finish() {
        std::vector<float> result;
        if(speech>=1536&&used>=4000)result.assign(audio.begin(),audio.begin()+used);
        std::fill(audio.begin(),audio.end(),0);used=speech=quiet=0;active=false;return result;
    }
    std::vector<float> feed(const float* frame) {
        double energy=0;for(int i=0;i<FRAME;i++)energy+=frame[i]*frame[i];
        level=std::min(1.f,static_cast<float>(std::sqrt(energy/FRAME)*20));
        std::copy_n(frame,FRAME,input.begin()+64);
        const char* names[]={"input","state","sr"};const char* outputs[]={"output","stateN"};
        auto out=session.Run(Ort::RunOptions{nullptr},names,inputs.data(),3,outputs,2);
        if(out[1].GetTensorTypeAndShapeInfo().GetElementCount()!=256)throw std::runtime_error("Invalid VAD state");
        float p=out[0].GetTensorData<float>()[0];
        std::copy_n(out[1].GetTensorData<float>(),256,state.begin());
        std::copy_n(frame+FRAME-64,64,input.begin());
        std::copy_n(frame,FRAME,audio.begin()+used);used+=FRAME;
        speaking=p>=.5f||(active&&p>=.35f);
        if(speaking){active=true;speech+=FRAME;quiet=0;}
        else if(active)quiet+=FRAME;
        if(!active&&used>PREROLL){std::copy(audio.begin()+used-PREROLL,audio.begin()+used,audio.begin());used=PREROLL;}
        if((active&&quiet>=quietSamples)||used>=MAX)return finish();
        return {};
    }
    ~Vad(){std::fill(audio.begin(),audio.end(),0);std::fill(state.begin(),state.end(),0);std::fill(input.begin(),input.end(),0);}
};
std::mutex handlesMutex;std::atomic<jlong> nextHandle{1};
std::unordered_map<jlong,std::shared_ptr<Recognizer>> recognizers;
std::unordered_map<jlong,std::shared_ptr<Vad>> vads;
template<typename T> jlong add(std::unordered_map<jlong,std::shared_ptr<T>>& map,std::shared_ptr<T> item) {
    std::lock_guard<std::mutex> lock(handlesMutex);jlong id=nextHandle++;map[id]=std::move(item);return id;
}
template<typename T> std::shared_ptr<T> get(std::unordered_map<jlong,std::shared_ptr<T>>& map,jlong id) {
    std::lock_guard<std::mutex> lock(handlesMutex);auto p=map.find(id);
    if(p==map.end())throw std::runtime_error("Voice session closed");return p->second;
}
jfloatArray floats(JNIEnv* e,std::vector<float> v) {
    if(v.empty())return nullptr;auto a=e->NewFloatArray(v.size());
    if(a)e->SetFloatArrayRegion(a,0,v.size(),v.data());
    std::fill(v.begin(),v.end(),0);return a;
}
}
#define JNI_FN(name) Java_org_smc_inputmethod_indic_voice_NativeVoice_##name
extern "C" {
JNIEXPORT jlong JNICALL JNI_FN(createRecognizer)(JNIEnv* e,jclass,jstring path,jbyteArray frontend) {
    try {
        if(!path)throw std::invalid_argument("Missing model path");
        const char* c=e->GetStringUTFChars(path,nullptr);if(!c)return 0;
        std::string p(c);e->ReleaseStringUTFChars(path,c);
        return add(recognizers,std::make_shared<Recognizer>(p,bytes(e,frontend)));
    }catch(const std::exception& x){fail(e,x);return 0;}
}
JNIEXPORT jbyteArray JNICALL JNI_FN(recognize)(JNIEnv* e,jclass,jlong id,jfloatArray pcm) {
    try {
        auto r=get(recognizers,id);if(!pcm)throw std::invalid_argument("Missing audio");
        int size=e->GetArrayLength(pcm);if(size<4000||size>160000)throw std::invalid_argument("Invalid audio length");
        std::vector<float> audio(size);e->GetFloatArrayRegion(pcm,0,size,audio.data());
        std::string text;
        try {text=r->recognize(audio);}catch(...){std::fill(audio.begin(),audio.end(),0);throw;}
        std::fill(audio.begin(),audio.end(),0);
        auto out=e->NewByteArray(text.size());if(out)e->SetByteArrayRegion(out,0,text.size(),reinterpret_cast<const jbyte*>(text.data()));return out;
    }catch(const std::exception& x){fail(e,x);return nullptr;}
}
JNIEXPORT void JNICALL JNI_FN(cancel)(JNIEnv*,jclass,jlong id) {
    std::lock_guard<std::mutex> lock(handlesMutex);auto p=recognizers.find(id);if(p!=recognizers.end())p->second->cancelled=true;
}
JNIEXPORT void JNICALL JNI_FN(closeRecognizer)(JNIEnv*,jclass,jlong id) {
    std::shared_ptr<Recognizer> released;
    { std::lock_guard<std::mutex> lock(handlesMutex);auto p=recognizers.find(id);
      if(p!=recognizers.end()){released=std::move(p->second);recognizers.erase(p);} }
    // Session destruction can be expensive; never hold the registry lock while releasing it.
}
JNIEXPORT jdoubleArray JNICALL JNI_FN(timings)(JNIEnv* e,jclass,jlong id) {
    try {auto r=get(recognizers,id);std::lock_guard<std::mutex> lock(r->runMutex);auto a=e->NewDoubleArray(3);if(a)e->SetDoubleArrayRegion(a,0,3,r->timing.data());return a;}
    catch(const std::exception& x){fail(e,x);return nullptr;}
}
JNIEXPORT jlong JNICALL JNI_FN(createVad)(JNIEnv* e,jclass,jbyteArray model,jint quietMs) {
    try {return add(vads,std::make_shared<Vad>(bytes(e,model),quietMs));}catch(const std::exception& x){fail(e,x);return 0;}
}
JNIEXPORT jfloatArray JNICALL JNI_FN(feed)(JNIEnv* e,jclass,jlong id,jfloatArray frame) {
    try {
        auto v=get(vads,id);std::lock_guard<std::mutex> lock(v->mutex);
        if(!frame||e->GetArrayLength(frame)!=512)throw std::invalid_argument("Expected 512 samples");
        std::array<float,512> data{};e->GetFloatArrayRegion(frame,0,512,data.data());
        auto result=v->feed(data.data());std::fill(data.begin(),data.end(),0);return floats(e,std::move(result));
    }catch(const std::exception& x){fail(e,x);return nullptr;}
}
JNIEXPORT jfloatArray JNICALL JNI_FN(feedPcm)(JNIEnv* e,jclass,jlong id,jshortArray frame,jint length) {
    try {
        auto v=get(vads,id);std::lock_guard<std::mutex> lock(v->mutex);
        if(!frame||length<1||length>512||e->GetArrayLength(frame)<length)throw std::invalid_argument("Invalid PCM frame");
        std::array<jshort,512> pcm{};std::array<float,512> data{};
        e->GetShortArrayRegion(frame,0,length,pcm.data());for(int i=0;i<length;i++)data[i]=pcm[i]/32768.f;
        auto result=v->feed(data.data());std::fill(pcm.begin(),pcm.end(),0);std::fill(data.begin(),data.end(),0);return floats(e,std::move(result));
    }catch(const std::exception& x){fail(e,x);return nullptr;}
}
JNIEXPORT jlong JNICALL JNI_FN(meter)(JNIEnv* e,jclass,jlong id) {
    try {auto v=get(vads,id);std::lock_guard<std::mutex> lock(v->mutex);uint32_t bits=0;
        std::memcpy(&bits,&v->level,sizeof(bits));return (static_cast<jlong>(bits)<<32)|(v->speaking?1:0);}
    catch(const std::exception& x){fail(e,x);return 0;}
}
JNIEXPORT jfloatArray JNICALL JNI_FN(preview)(JNIEnv* e,jclass,jlong id) {
    try {auto v=get(vads,id);std::lock_guard<std::mutex> lock(v->mutex);
        return floats(e,v->speech>=1536&&v->used>=4000
            ? std::vector<float>(v->audio.begin(),v->audio.begin()+v->used) : std::vector<float>{});}
    catch(const std::exception& x){fail(e,x);return nullptr;}
}
JNIEXPORT jfloatArray JNICALL JNI_FN(finish)(JNIEnv* e,jclass,jlong id) {
    try {auto v=get(vads,id);std::lock_guard<std::mutex> lock(v->mutex);return floats(e,v->finish());}
    catch(const std::exception& x){fail(e,x);return nullptr;}
}
JNIEXPORT void JNICALL JNI_FN(closeVad)(JNIEnv*,jclass,jlong id) {
    std::shared_ptr<Vad> released;
    { std::lock_guard<std::mutex> lock(handlesMutex);auto p=vads.find(id);
      if(p!=vads.end()){released=std::move(p->second);vads.erase(p);} }
}
}
