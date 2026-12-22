// Who speaks when: NVIDIA Nemotron 3 Diarization (ONNX export of sherpa-onnx) on the libonnxruntime.so the app already ships.
// The windowing and the speaker memory are sherpa-onnx's own file (nemotron-diarization.cc, commit e7160abf, Apache-2.0), copied unchanged;
// the session call follows its nemotron-diarization-model.cc. Drop this library once a sherpa-onnx release has it with a Kotlin API.
#include <jni.h>
#include <array>
#include <cstdio>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#include "onnxruntime_cxx_api.h"
#include "sherpa-onnx/csrc/nemotron-diarization.h"

namespace diar = sherpa_onnx::nemotron_diarization;

namespace {
constexpr const char* kIn[] = {"frontend/preemphasized", "chunk_mel_length", "context_embeds", "context_length"};
constexpr const char* kOut[] = {"logits", "embeds", "silence"};

const float* checked(const Ort::Value& v, const std::vector<int64_t>& shape) {
  auto info = v.GetTensorTypeAndShapeInfo();
  if (info.GetElementType() != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT || info.GetShape() != shape) throw std::runtime_error("unexpected output of the speaker model");
  return v.GetTensorData<float>();
}

class Diarizer : public diar::StreamingDiarizer {
 public:
  Diarizer(const char* model, int threads) : StreamingDiarizer(diar::kLongProfile), cache_(diar::kLongProfile) {
    Ort::SessionOptions o;
    o.SetIntraOpNumThreads(threads);
    o.SetGraphOptimizationLevel(ORT_ENABLE_ALL);
    session_ = Ort::Session(env_, model, o);
    Ort::AllocatorWithDefaultOptions a;
    auto meta = session_.GetModelMetadata();
    auto type = meta.LookupCustomMetadataMapAllocated("model_type", a);
    if (!type || std::string(type.get()) != "nemotron_3_diarization") throw std::runtime_error("not a Nemotron 3 diarization model");
  }

 private:
  void RunChunk(const diar::Chunk& c, std::vector<float> window, std::vector<uint8_t>* out) override {
    auto mem = Ort::MemoryInfo::CreateCpu(OrtArenaAllocator, OrtMemTypeDefault);
    int64_t length = c.valid, context = cache_.Size();
    const int64_t audio[] = {1, static_cast<int64_t>(window.size())}, ctx[] = {1, context, diar::kHidden};
    float none = 0;
    std::array<Ort::Value, 4> in = {
        Ort::Value::CreateTensor<float>(mem, window.data(), window.size(), audio, 2), Ort::Value::CreateTensor<int64_t>(mem, &length, 1, nullptr, 0),
        Ort::Value::CreateTensor<float>(mem, context ? cache_.Data() : &none, context * diar::kHidden, ctx, 3), Ort::Value::CreateTensor<int64_t>(mem, &context, 1, nullptr, 0)};
    auto res = session_.Run({}, kIn, in.data(), in.size(), kOut, 3);
    const int64_t rows = context + (c.frames + diar::kFactor - 1) / diar::kFactor;
    const float* logits = checked(res[0], {1, rows * diar::kFactor, diar::kSpeakers});
    const float* embeds = checked(res[1], {1, rows, diar::kHidden});
    const float* silence = checked(res[2], {diar::kHidden});
    const float* now = logits + context * diar::kFactor * diar::kSpeakers;
    for (int32_t f = 0; f < c.commit; ++f) out->push_back(diar::ActivityMask(now + f * diar::kSpeakers));
    if (c.update_cache) cache_.Update(embeds, logits, silence);
  }

  Ort::Env env_{ORT_LOGGING_LEVEL_ERROR, "talkto"};
  Ort::Session session_{nullptr};
  diar::SpeakerCache cache_;
};
}  // namespace

// Turns as [start, end, speaker, ...] in seconds. Reads 16-bit mono 16 kHz samples from the file at [offset]; null when the listener stopped it.
extern "C" JNIEXPORT jfloatArray JNICALL Java_app_talkto_speech_SpeakerTurns_run(
    JNIEnv* env, jobject, jstring jmodel, jstring jpcm, jlong offset, jint threads, jfloat minOn, jfloat minOff, jobject progress) {
  auto text = [env](jstring s) { const char* c = env->GetStringUTFChars(s, nullptr); std::string r(c); env->ReleaseStringUTFChars(s, c); return r; };
  const std::string model = text(jmodel), pcm = text(jpcm);
  std::unique_ptr<FILE, int (*)(FILE*)> file(fopen(pcm.c_str(), "rb"), fclose);
  try {
    if (!file || fseeko(file.get(), offset, SEEK_SET) != 0) throw std::runtime_error("the recording could not be read");
    jmethodID step = env->GetMethodID(env->GetObjectClass(progress), "step", "(J)Z");
    Diarizer d(model.c_str(), threads);
    diar::Segments segments;
    std::vector<int16_t> raw(diar::kSampleRate * 10);
    std::vector<float> samples(raw.size());
    int64_t total = 0;
    for (bool more = true; more;) {
      const size_t n = fread(raw.data(), 2, raw.size(), file.get());
      for (size_t i = 0; i < n; ++i) samples[i] = raw[i] / 32768.0f;
      d.AcceptWaveform(samples.data(), static_cast<int32_t>(n));
      total += n;
      more = n == raw.size();
      if (!more) d.InputFinished();
      while (d.IsReady()) segments.Accept(d.Decode());
      if (!env->CallBooleanMethod(progress, step, static_cast<jlong>(total)) || env->ExceptionCheck()) return nullptr;
    }
    std::vector<float> flat;
    for (const auto& s : segments.Finish(static_cast<int32_t>(total), minOn, minOff).segments) { flat.push_back(s.start); flat.push_back(s.end); flat.push_back(static_cast<float>(s.speaker)); }
    jfloatArray out = env->NewFloatArray(static_cast<jsize>(flat.size()));
    if (out) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(flat.size()), flat.data());
    return out;
  } catch (const std::exception& e) {
    if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), e.what());
    return nullptr;
  }
}
