# AuraMix offline AI model notices

## Beat This! small0

AuraMix's first downloadable neural audio model is Beat This! small0, a beat/downbeat tracker by Francesco Foscarin, Jan Schlüter and Gerhard Widmer (Institute of Computational Perception, JKU Linz, Austria). The accompanying log-mel frontend is a fixed signal-processing model component.

- Upstream project: https://github.com/CPJKU/beat_this
- ONNX conversion and pinned model files: https://huggingface.co/nilsbc/beat-this-onnx
- Paper: “Beat This! Accurate Beat Tracking Without DBN Postprocessing,” ISMIR 2024.
- Model code and published weights: MIT License.
- Files are downloaded on demand to app-private storage and verified against pinned SHA-256 hashes.

### MIT License

Copyright (c) 2024 Institute of Computational Perception, JKU Linz, Austria

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

The upstream authors note that some training audio had copyright or restricted Creative Commons terms. The MIT license covers the released code and weights; AuraMix must continue evaluating the implications of the training-data provenance before commercial release.
