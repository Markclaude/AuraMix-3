# AuraMix genre model integration

The trained 12-class genre classifier is loaded from:

- `app/src/main/assets/genre_final_v1_standalone.onnx`
- `app/src/main/assets/genre_feature_stats.json`

The Android frontend emits 45 values in the training order:

1. 20 mean MFCC coefficients
2. 12 mean chroma values
3. 7 mean spectral-contrast values
4. Tempo
5. Mean RMS
6. Mean spectral centroid
7. Mean spectral bandwidth
8. Mean spectral rolloff
9. Mean zero-crossing rate

Values are standardized with the committed feature means and standard deviations before ONNX inference.

## Tag priority

1. A usable file-metadata genre takes precedence.
2. If metadata is unavailable, AuraMix attempts the ONNX genre prediction.
3. If the model or feature frontend cannot produce a confident result, the existing acoustic heuristic remains the fallback.

Mood tagging remains separate and unchanged. Automatic tag writes continue through the existing DAO method that preserves user corrections.

## Runtime constraints and validation

Genre inference uses the already-decoded start segment (up to the decoder's 60-second start window), mono 22.05 kHz audio, and one ONNX intra-op thread. It does not require a network connection.

The Android frontend follows the training feature order and Librosa defaults, but chroma tuning and tempo are approximate implementations. Validate predictions against representative local music before treating the output as equivalent to the Python training pipeline. The existing heuristic is retained as a fallback.
