# AuraMix AI Music Intelligence — Model Plan

Status: genre classifier prototype and beat/downbeat model are present in Android source. Genre model validation, dataset-rights audit, mood model, and instrument model remain incomplete.

## Product requirements

- On-device inference after a one-time model download; music audio remains on the device.
- Must remain usable on low-memory Android devices (current test target: 3 GB RAM).
- Models are downloaded only on an unmetered connection, verified by pinned SHA-256, and stored in app-private storage.
- Keep the existing DSP and rule-based pipeline as a fallback when a model is unavailable or inference fails.
- Do not overwrite user-corrected genre or mood tags.
- Commercial distribution is a requirement: code, model weights, training data, and any upstream encoder must each have documented compatible rights.

## Model strategy

Prefer one compact, quantized, shared audio encoder with separate task heads over three large independent transformer models. The Android runtime should use ONNX Runtime CPU execution with bounded threads and short audio windows. The current Beat This! model remains a separate beat/downbeat component until a compatible shared encoder is proven.

### Instrument recognition — first training target

OpenMIC-2018 is a promising starting point: it contains 20,000 ten-second excerpts with partially observed multi-instrument labels and is released by Spotify AB under CC BY 4.0. The archive is about 2.6 GB and includes metadata with licenses for each audio recording.

Before training, inspect the per-recording source-license metadata and exclude any recording whose underlying license does not permit commercial use or whose terms are unclear. The dataset-level CC BY 4.0 grant must not be treated as a blanket relicensing of every underlying recording. Train as a multi-label task; unobserved labels must be masked from the loss rather than treated as negatives. Use the official track-level split to avoid leakage.

Initial instrument vocabulary should map supported labels into AuraMix categories (drums, guitar, piano/keyboard, strings, synth/electronic, vocals, bass, brass, woodwind, other). Do not claim a category the trained head does not support.

### Genre recognition

Do not ship MTG/Essentia genre weights trained on MTG-Jamendo without a separate commercial license: published MTG models are non-commercial (CC BY-NC-SA 4.0). MTG-Jamendo audio is sourced from Jamendo Creative Commons tracks, so any custom training must preserve and audit each track's specific license and attribution/derivative conditions. Instead, train a compact classifier only on tracks with verified commercial-compatible licenses. Use artist/track-disjoint evaluation and publish per-class precision/recall, not only overall accuracy.

### Mood recognition

Mood labels are subjective and must not be inferred from BPM alone. GlobalMood is a useful cross-cultural annotation benchmark, but its public page describes song metadata and ratings rather than granting rights to the underlying commercial recordings; do not download or train on those recordings without separate audio rights. DEAM provides audio and annotations described as Creative Commons licensed, but the exact audio license and attribution conditions must be checked in its manual/track metadata before commercial training. The Rights Foundry Collection One is explicitly described as non-commercial academic research/evaluation, so it is not suitable for this product's commercial training path without a separate license. Keep the current DSP mood heuristic as a clearly identified fallback until a suitable training corpus is cleared.

## Mobile deployment gates

1. Data and rights audit complete; keep source dataset, license, attribution, and exclusions in a manifest.
2. Train and evaluate each task with a held-out artist/track split.
3. Export ONNX; verify input names, tensor shapes, sample rate, normalization, and output labels against a reference implementation.
4. Quantize and benchmark model size, peak memory, inference latency, and battery impact on a 3 GB Android device.
5. Add SHA-256-pinned model downloads, unmetered-only installation, progress/status, cancellation, and safe fallback.
6. Integrate predictions without removing user overrides; add tests for low-confidence and missing-model cases.
7. Validate with a representative local music library before public release.

## Licensing research references

- OpenMIC-2018: https://zenodo.org/records/1432913 — dataset-level CC BY 4.0; archive contains per-recording license metadata. Attribution and underlying recording rights require review.
- MTG-Jamendo: https://mtg.github.io/mtg-jamendo-dataset/ — 55,000+ tracks with uploader-provided tags; audit audio licenses individually.
- GlobalMood: https://cms.mus.cam.ac.uk/datasets/globalmood/ — cross-cultural mood ratings; public metadata is not an audio redistribution license.
- DEAM: https://cvml.unige.ch/databases/DEAM/ — audio and annotations described as Creative Commons licensed; verify precise terms in the dataset manual before use.
- Rights Foundry Collection One: https://huggingface.co/datasets/The-Rights-Foundry/TRF-Collection-One — stated use is non-commercial academic research/evaluation; not cleared for AuraMix commercial training without a separate agreement.
- Essentia/MTG model catalogue: https://essentia.upf.edu/models.html — check each model's license; non-commercial weights are not suitable for a commercial build without a separate license.

A model card's license label alone is not enough: confirm the upstream encoder, weights, training data, conversion/export code, and redistribution rights independently.

## Current implementation status

- Beat/downbeat neural model: integrated in Android source; an APK build passed; device accuracy and performance are not yet validated.
- Genre neural model: a 12-class ONNX prototype is integrated; it is not yet validated for production accuracy, artist-disjoint generalization, feature parity, or complete commercial data rights.
- Mood neural model: not implemented; current mood output remains DSP/rule-based.
- Instrument neural model: OpenMIC-based inference is present in Android source, but device accuracy, dataset-level rights, and model redistribution rights must be verified before release.
- Genre metadata/rule fallbacks remain active when the genre model is unavailable or below its confidence threshold.

## Work required before model training

The repository currently does not contain the training audio, cleared per-track license manifest, or a trained classifier checkpoint. Training and validating real weights also requires a suitable compute environment. Do not create placeholder weights or label a heuristic as trained AI. The next implementation task is a reproducible training pipeline that consumes a rights-audited dataset manifest, produces evaluation reports and ONNX exports, and records exact source/model hashes.
