// SPDX-License-Identifier: Apache-2.0
// Moonshine 0.1.6 imports these two C functions at VERS_1.23.2. Bind their
// implementations to the shared 1.24.1 runtime at link time. Moonshine still
// negotiates its own OrtApi version via OrtGetApiBase.
#include "onnxruntime_c_api.h"
#include "cpu_provider_factory.h"

extern __typeof__(OrtGetApiBase) shared_api_base;
extern __typeof__(OrtSessionOptionsAppendExecutionProvider_CPU) shared_cpu;
__asm__(".symver shared_api_base, OrtGetApiBase@VERS_1.24.1");
__asm__(".symver shared_cpu, OrtSessionOptionsAppendExecutionProvider_CPU@VERS_1.24.1");

const OrtApiBase* OrtGetApiBase(void) {
    return shared_api_base();
}

OrtStatus* OrtSessionOptionsAppendExecutionProvider_CPU(OrtSessionOptions* options, int arena) {
    return shared_cpu(options, arena);
}
