# AuraMix AI Music Intelligence — Model Plan

Status: implementation planning started; no genre, mood, or instrument neural weights are shipped yet.

## Product requirements

- On-device inference after a one-time model download; music audio remains on the device.
- Must remain usable on low-memory Android devices (current test target: 3 GB RAM).
- Models are downloaded only on an unmetered connection, verified by pinned SHA-256, and stored in app-private storage.
- Keep the existing DSP and rule-based pipeline as a fallback when a model is unavailable or inference fails.
- Do not overwrite user-corrected genre or mood tags.
- Commercial distribution is a requirement: code, model weights, training data, and any upstream encoder must each have a documented compatible license.

## Model strategy

Prefer one compact, quantized, shared audio encoder with separate task heads over three large independent transformer models. The Android runtime should use ONNX Runtime CPU execution with bounded threads and short audio windows.

### Instrument recognition — first training target

OpenMIC-2018 is a promising starting point: it contains 20,000 ten-second excerpts with partially observed multi-instrument labels and is published under CC BY 4.0. Its release is approximately 2.6 GB. The dataset also includes per-recording metadata and aggregated labels.

Before training, inspect the per-recording source-license metadata and exclude any recording whose underlying license does not permit commercial use or whose terms are unclear. Train as a multi-label task; unobserved labels must be masked from the loss rather than treated as negatives. Use the official track-level split to avoid leakage.

Initial instrument vocabulary should map the model's detailed labels into AuraMix's existing categories (drums, guitar, piano/keyboard, strings, synth/electronic, vocals, bass, brass, woodwind, other). Do not claim a category the trained head does not support.

### Genre recognition

Do not ship MTG/Essentia genre weights trained on MTG-Jamendo without a separate commercial license: the published MTG models are CC BY-NC-SA 4.0. Instead, train a compact classifier on a dataset with verified commercial-compatible per-track licenses. Use artist/track-disjoint evaluation and publish per-class precision/recall, not only overall accuracy.

### Mood recognition

Mood labels are subjective and must not be inferred from BPM alone. Build a multi-label head using a documented, commercially usable annotated dataset, or obtain explicit commercial permission for a suitable dataset. Keep the current DSP mood heuristic as a clearly identified fallback until the trained head is validated.

## Mobile deployment gates

1. Data and rights audit complete; keep source dataset, license, attribution, and exclusions in a manifest.
2. Train and evaluate each task with a held-out artist/track split.
3. Export ONNX; verify input names, tensor shapes, sample rate, normalization, and output labels against a reference implementation.
4. Quantize and benchmark model size, peak memory, inference latency, and battery impact on a 3 GB Android device.
5. Add SHA-256-pinned model downloads, unmetered-only installation, progress/status, cancellation, and safe fallback.
6. Integrate predictions without removing user overrides; add tests for low-confidence and missing-model cases.
7. Validate with a representative local music library before public release.

## Licensing notes

- OpenMIC-2018 dataset record: https://zenodo.org/records/1432913 — CC BY 4.0 dataset release. Attribution is required; underlying recording rights and per-track metadata still need review before selecting training audio.
- Essentia/MTG model catalogue: https://essentia.upf.edu/models.html — MTG-created models are published under CC BY-NC-SA 4.0, with proprietary licensing available on request. Not suitable for a commercial build without a separate license.
- A model card's license label alone is not enough: confirm the upstream encoder, weights, training data, conversion/export code, and redistribution rights independently.

## Current implementation status

- Beat/downbeat neural model: integrated in the Android source; build passes; device accuracy and performance are not yet validated.
- Genre neural model: not implemented.
- Mood neural model: not implemented.
- Instrument neural model: not implemented.
- Existing genre/mood and segment-instrument outputs remain DSP/heuristic or metadata based until the corresponding trained models pass the gates above.
