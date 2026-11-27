package com.dkict.hermesvox

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Process-owned worker: no Activity, credentials or microphone ownership. */
object PapOfflineController {
    data class State(val phase: String = "missing", val bytes: Long = 0, val error: String? = null)
    val total = PapModelInstall.artifacts.sumOf { it.size }
    @Volatile var state = State(); private set
    @Volatile private var cancelled = false
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var observer: ((State) -> Unit)? = null
    private var home: File? = null
    private var engine: OfflineTts? = null // worker-owned
    private val http = OkHttpClient.Builder().followSslRedirects(false).connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).callTimeout(10, TimeUnit.MINUTES).build()
    @Volatile private var activeCall: okhttp3.Call? = null
    fun observe(context: Context, listener: (State) -> Unit) {
        observer = listener
        if (home == null) {
            home = File(context.applicationContext.noBackupFilesDir, "pap-${PapModelInstall.REVISION}")
            publish(State("checking"))
            worker.execute {
                try {
                    if (cancelled) { engine?.release(); engine = null; publish(State("cancelled")) }
                    else if (PapModelInstall.verified(home!!)) { load(); publish(State("ready", total)) }
                    else publish(State())
                } catch (_: Exception) { publish(State("error", error = "Model kon niet worden geladen")) }
            }
        } else listener(state)
    }
    fun detach() { observer = null }
    private fun publish(value: State) { state = value; main.post { observer?.invoke(state) } }
    private fun load() {
        if (engine != null) return
        val dir = checkNotNull(home)
        engine = try {
            OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(model = File(dir, "model.onnx").path,
                    tokens = File(dir, "tokens.txt").path), numThreads = 2)))
        } catch (error: LinkageError) {
            throw IllegalStateException("Lokale spraakbibliotheek niet beschikbaar", error)
        }
    }
    fun cancel() { cancelled = true; activeCall?.cancel() }
    fun download() {
        if (state.phase in listOf("checking", "downloading", "verifying", "ready")) return
        cancelled = false
        publish(State("downloading"))
        worker.execute {
            try {
                val dir = checkNotNull(home)
                check(dir.parentFile!!.usableSpace > total + 16 * 1024 * 1024) { "Onvoldoende opslagruimte" }
                var last = 0L
                PapModelInstall.install(dir, cancelled = { cancelled }, progress = { bytes, verifying ->
                    val now = System.nanoTime()
                    if (verifying || now - last > 80_000_000 || bytes == total) {
                        last = now; publish(State(if (verifying) "verifying" else "downloading", bytes))
                    }
                }) { spec, output ->
                    val url = "https://huggingface.co/willwade/mms-tts-multilingual-models-onnx/resolve/${PapModelInstall.REVISION}/pap/${spec.name}"
                    // Hugging Face redirects to signed CDN URLs. Every hop stays HTTPS;
                    // no application credentials are attached to this dedicated client.
                    val call = http.newCall(Request.Builder().url(url).build())
                    activeCall = call
                    call.execute().use { response ->
                        check(response.isSuccessful && response.request.url.isHttps) { "Download mislukt" }
                        val body = checkNotNull(response.body)
                        check(body.contentLength() == -1L || body.contentLength() == spec.size) { "Onverwachte modelgrootte" }
                        body.byteStream().use { input ->
                            val buffer = ByteArray(65536)
                            while (true) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
                        }
                    }
                    activeCall = null
                }
                load()
                if (cancelled) publish(State("cancelled")) else publish(State("ready", total))
            } catch (_: Exception) {
                publish(State(if (cancelled) "cancelled" else "error", error = if (cancelled) null else "Download of modelcontrole mislukt. Probeer opnieuw."))
            } finally { activeCall = null }
        }
    }
    fun synthesize(text: String, speed: Float, output: File, complete: (Result<File>) -> Unit) {
        worker.execute {
            val result = runCatching {
                check(state.phase == "ready") { "Download eerst de offline Papiamentu-stem" }
                require(text.length in 1..1200) { "Tekst te lang voor lokale spraak" }
                val audio = checkNotNull(engine).generate(text, sid = 0, speed = speed)
                check(audio.samples.isNotEmpty() && audio.samples.all { it.isFinite() }) { "Geen geldige audio" }
                check(audio.save(output.path)) { "Audio opslaan mislukt" }
                output
            }
            main.post { complete(result) }
        }
    }
    fun delete(context: Context? = null, complete: (() -> Unit)? = null) {
        cancel()
        worker.execute {
            try {
                if (home == null && context != null) {
                    home = File(context.applicationContext.noBackupFilesDir, "pap-${PapModelInstall.REVISION}")
                }
                engine?.release()
                engine = null
                home?.let { PapModelInstall.delete(it) }
                publish(State("missing", 0))
            } catch (_: Exception) {
                publish(State("error", error = "Model kon niet worden verwijderd"))
            } finally {
                complete?.let { main.post(it) }
            }
        }
    }
}
