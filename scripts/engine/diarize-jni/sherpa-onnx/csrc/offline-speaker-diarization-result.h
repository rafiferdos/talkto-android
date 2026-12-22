// The two result types nemotron-diarization.cc needs, without the rest of sherpa-onnx (same names and calls as the original header).
#pragma once
#include <cstdint>
#include <vector>
namespace sherpa_onnx {
struct OfflineSpeakerDiarizationSegment { float start, end; int32_t speaker; };
struct OfflineSpeakerDiarizationResult {
  std::vector<OfflineSpeakerDiarizationSegment> segments;
  void Add(const OfflineSpeakerDiarizationSegment& s) { segments.push_back(s); }
};
}  // namespace sherpa_onnx
