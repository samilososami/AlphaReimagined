#include "thought.h"
#include <onnxruntime/onnxruntime_c_api.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

struct OrtThought { OrtSession *s; char *names[2][8]; size_t count[2]; };
static const OrtApi *api; static OrtEnv *env;
static int bad(OrtStatus *s) { if (!s) return 0; fprintf(stderr, "onnx: %s\n", api->GetErrorMessage(s)); api->ReleaseStatus(s); return 1; }

OrtThought *thought_open(const char *path, int threads) {
    if (!api) { api = OrtGetApiBase()->GetApi(ORT_API_VERSION); if (!api) return NULL; if (bad(api->CreateEnv(ORT_LOGGING_LEVEL_ERROR, "alpha", &env))) return NULL; bad(api->DisableTelemetryEvents(env)); }
    OrtSessionOptions *o = NULL; if (bad(api->CreateSessionOptions(&o))) return NULL;
    bad(api->SetIntraOpNumThreads(o, threads)); bad(api->AddSessionConfigEntry(o, "session.intra_op.allow_spinning", "0"));
    OrtThought *t = calloc(1, sizeof *t); int ko = bad(api->CreateSession(env, path, o, &t->s)); api->ReleaseSessionOptions(o);
    if (ko) { free(t); return NULL; }
    OrtAllocator *a; bad(api->GetAllocatorWithDefaultOptions(&a)); bad(api->SessionGetInputCount(t->s, &t->count[0])); bad(api->SessionGetOutputCount(t->s, &t->count[1]));
    for (int k = 0; k < 2; k++) { if (t->count[k] > 8) t->count[k] = 8; for (size_t i = 0; i < t->count[k]; i++) bad(k ? api->SessionGetOutputName(t->s, i, a, &t->names[k][i]) : api->SessionGetInputName(t->s, i, a, &t->names[k][i])); }
    return t;
}
size_t thought_count(OrtThought *t, int k) { return t->count[k]; }
const char *thought_name(OrtThought *t, int k, size_t i) { return t->names[k][i]; }

float *thought_run(OrtThought *t, const char *in, float *data, size_t count, const int64_t *shape, size_t rank, const char *out, size_t *n) {
    OrtMemoryInfo *m = NULL; OrtValue *x = NULL, *y = NULL; OrtTensorTypeAndShapeInfo *i = NULL; float *r = NULL, *p = NULL; *n = 0;
    if (!bad(api->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &m)) && !bad(api->CreateTensorWithDataAsOrtValue(m, data, count * 4, shape, rank, ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &x))
        && !bad(api->Run(t->s, NULL, &in, (const OrtValue *const *)&x, 1, &out, 1, &y)) && !bad(api->GetTensorTypeAndShape(y, &i)) && !bad(api->GetTensorShapeElementCount(i, n)) && !bad(api->GetTensorMutableData(y, (void **)&p))) { r = malloc(*n * 4); memcpy(r, p, *n * 4); }
    if (i) api->ReleaseTensorTypeAndShapeInfo(i); if (y) api->ReleaseValue(y); if (x) api->ReleaseValue(x); if (m) api->ReleaseMemoryInfo(m); return r;
}
void thought_close(OrtThought *t) { api->ReleaseSession(t->s); free(t); }
