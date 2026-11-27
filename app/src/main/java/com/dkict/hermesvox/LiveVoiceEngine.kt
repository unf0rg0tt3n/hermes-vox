package com.dkict.hermesvox

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

class LiveVoiceEngine(
 private val model: Model,
 private val onPartial: (isGrammar: Boolean, text: String) -> Unit,
 private val onFinal: (isGrammar: Boolean, text: String) -> Unit,
 private val onError: (String) -> Unit,
 private val speakerModel: SpeakerModel? = null,
 private val onFinalWithSpeaker: ((isGrammar: Boolean, text: String, speakerVector: FloatArray?, speakerFrames: Int?) -> Unit)? = null
) {
 private val running = AtomicBoolean(false)
 @Volatile private var grammarMode = true
 @Volatile private var wakePhrases = WakePhrases.BOTH

 fun setWakePhrases(selection: WakePhrases) {
  wakePhrases = selection
 }
 @Volatile private var resetRequested = false
 private var worker: Thread? = null
 private val pcmLock = Any()
 private val pcmBuffer = ByteArrayOutputStream(32768)
 private val maxPcmBytes = 16000 * 2 * 60

 fun setGrammarMode(enabled: Boolean) {
  if (grammarMode != enabled) {
   grammarMode = enabled
   resetRequested = true
   if (!enabled) clearRecordedPcm()
  }
 }

 fun clearRecordedPcm() {
  synchronized(pcmLock) { pcmBuffer.reset() }
 }

 fun consumeRecordedPcm(): ByteArray {
  synchronized(pcmLock) {
   val bytes = pcmBuffer.toByteArray()
   pcmBuffer.reset()
   return bytes
  }
 }

 private fun appendPcm(buffer: ShortArray, count: Int) {
  synchronized(pcmLock) {
   if (pcmBuffer.size() >= maxPcmBytes) return
   for (i in 0 until count) {
    val s = buffer[i].toInt()
    pcmBuffer.write(s and 0xff)
    pcmBuffer.write((s shr 8) and 0xff)
   }
  }
 }

 @SuppressLint("MissingPermission")
 fun start(initialGrammarMode: Boolean = true) {
  if (!running.compareAndSet(false, true)) return
  grammarMode = initialGrammarMode
  resetRequested = false
  worker = Thread({
   val sampleRate = 16000
   val minBuf = AudioRecord.getMinBufferSize(
    sampleRate,
    AudioFormat.CHANNEL_IN_MONO,
    AudioFormat.ENCODING_PCM_16BIT
   ).coerceAtLeast(4096)
   var recorder: AudioRecord? = null
   var aec: AcousticEchoCanceler? = null
   var grammarRec: Recognizer? = null
   var dictRec: Recognizer? = null
   try {
    var appliedWakePhrases = wakePhrases
    recorder = AudioRecord(
     MediaRecorder.AudioSource.VOICE_RECOGNITION,
     sampleRate,
     AudioFormat.CHANNEL_IN_MONO,
     AudioFormat.ENCODING_PCM_16BIT,
     minBuf * 2
    )
    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
     onError("Microfoon kon niet worden geopend")
     return@Thread
    }
    if (AcousticEchoCanceler.isAvailable()) {
     aec = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
     Log.i("HermesVox", "AEC enabled=${aec?.enabled == true}")
    }
    grammarRec = Recognizer(model, sampleRate.toFloat(), appliedWakePhrases.grammarJson()).apply {
     if (speakerModel != null) setSpeakerModel(speakerModel)
    }
    dictRec = Recognizer(model, sampleRate.toFloat()).apply {
     if (speakerModel != null) setSpeakerModel(speakerModel)
    }
    val buffer = ShortArray(2048)
    recorder.startRecording()
    while (running.get()) {
     val read = recorder.read(buffer, 0, buffer.size)
     if (read <= 0) continue
     val requestedWakePhrases = wakePhrases
     if (appliedWakePhrases != requestedWakePhrases) {
      grammarRec.reset()
      grammarRec.setGrammar(requestedWakePhrases.grammarJson())
      appliedWakePhrases = requestedWakePhrases
     }
     val useGrammar = grammarMode
     if (resetRequested) {
      resetRequested = false
      if (useGrammar) grammarRec.reset() else dictRec.reset()
     }
     val rec = if (useGrammar) grammarRec else dictRec
     if (!useGrammar) appendPcm(buffer, read)
     if (rec.acceptWaveForm(buffer, read)) {
      val raw = rec.result
      val text = parseField(raw, "text")
      val spk = VoiceMatch.parseSpeakerVector(raw)
      val frames = try { JSONObject(raw).optInt("spk_frames", -1).takeIf { it >= 0 } } catch (_: Exception) { null }
      if (text.isNotEmpty() || spk != null) {
       if (onFinalWithSpeaker != null) onFinalWithSpeaker.invoke(useGrammar, text, spk, frames)
       else if (text.isNotEmpty()) onFinal(useGrammar, text)
      }
     } else {
      val partial = parseField(rec.partialResult, "partial")
      if (partial.isNotEmpty()) onPartial(useGrammar, partial)
     }
    }
   } catch (e: Exception) {
    Log.e("HermesVox", "LiveVoiceEngine failed", e)
    if (running.get()) onError("Lokale live spraakfout")
   } finally {
    running.set(false)
    try { recorder?.stop() } catch (_: Exception) {}
    try { aec?.release() } catch (_: Exception) {}
    try { recorder?.release() } catch (_: Exception) {}
    try { grammarRec?.close() } catch (_: Exception) {}
    try { dictRec?.close() } catch (_: Exception) {}
   }
  }, "hermes-vox-live-audio").apply { start() }
 }

 fun stop() {
  running.set(false)
  val t = worker
  worker = null
  if (t != null && t !== Thread.currentThread()) {
   try { t.join(600) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
  }
 }

 private fun parseField(json: String, key: String): String =
  try { JSONObject(json).optString(key, "").trim() } catch (_: Exception) { "" }
}
