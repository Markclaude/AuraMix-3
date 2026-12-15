package com.example.data.analysis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Compact 45-value frontend for the trained AuraMix genre model.
 *
 * Feature order matches the training notebook:
 * 20 MFCC means, 12 chroma means, 7 spectral-contrast means,
 * tempo, RMS, centroid, bandwidth, rolloff and zero-crossing rate.
 *
 * The implementation targets Librosa 0.11 defaults at 22.05 kHz / 2048 FFT /
 * 512 hop. Chroma tuning and tempo estimation remain approximations on-device.
 */
internal object GenreFeatureExtractor {
  private const val SAMPLE_RATE = 22_050
  private const val FFT_SIZE = 2_048
  private const val HOP_SIZE = 512
  private const val HALF_BINS = FFT_SIZE / 2 + 1
  private const val MEL_BANDS = 128
  private const val MFCC_COUNT = 20
  private const val EPSILON = 1e-10f

  private val window = FloatArray(FFT_SIZE) { i ->
    (0.5 - 0.5 * cos(2.0 * PI * i / FFT_SIZE)).toFloat()
  }
  private data class SparseMelFilter(val startBin: Int, val weights: FloatArray)
  private val melFilters = buildMelFilters()
  private val contrastEdges = intArrayOf(
    0,
    frequencyToBin(200.0),
    frequencyToBin(400.0),
    frequencyToBin(800.0),
    frequencyToBin(1600.0),
    frequencyToBin(3200.0),
    frequencyToBin(6400.0),
    HALF_BINS,
  )
  private val binPitchClassLower = IntArray(HALF_BINS) { bin ->
    if (bin == 0) -1 else {
      val frequency = bin.toDouble() * SAMPLE_RATE / FFT_SIZE
      if (frequency < 27.5 || frequency > SAMPLE_RATE / 2.0) -1
      else {
        val midi = 69.0 + 12.0 * (ln(frequency / 440.0) / ln(2.0))
        val pitch = midi - 12.0 * kotlin.math.floor(midi / 12.0)
        (kotlin.math.floor(pitch).toInt() % 12 + 12) % 12
      }
    }
  }
  private val binPitchClassUpper = IntArray(HALF_BINS) { bin ->
    if (binPitchClassLower[bin] < 0) -1 else (binPitchClassLower[bin] + 1) % 12
  }
  private val binPitchFraction = FloatArray(HALF_BINS) { bin ->
    if (binPitchClassLower[bin] < 0) 0f else {
      val frequency = bin.toDouble() * SAMPLE_RATE / FFT_SIZE
      val midi = 69.0 + 12.0 * (ln(frequency / 440.0) / ln(2.0))
      val pitch = midi - 12.0 * kotlin.math.floor(midi / 12.0)
      (pitch - kotlin.math.floor(pitch)).toFloat()
    }
  }

  fun extract(audio: FloatArray): FloatArray? {
    if (audio.size < SAMPLE_RATE * 3) return null
    val frameCount = 1 + audio.size / HOP_SIZE
    val real = FloatArray(FFT_SIZE)
    val imag = FloatArray(FFT_SIZE)
    val magnitude = FloatArray(HALF_BINS)
    val power = FloatArray(HALF_BINS)
    val previousLogMagnitude = FloatArray(HALF_BINS)
    val mfccSums = DoubleArray(MFCC_COUNT)
    // Librosa power_to_db applies top_db=80 over the full mel spectrogram.
    val melDbFrames = Array(frameCount) { FloatArray(MEL_BANDS) }
    var maxMelDb = -Float.MAX_VALUE
    val chromaSums = DoubleArray(12)
    val contrastSums = DoubleArray(7)
    val onsetFlux = ArrayList<Float>(frameCount)

    var rmsSum = 0.0
    var centroidSum = 0.0
    var bandwidthSum = 0.0
    var rolloffSum = 0.0
    var zcrSum = 0.0

    val frame = FloatArray(FFT_SIZE)
    val melPower = FloatArray(MEL_BANDS)
    val chroma = FloatArray(12)
    val contrastValues = FloatArray(HALF_BINS)

    for (frameIndex in 0 until frameCount) {
      val frameStart = frameIndex * HOP_SIZE - FFT_SIZE / 2
      var squareSum = 0.0
      var crossings = 0
      var previousSign = 0
      for (i in 0 until FFT_SIZE) {
        val sourceIndex = frameStart + i
        val sample = if (sourceIndex in audio.indices) audio[sourceIndex].takeIf { it.isFinite() } ?: 0f else 0f
        frame[i] = sample
        squareSum += sample.toDouble() * sample
        val sign = if (sample >= 0f) 1 else -1
        if (i > 0 && sign != previousSign) crossings++
        previousSign = sign
      }
      rmsSum += sqrt(squareSum / FFT_SIZE)
      zcrSum += crossings.toDouble() / (FFT_SIZE - 1)

      for (i in 0 until FFT_SIZE) {
        real[i] = frame[i] * window[i]
        imag[i] = 0f
      }
      fft(real, imag)

      var magnitudeSum = 0.0
      var weightedFrequency = 0.0
      var cumulativeMagnitude = 0.0
      var rolloffFrequency = 0.0
      for (bin in 0 until HALF_BINS) {
        val re = real[bin]
        val im = imag[bin]
        val mag = sqrt(re * re + im * im)
        magnitude[bin] = mag
        power[bin] = mag * mag
        magnitudeSum += mag
        val frequency = bin.toDouble() * SAMPLE_RATE / FFT_SIZE
        weightedFrequency += frequency * mag
        if (magnitudeSum > 0.0) {
          // Rolloff is calculated after the total is known below.
        }
      }
      val centroid = if (magnitudeSum > 1e-12) weightedFrequency / magnitudeSum else 0.0
      centroidSum += centroid

      var bandwidthNumerator = 0.0
      if (magnitudeSum > 1e-12) {
        for (bin in 0 until HALF_BINS) {
          val delta = bin.toDouble() * SAMPLE_RATE / FFT_SIZE - centroid
          bandwidthNumerator += delta * delta * magnitude[bin]
        }
      }
      bandwidthSum += if (magnitudeSum > 1e-12) sqrt(bandwidthNumerator / magnitudeSum) else 0.0

      val rolloffTarget = magnitudeSum * 0.85
      cumulativeMagnitude = 0.0
      for (bin in 0 until HALF_BINS) {
        cumulativeMagnitude += magnitude[bin]
        if (cumulativeMagnitude >= rolloffTarget) {
          rolloffFrequency = bin.toDouble() * SAMPLE_RATE / FFT_SIZE
          break
        }
      }
      rolloffSum += rolloffFrequency

      // Librosa-style onset-strength proxy for the tempo feature.
      var flux = 0f
      for (bin in 1 until HALF_BINS) {
        val current = ln(magnitude[bin] + 1e-6f)
        val diff = current - previousLogMagnitude[bin]
        if (frameIndex > 0 && diff > 0f) flux += diff
        previousLogMagnitude[bin] = current
      }
      onsetFlux.add(flux)

      // 128-band Slaney mel power -> dB. Librosa's default power_to_db
      // uses ref=1.0, amin=1e-10 and top_db=80 (global spectrogram floor).
      for (band in 0 until MEL_BANDS) {
        var sum = 0f
        val filter = melFilters[band]
        for (offset in filter.weights.indices) {
          sum += power[filter.startBin + offset] * filter.weights[offset]
        }
        val db = (10.0 * log10(max(sum, EPSILON).toDouble())).toFloat()
        melDbFrames[frameIndex][band] = db
        if (db > maxMelDb) maxMelDb = db
      }

      // Chroma STFT: pitch-class accumulation followed by per-frame infinity norm.
      chroma.fill(0f)
      for (bin in 1 until HALF_BINS) {
        val lower = binPitchClassLower[bin]
        if (lower >= 0) {
          val upper = binPitchClassUpper[bin]
          val fraction = binPitchFraction[bin]
          chroma[lower] += power[bin] * (1f - fraction)
          chroma[upper] += power[bin] * fraction
        }
      }
      var chromaMax = 0f
      for (value in chroma) if (value > chromaMax) chromaMax = value
      if (chromaMax > EPSILON) {
        for (pc in 0 until 12) chromaSums[pc] += chroma[pc] / chromaMax
      }

      // Spectral contrast: high-vs-low average magnitude in seven octave bands.
      for (band in 0 until 7) {
        val from = contrastEdges[band].coerceIn(0, HALF_BINS - 1)
        val until = contrastEdges[band + 1].coerceIn(from + 1, HALF_BINS)
        val count = until - from
        magnitude.copyInto(contrastValues, destinationOffset = 0, startIndex = from, endIndex = until)
        contrastValues.sort(0, count)
        val tail = max(1, (count * 0.02).roundToInt())
        var lowMean = 0.0
        var highMean = 0.0
        for (i in 0 until tail) {
          lowMean += contrastValues[i]
          highMean += contrastValues[count - 1 - i]
        }
        // Librosa spectral_contrast takes the mean peak/valley magnitude first,
        // then converts each mean to dB (not the mean of per-bin dB values).
        val lowDb = 20.0 * log10(max(lowMean / tail, 1e-10).toDouble())
        val highDb = 20.0 * log10(max(highMean / tail, 1e-10).toDouble())
        contrastSums[band] += highDb - lowDb
      }
    }

    // Apply Librosa's default top_db=80 clipping after seeing the full
    // 30-second spectrogram, then perform orthonormal DCT-II per frame.
    val melDbFloor = maxMelDb - 80f
    for (frameIndex in 0 until frameCount) {
      for (band in 0 until MEL_BANDS) {
        melPower[band] = max(melDbFrames[frameIndex][band], melDbFloor)
      }
      for (coefficient in 0 until MFCC_COUNT) {
        var sum = 0.0
        for (band in 0 until MEL_BANDS) {
          sum += melPower[band] * cos(PI / MEL_BANDS * (band + 0.5) * coefficient)
        }
        val scale = if (coefficient == 0) sqrt(1.0 / MEL_BANDS) else sqrt(2.0 / MEL_BANDS)
        mfccSums[coefficient] += sum * scale
      }
    }

    val tempo = DspFeatureExtractor.estimateBpm(listOf(onsetFlux)).first
    val invFrames = 1.0 / frameCount
    val result = FloatArray(45)
    var index = 0
    for (i in mfccSums.indices) result[index++] = (mfccSums[i] * invFrames).toFloat()
    for (i in chromaSums.indices) result[index++] = (chromaSums[i] * invFrames).toFloat()
    for (i in contrastSums.indices) result[index++] = (contrastSums[i] * invFrames).toFloat()
    result[index++] = tempo
    result[index++] = (rmsSum * invFrames).toFloat()
    result[index++] = (centroidSum * invFrames).toFloat()
    result[index++] = (bandwidthSum * invFrames).toFloat()
    result[index++] = (rolloffSum * invFrames).toFloat()
    result[index] = (zcrSum * invFrames).toFloat()
    return result.takeIf { it.size == 45 && it.all(Float::isFinite) }
  }

  private fun frequencyToBin(frequency: Double): Int =
    (frequency * FFT_SIZE / SAMPLE_RATE).roundToInt()

  private fun buildMelFilters(): Array<SparseMelFilter> {
    val minMel = hzToSlaneyMel(0.0)
    val maxMel = hzToSlaneyMel(SAMPLE_RATE / 2.0)
    val points = DoubleArray(MEL_BANDS + 2) { i ->
      slaneyMelToHz(minMel + (maxMel - minMel) * i / (MEL_BANDS + 1))
    }
    return Array(MEL_BANDS) { band ->
      val left = points[band]
      val center = points[band + 1]
      val right = points[band + 2]
      val norm = 2.0 / (right - left)
      val full = FloatArray(HALF_BINS) { bin ->
        val frequency = bin.toDouble() * SAMPLE_RATE / FFT_SIZE
        val lower = (frequency - left) / (center - left)
        val upper = (right - frequency) / (right - center)
        (max(0.0, min(lower, upper)) * norm).toFloat()
      }
      val first = full.indexOfFirst { it > 0f }.coerceAtLeast(0)
      val last = full.indexOfLast { it > 0f }.coerceAtLeast(first)
      SparseMelFilter(first, full.copyOfRange(first, last + 1))
    }
  }

  private fun hzToSlaneyMel(hz: Double): Double {
    val fSp = 200.0 / 3.0
    return if (hz < 1000.0) hz / fSp
    else 15.0 + ln(hz / 1000.0) / (ln(6.4) / 27.0)
  }

  private fun slaneyMelToHz(mel: Double): Double {
    val fSp = 200.0 / 3.0
    return if (mel < 15.0) mel * fSp
    else 1000.0 * exp((ln(6.4) / 27.0) * (mel - 15.0))
  }

  private fun fft(real: FloatArray, imag: FloatArray) {
    var j = 0
    for (i in 1 until FFT_SIZE) {
      var bit = FFT_SIZE shr 1
      while ((j and bit) != 0) {
        j = j xor bit
        bit = bit shr 1
      }
      j = j xor bit
      if (i < j) {
        val tr = real[i]; real[i] = real[j]; real[j] = tr
        val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
      }
    }
    var length = 2
    while (length <= FFT_SIZE) {
      val angle = -2.0 * PI / length
      val stepReal = cos(angle)
      val stepImag = sin(angle)
      val half = length / 2
      var start = 0
      while (start < FFT_SIZE) {
        var wr = 1.0
        var wi = 0.0
        for (k in 0 until half) {
          val even = start + k
          val odd = even + half
          val oddReal = real[odd] * wr - imag[odd] * wi
          val oddImag = real[odd] * wi + imag[odd] * wr
          val evenReal = real[even]
          val evenImag = imag[even]
          real[even] = (evenReal + oddReal).toFloat()
          imag[even] = (evenImag + oddImag).toFloat()
          real[odd] = (evenReal - oddReal).toFloat()
          imag[odd] = (evenImag - oddImag).toFloat()
          val nextWr = wr * stepReal - wi * stepImag
          wi = wr * stepImag + wi * stepReal
          wr = nextWr
        }
        start += length
      }
      length = length shl 1
    }
  }
}
