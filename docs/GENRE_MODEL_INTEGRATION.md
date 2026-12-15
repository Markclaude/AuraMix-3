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

1. A confident trained ONNX prediction takes precedence over file metadata.
2. If the model is unavailable or below the confidence threshold, normalized file metadata is used.
3. If metadata is unavailable, the existing acoustic heuristic is used.

Mood tagging remains separate and unchanged. Automatic tag writes continue through the existing DAO method that preserves user corrections.

## Runtime constraints and validation

Genre inference uses the first 30 seconds of the already-decoded start segment (the decoder may collect up to 60 seconds), mono 22.05 kHz audio, and one ONNX intra-op thread. It does not require a network connection.

Training features were extracted from the first 30 seconds using `librosa.load(..., sr=22050, mono=True, duration=30)` and Librosa 0.11 defaults. Android now uses the same clip duration, MFCC `top_db=80` clipping and 0.85 spectral rolloff default. Chroma tuning and tempo estimation remain approximations and must be validated against Python reference vectors before claiming numerical equivalence. Inference success, confidence and failures are written to Logcat under `AuraMixGenre`.
