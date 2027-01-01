#pragma once
#include <stddef.h>
#include <stdint.h>

// ONNX Runtime, con las cuatro cosas que usa la app.
typedef struct OrtThought OrtThought;
OrtThought *_Nullable thought_open(const char *_Nonnull path, int threads);
size_t thought_count(OrtThought *_Nonnull t, int outputs);
const char *_Nonnull thought_name(OrtThought *_Nonnull t, int outputs, size_t i);
/// Lo que contesta el modelo, [n] números que hay que liberar con free. NULL si falla.
float *_Nullable thought_run(OrtThought *_Nonnull t, const char *_Nonnull in, float *_Nonnull data, size_t count, const int64_t *_Nonnull shape, size_t rank, const char *_Nonnull out, size_t *_Nonnull n);
void thought_close(OrtThought *_Nonnull t);
