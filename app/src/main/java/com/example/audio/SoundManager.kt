package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.HapticFeedbackConstants
import android.view.View
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class SoundEvent {
  PICKUP,
  TICK,
  COMMIT,
  PAR_CHIME,
  UNDO,
  BLOCKED,
  VICTORY,
}

interface SoundPlayer {
  fun play(event: SoundEvent)

  fun setEnabled(enabled: Boolean)

  fun release()
}

/**
 * Lightweight procedural PCM synthesizer backed by [AudioTrack.MODE_STATIC].
 *
 * All 7 tactile sound buffers combined occupy ~37 KB of native heap memory (well below the 100 KB
 * budget) with zero external audio assets.
 */
class SoundManager : SoundPlayer {
  private val sampleRate = 22_050
  private val tracks = HashMap<SoundEvent, AudioTrack>(SoundEvent.entries.size)
  private val audioExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
  @Volatile private var enabled: Boolean = true
  @Volatile private var initialized: Boolean = false
  @Volatile private var released: Boolean = false
  @Volatile var totalAllocatedBytes: Int = 0
    private set

  override fun setEnabled(enabled: Boolean) {
    this.enabled = enabled
  }

  fun warmUpIfNeeded() {
    if (initialized || released) return
    synchronized(this) {
      if (initialized || released) return
      var bytesSum = 0
      for (event in SoundEvent.entries) {
        val pcm = synthesizeEventPcm(event)
        bytesSum += pcm.size
        createStaticTrack(pcm)?.let { track -> tracks[event] = track }
      }
      totalAllocatedBytes = bytesSum
      initialized = true
    }
  }

  private val lastPlayedNs = HashMap<SoundEvent, Long>(SoundEvent.entries.size)

  override fun play(event: SoundEvent) {
    if (!enabled || released || audioExecutor.isShutdown) return
    runCatching {
      audioExecutor.execute {
        if (!enabled || released) return@execute
        val nowNs = System.nanoTime()
        val prevNs = lastPlayedNs[event] ?: 0L
        if (nowNs - prevNs < 45_000_000L) return@execute
        lastPlayedNs[event] = nowNs

        if (!initialized) warmUpIfNeeded()
        val track = tracks[event] ?: return@execute
        runCatching {
          if (track.playState != AudioTrack.PLAYSTATE_STOPPED) {
            track.stop()
          }
          track.reloadStaticData()
          track.play()
        }
      }
    }
  }

  override fun release() {
    if (released) return
    released = true
    runCatching {
      audioExecutor.execute {
        synchronized(this) {
          tracks.values.forEach { track ->
            runCatching {
              track.stop()
              track.release()
            }
          }
          tracks.clear()
          initialized = false
        }
      }
    }
    audioExecutor.shutdown()
  }

  internal fun synthesizeEventPcm(event: SoundEvent): ByteArray {
    val samples =
      when (event) {
        SoundEvent.PICKUP -> synthSweep(durationMs = 22, startHz = 320.0, endHz = 460.0, gain = 0.28)
        SoundEvent.TICK -> synthClick(durationMs = 14, freqHz = 920.0, gain = 0.22)
        SoundEvent.COMMIT -> synthSweep(durationMs = 45, startHz = 190.0, endHz = 105.0, gain = 0.42)
        SoundEvent.UNDO -> synthSweep(durationMs = 65, startHz = 540.0, endHz = 310.0, gain = 0.30)
        SoundEvent.BLOCKED -> synthClick(durationMs = 55, freqHz = 105.0, gain = 0.45)
        SoundEvent.PAR_CHIME -> synthChord(durationMs = 260, freqs = doubleArrayOf(523.25, 659.25, 783.99, 1046.50), gain = 0.32, staggerMs = 42)
        SoundEvent.VICTORY -> synthChord(durationMs = 380, freqs = doubleArrayOf(523.25, 659.25, 783.99, 987.77, 1174.66), gain = 0.36, staggerMs = 55)
      }
    return shortsToLittleEndianBytes(samples)
  }

  private fun synthSweep(durationMs: Int, startHz: Double, endHz: Double, gain: Double): ShortArray {
    val count = (sampleRate * durationMs) / 1000
    val out = ShortArray(count)
    var phase = 0.0
    for (i in 0 until count) {
      val t = i.toDouble() / count
      val freq = startHz + (endHz - startHz) * t
      phase += 2.0 * PI * freq / sampleRate
      val env = exp(-5.5 * t) * (1.0 - exp(-40.0 * t))
      val sample = sin(phase) * env * gain
      out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
    return out
  }

  private fun synthClick(durationMs: Int, freqHz: Double, gain: Double): ShortArray {
    val count = (sampleRate * durationMs) / 1000
    val out = ShortArray(count)
    for (i in 0 until count) {
      val t = i.toDouble() / count
      val env = exp(-8.0 * t)
      val wave = sin(2.0 * PI * freqHz * i / sampleRate) + 0.35 * sin(2.0 * PI * freqHz * 2.1 * i / sampleRate)
      val sample = wave * env * gain
      out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
    return out
  }

  private fun synthChord(
    durationMs: Int,
    freqs: DoubleArray,
    gain: Double,
    staggerMs: Int,
  ): ShortArray {
    val count = (sampleRate * durationMs) / 1000
    val out = ShortArray(count)
    val staggerSamples = (sampleRate * staggerMs) / 1000
    for (i in 0 until count) {
      var mix = 0.0
      for (nIdx in freqs.indices) {
        val offset = i - nIdx * staggerSamples
        if (offset >= 0) {
          val localT = offset.toDouble() / (count - nIdx * staggerSamples).coerceAtLeast(1)
          val env = exp(-4.2 * localT) * (1.0 - exp(-60.0 * localT))
          mix += sin(2.0 * PI * freqs[nIdx] * offset / sampleRate) * env
        }
      }
      val normalized = (mix / freqs.size.toDouble()) * gain * 1.4
      out[i] = (normalized * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
    return out
  }

  private fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
    val bytes = ByteArray(samples.size * 2)
    for (i in samples.indices) {
      val v = samples[i].toInt()
      bytes[i * 2] = (v and 0xFF).toByte()
      bytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
    }
    return bytes
  }

  private fun createStaticTrack(pcmBytes: ByteArray): AudioTrack? =
    runCatching {
        val attrs =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format =
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track =
          AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(pcmBytes.size)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcmBytes, 0, pcmBytes.size)
        track
      }
      .getOrNull()
}

/**
 * Calibrated zero-permission haptics backed by [View.performHapticFeedback] so no VIBRATE
 * permission is ever needed.
 */
object TactileHaptics {
  fun perform(view: View?, event: SoundEvent, enabled: Boolean) {
    if (!enabled || view == null) return
    val constant =
      when (event) {
        SoundEvent.PICKUP -> HapticFeedbackConstants.CONTEXT_CLICK
        SoundEvent.TICK -> HapticFeedbackConstants.CLOCK_TICK
        SoundEvent.COMMIT -> HapticFeedbackConstants.KEYBOARD_TAP
        SoundEvent.UNDO -> HapticFeedbackConstants.CLOCK_TICK
        SoundEvent.BLOCKED -> HapticFeedbackConstants.LONG_PRESS
        SoundEvent.PAR_CHIME,
        SoundEvent.VICTORY ->
          if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
          } else {
            HapticFeedbackConstants.VIRTUAL_KEY
          }
      }
    runCatching { view.performHapticFeedback(constant) }
  }
}
