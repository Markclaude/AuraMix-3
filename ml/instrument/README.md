AuraMix instrument model training

This pipeline trains a compact multi-label CNN from OpenMIC-2018 audio and exports ONNX. It does not download audio automatically and does not claim a model exists until training produces a validated ONNX file.

Dataset and rights gate

Download OpenMIC-2018 from https://zenodo.org/records/1432913 and extract it. The archive includes 20,000 ten-second excerpts, partial instrument annotations, per-recording metadata with license information, and official train/test partitions.

The script fails closed and only accepts per-track CC0 and CC BY 2.0/3.0/4.0 licenses. It excludes non-commercial, no-derivatives, share-alike, unknown, and unrecognized license strings. The dataset's top-level CC BY 4.0 statement is not treated as a blanket license for every underlying recording. Review the generated rights report before commercial distribution.

Environment (Python 3.11 recommended):

    python -m venv .venv
    source .venv/bin/activate
    pip install -r ml/instrument/requirements.txt

Train:

    python ml/instrument/train_openmic.py --data /path/to/openmic-2018 --out artifacts/instrument --epochs 18 --batch-size 24

The first run decodes eligible audio and caches log-mel features. Expect substantial disk use and a long CPU run. A CUDA-capable machine is recommended; Android is an inference target, not a training target.

Outputs: rights_and_split_report.json (license counts and split checks), instrument_best.pt, instrument_multilabel.onnx, and training_report.json with metrics and SHA-256 hashes. The loss masks unobserved labels; missing annotations are not treated as negatives. The script uses official partitions and aborts if a source track crosses the split.

Android deployment contract: the ONNX model consumes normalized log-mel features, not raw PCM. Android must reproduce this frontend exactly: mono 22,050 Hz, 10 seconds, 2,048-point FFT, 512 hop, 96 mel bins, 30–11,025 Hz, power mel, dB relative to clip maximum, then clip((dB + 80) / 80, 0, 1). Do not wire the model into the app until Android-vs-Python feature parity tests pass.

This is a training implementation, not a trained model. No weights are committed. The next step is to run it on a suitable machine, inspect rights and metrics, then implement and test the matching Android frontend and installer.
