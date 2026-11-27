package com.dkict.hermesvox

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.*
import java.util.concurrent.Executors

class MainActivity : Activity() {
 private lateinit var endpoint: EditText
 private lateinit var token: EditText
 private lateinit var session: EditText
 private lateinit var transcript: EditText
 private lateinit var output: TextView
 private lateinit var status: TextView
 private lateinit var progress: TextView
 private val run = RunPresentation(TextToSpeech.getMaxSpeechInputLength())
 private val clock = android.os.Handler(android.os.Looper.getMainLooper())
 private val tick = object : Runnable {
  override fun run() {
   if (!alive || !busy) return
   progress.text = run.progress(android.os.SystemClock.elapsedRealtime())
   clock.postDelayed(this, 1000)
  }
 }
 private fun renderChat() {
  val items = history.displayTurns()
  output.text = history.render()
  chatBubbles.removeAllViews()
  val d = resources.displayMetrics.density
  fun px(v: Int) = (v * d).toInt()
  if (items.isEmpty()) {
   chatBubbles.addView(TextView(this).apply {
    text = "Zeg je gekozen wakewoord of tik op de microfoon om te beginnen."
    textSize = 14f
    setTextColor(0xFF8D9199.toInt())
    gravity = Gravity.CENTER_HORIZONTAL
    setPadding(px(16), px(32), px(16), px(16))
   })
  } else {
   for (item in items) {
    val isUser = item.role == "Jij"
    val row = LinearLayout(this).apply {
     orientation = LinearLayout.VERTICAL
     gravity = if (isUser) Gravity.END else Gravity.START
     layoutParams = LinearLayout.LayoutParams(
      LinearLayout.LayoutParams.MATCH_PARENT,
      LinearLayout.LayoutParams.WRAP_CONTENT
     ).apply { bottomMargin = px(12) }
    }
    if (!isUser) {
     val badgeRow = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(px(4), 0, 0, px(6))
     }
     val badge = ImageView(this).apply {
      setImageResource(R.drawable.ic_graphic_eq)
      setColorFilter(0xFFA8C7FA.toInt())
      background = GradientDrawable().apply {
       setColor(0x33A8C7FA)
       cornerRadius = px(12).toFloat()
      }
      setPadding(px(4), px(4), px(4), px(4))
      layoutParams = LinearLayout.LayoutParams(px(22), px(22)).apply { marginEnd = px(8) }
     }
     badgeRow.addView(badge)
     badgeRow.addView(TextView(this).apply {
      text = "Hermes Vox"
      textSize = 12f
      setTypeface(typeface, Typeface.BOLD)
      setTextColor(0xFFA8C7FA.toInt())
     })
     row.addView(badgeRow)
    }
    val bubble = TextView(this).apply {
     text = item.content
     textSize = 15f
     setTextColor(0xFFE2E2E9.toInt())
     setLineSpacing(px(3).toFloat(), 1.15f)
     setTextIsSelectable(true)
     setPadding(px(16), px(12), px(16), px(12))
     val r = px(22).toFloat()
     val rSmall = px(6).toFloat()
     background = GradientDrawable().apply {
      setColor(if (isUser) 0xFF1E2430.toInt() else 0xFF1E2025.toInt())
      setStroke(px(1), 0xFF282A2F.toInt())
      cornerRadii = if (isUser) {
       floatArrayOf(r, r, rSmall, rSmall, r, r, r, r)
      } else {
       floatArrayOf(rSmall, rSmall, r, r, r, r, r, r)
      }
     }
     layoutParams = LinearLayout.LayoutParams(
      LinearLayout.LayoutParams.WRAP_CONTENT,
      LinearLayout.LayoutParams.WRAP_CONTENT
     ).apply {
      if (isUser) marginStart = px(36) else marginEnd = px(24)
     }
    }
    row.addView(bubble)
    chatBubbles.addView(row)
   }
  }
  scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
 }
 // Decorative compound icons inherit the button state; the Dutch label is its accessible name.
 private fun actionIcon(button: Button, icon: Int, sizeDp: Int = 24) {
  val size = (sizeDp * resources.displayMetrics.density).toInt()
  val drawable = getDrawable(icon)!!.mutate().apply { setBounds(0, 0, size, size) }
  button.setCompoundDrawablesRelative(drawable, null, null, null)
  button.compoundDrawablePadding = (8 * resources.displayMetrics.density).toInt()
  button.compoundDrawableTintList = button.textColors
 }
 private fun stopSpeech() {
     papPlaybackGeneration++
     papSpeechQueue.clear()
     papBusy = false
	activeUtterances.set(0)
	run.suppress()
	tts?.stop()
	stopRemotePlayback()
	voiceLoop.setSpeaking(false, android.os.SystemClock.elapsedRealtime())
	syncLiveEngineMode()
 }
 private var utterance = 0L
 private fun speak(chunks: List<String>) {
	val allowBackground = voiceLoop.handsfreeEnabled &&  prefs.getBoolean("handsfree_background", true)
	if (!alive || (!foreground && !allowBackground)) {
		stopSpeech(); return
	}
	val valid = chunks.filter { it.isNotBlank() }
	if (valid.isEmpty()) return

	if (currentLanguage == AppLanguage.PAP) {
		speakRemote(valid)
		return
	}

	val engine = tts ?: return
	if (!offlineTts || engine.voice?.isNetworkConnectionRequired != false ||
		!engine.voice?.locale?.language.equals(currentLanguage.code, ignoreCase = true)
	) {
		stopSpeech(); return
	}
	engine.setSpeechRate(speechRate)
	voiceLoop.setSpeaking(true, android.os.SystemClock.elapsedRealtime())
	syncLiveEngineMode()
	for (chunk in valid) {
		activeUtterances.incrementAndGet()
		if (engine.speak(chunk, TextToSpeech.QUEUE_ADD, null, "response-${++utterance}") == TextToSpeech.ERROR) {
			stopSpeech(); status.text = "Lokaal voorlezen mislukt; tekst blijft beschikbaar"; break
		}
	}
 }
 private fun speakRemote(chunks: List<String>) {
     if (PapOfflineController.state.phase != "ready") {
         status.text = "Download eerst de offline Papiamentu-stem via Spraak en afspelen"
         return
     }
     activeUtterances.incrementAndGet()
     voiceLoop.setSpeaking(true, android.os.SystemClock.elapsedRealtime())
     syncLiveEngineMode()
     papSpeechQueue.addLast(chunks.joinToString(" "))
     playNextPap(papPlaybackGeneration)
 }
 private val papSpeechQueue = java.util.ArrayDeque<String>()
 private var papBusy = false
 private var papPlaybackGeneration = 0L
 private fun finishPapItem(generation: Long) {
     if (generation != papPlaybackGeneration) return
     papBusy = false
     activeUtterances.updateAndGet { (it - 1).coerceAtLeast(0) }
     if (papSpeechQueue.isNotEmpty()) playNextPap(generation)
     else {
         voiceLoop.setSpeaking(false, android.os.SystemClock.elapsedRealtime())
         syncLiveEngineMode()
         enterConversationListeningIfReady()
     }
 }
 private fun playNextPap(generation: Long) {
     if (papBusy || papSpeechQueue.isEmpty() || generation != papPlaybackGeneration) return
     papBusy = true
     val text = papSpeechQueue.removeFirst()
     val file = java.io.File(cacheDir, "pap-${java.util.UUID.randomUUID()}.wav")
     PapOfflineController.synthesize(text, speechRate, file) { result ->
         if (!alive || generation != papPlaybackGeneration || currentLanguage != AppLanguage.PAP) {
             file.delete(); return@synthesize
         }
         result.fold(onSuccess = {
             try {
                 val player = android.media.MediaPlayer()
                 remotePlayer = player
                 player.setAudioAttributes(android.media.AudioAttributes.Builder()
                     .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                     .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                 player.setDataSource(file.path)
                 player.setOnCompletionListener {
                     stopRemotePlayback(); file.delete(); finishPapItem(generation)
                 }
                 player.setOnErrorListener { _, _, _ ->
                     stopRemotePlayback(); file.delete(); finishPapItem(generation); true
                 }
                 player.prepare()
                 player.start()
             } catch (_: Exception) {
                 stopRemotePlayback(); file.delete(); finishPapItem(generation)
                 status.text = "Lokale Papiamentu-audio afspelen mislukt"
             }
         }, onFailure = {
             file.delete(); finishPapItem(generation)
             status.text = "Lokale Papiamentu-spraak mislukt; tekst blijft beschikbaar"
         })
     }
 }
 private lateinit var talk: Button
 private lateinit var send: Button
 private lateinit var store: CredentialStore
 private val client = HermesClient()
 private val executor = Executors.newSingleThreadExecutor()
 private val stopExecutor = Executors.newSingleThreadExecutor()
 private val voiceWorker = Executors.newSingleThreadExecutor()
 // Native resources are owned exclusively by voiceWorker.
 private val modelHome by lazy { java.io.File(cacheDir, "vosk-${java.util.UUID.randomUUID()}").apply { mkdirs() } }
 private var model: Model? = null
 private var speakerModel: SpeakerModel? = null
 private var voiceProfile: FloatArray? = null
 private val voiceEnrollSamples = mutableListOf<FloatArray>()
 private var voiceEnrollActive = false
 private var voiceEnrollStep = 0
 private val voiceEnrollSentences = listOf(
  Pair("Hé Hermes, breng de verse peren en blauwe vijgen naar de bakker.", "Onderscheidt B/P en V/F in klank"),
  Pair("Hermes, start de backup van de proxmox server vandaag.", "Onderscheidt harde plosieven & tempo"),
  Pair("Hermes stop, wacht even met voorlezen van de takenlijst.", "Onderscheidt snelle barge-in & pauzes"),
  Pair("Hé Hermes Vox, schakel de slimme verlichting in de woonkamer.", "Vangt de volledige wake-word klank")
 )
 private lateinit var voiceMatchStatus: TextView
 private lateinit var clearVoiceMatchBtn: Button
 private lateinit var voiceEnrollOverlay: LinearLayout
 private lateinit var voiceEnrollStepLabel: TextView
 private lateinit var voiceEnrollProgressBars: List<View>
 private lateinit var voiceEnrollOrbHalo: LinearLayout
 private lateinit var voiceEnrollOrb: Button
 private lateinit var voiceEnrollEqBars: List<View>
 private lateinit var voiceEnrollSentenceText: TextView
 private lateinit var voiceEnrollHintText: TextView
 private lateinit var voiceEnrollStatusPill: TextView
 private lateinit var voiceEnrollRetryBtn: Button
 private val enrollAnimators = mutableListOf<ObjectAnimator>()
 private var speech: SpeechService? = null
 private var manualEngine: LiveVoiceEngine? = null
 private var recognizer: Recognizer? = null
 private val capture = CaptureSession()
 private var modelReady = false
 private var foreground = false
 private var permissionPending = false
 private var finishCapture: (() -> Unit)? = null
 private var tts: TextToSpeech? = null
 private var currentLanguage = AppLanguage.NL
 private var remotePlayer: android.media.MediaPlayer? = null
 private fun stopRemotePlayback() {
	try {
		remotePlayer?.stop()
		remotePlayer?.release()
	} catch (_: Exception) {}
	remotePlayer = null
 }
 private var offlineTts = false
 private var speechRate = SpeechRate.DEFAULT
 private var availableVoices: List<Voice> = emptyList()
 private lateinit var rateLabel: TextView
 private lateinit var rateSlider: SeekBar
 private lateinit var voiceSpinner: Spinner
 private lateinit var testVoiceButton: Button
 private lateinit var papDownloadCard: LinearLayout
 private lateinit var papDownloadLabel: TextView
 private lateinit var papDownloadDetail: TextView
 private lateinit var papDownloadBar: android.widget.ProgressBar
 private lateinit var papDownloadAction: Button
 private lateinit var papDeleteAction: Button
 private fun renderPapDownload(state: PapOfflineController.State) {
	if (!::papDownloadCard.isInitialized) return
	val isPap = currentLanguage == AppLanguage.PAP
	val isReady = state.phase == "ready"
	papDownloadCard.visibility = if (isPap || isReady) View.VISIBLE else View.GONE
	val busy = state.phase in listOf("checking", "downloading", "verifying")
	papDownloadBar.visibility = if (busy) View.VISIBLE else View.GONE
	papDownloadBar.isIndeterminate = state.phase in listOf("checking", "verifying")
	papDownloadBar.setProgress(((state.bytes * 10000) / PapOfflineController.total).toInt(), true)
	val percent = state.bytes * 100 / PapOfflineController.total
	papDownloadLabel.text = when (state.phase) {
		"checking" -> "Offline stem controleren…"
		"downloading" -> "Stem downloaden · $percent%\n${String.format(java.util.Locale.ROOT, "%.1f / %.1f MiB", state.bytes / 1048576.0, PapOfflineController.total / 1048576.0)}"
		"verifying" -> "Download voltooid · SHA-256 controleren…"
		"ready" -> if (isPap) "Papiamentu-stem klaar · offline (108,7 MiB)" else "Gedownloade taal: Papiamentu (108,7 MiB)"
		"error" -> state.error ?: "Download mislukt"
		"cancelled" -> "Download geannuleerd"
		else -> "Download jouw Papiamentu-stem"
	}
	papDownloadDetail.text = when {
		!isPap && isReady -> "Offline Papiamentu-spraakmodel staat opgeslagen op dit toestel."
		isReady -> "Offline model geïnstalleerd in app-opslag. Tik op 'Stem verwijderen' om de 108,7 MiB weer vrij te maken."
		else -> "Eenmalig 108,7 MiB via HTTPS. Daarna offline voorlezen. Meta AI MMS · CC-BY-NC 4.0: alleen niet-commercieel. Papiamentu dicteren blijft via de server."
	}
	papDownloadAction.visibility = if (isReady) View.GONE else View.VISIBLE
	papDownloadAction.isEnabled = state.phase != "checking"
	papDownloadAction.text = if (busy) "Annuleren" else if (state.phase in listOf("error", "cancelled")) "Opnieuw proberen" else "Download stem"
	papDeleteAction.visibility = if (isReady) View.VISIBLE else View.GONE
	papDeleteAction.isEnabled = isReady
	if (isPap) {
		offlineTts = isReady
		testVoiceButton.text = "Test stem (offline)"
		testVoiceButton.isEnabled = offlineTts
	}
 }
 private lateinit var handsfreePill: LinearLayout
 private lateinit var handsfreeDot: View
 private lateinit var handsfreeLabel: TextView
 private lateinit var orbHalo: LinearLayout
 private val eqBars = mutableListOf<View>()
 private val pulseAnimators = mutableListOf<ObjectAnimator>()
 private var animationsActive = false
 private var audioManager: AudioManager? = null
 private var audioFocusRequest: AudioFocusRequest? = null
 private var hasAudioFocus = false
 private lateinit var backgroundVoiceSwitch: Switch
 private lateinit var settingsPanel: LinearLayout
 private lateinit var sessionsPanel: LinearLayout
 private lateinit var toggleSettings: Button
 private lateinit var toggleSessions: Button
 private lateinit var scroll: ScrollView
 private lateinit var chatCard: LinearLayout
 private lateinit var chatBubbles: LinearLayout
 private val history = ConversationHistory()
 private val voiceLoop = VoiceLoopState(silenceTimeoutMs = 2000L, conversationIdleTimeoutMs = 45000L)
 private var liveEngine: LiveVoiceEngine? = null
 private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
 private fun roundedDrawable(fill: Int, stroke: Int = 0xFF43474F.toInt(), radiusDp: Int = 16): GradientDrawable =
  GradientDrawable().apply {
   setColor(fill)
   cornerRadius = dp(radiusDp).toFloat()
   if (stroke != 0) setStroke(dp(1), stroke)
  }
 @Volatile private var activeRunId = ""
 private var pendingFollowup: String? = null
 private val activeUtterances = java.util.concurrent.atomic.AtomicInteger(0)
 private val silenceTick = object : Runnable {
  override fun run() {
   if (!alive || !voiceLoop.handsfreeEnabled) return
   if (voiceLoop.mode == VoiceLoopState.Mode.BARGE_IN_WATCH) return
   val prevMode = voiceLoop.mode
   val payload = voiceLoop.tick(android.os.SystemClock.elapsedRealtime())
   if (payload != null) {
    val pcm = liveEngine?.consumeRecordedPcm() ?: ByteArray(0)
    syncLiveEngineMode()
    transcribeWithWhisperThen(payload, pcm) { finalPayload ->
     transcript.setText(finalPayload)
     if (sessions.canSend) {
      submit()
     } else {
      pendingFollowup = finalPayload
      stopActiveRunForFollowup()
      status.text = "Vorige taak wordt afgerond; vervolgvraag wordt zo verstuurd…"
     }
    }
    return
   }
   if (prevMode == VoiceLoopState.Mode.DICTATING && voiceLoop.mode == VoiceLoopState.Mode.WAKE_STANDBY) {
    syncLiveEngineMode()
    status.text = "Gesprek gepauzeerd na 45s stilte. Zeg je gekozen wakewoord om opnieuw te beginnen."
    return
   }
   if (voiceLoop.mode == VoiceLoopState.Mode.DICTATING) {
    voiceLoop.remainingIdleSeconds(android.os.SystemClock.elapsedRealtime())?.let { rem ->
     status.text = "In gesprek · luistert 0:${rem.toString().padStart(2, '0')}"
    }
    clock.postDelayed(this, 250)
   }
  }
 }
 private fun transcribeWithWhisperThen(fallbackText: String, pcm: ByteArray, onDone: (String) -> Unit) {
	val conn = connection()
	if (!prefs.getBoolean("whisper_stt", true) || conn == null || pcm.size < 1600) {
		onDone(fallbackText)
		return
	}
	status.text = if (currentLanguage == AppLanguage.PAP) "MMS verwerkt spraak…" else "Whisper verwerkt spraak…"
	executor.execute {
		val refined = WhisperClient.transcribeOrFallback(pcm, fallbackText) {
			WhisperClient.transcribeWav(conn.first, conn.second, it, language = currentLanguage.code)
		}
		ui {
			if (!alive) return@ui
			onDone(refined)
		}
	}
 }
 private lateinit var sessions: SessionState
 private lateinit var sessionLabel: TextView
 private val sessionControls = mutableListOf<View>()
 private val configControls = mutableListOf<View>()
 private var configuredBase = ""
 private var configuredToken = ""
 private var alive = true
 private var busy = false
 private var listening = false
 private var approvalPending = false
 private val answer = StringBuilder()
 private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
 private val corrections by lazy { CorrectionStore(java.io.File(filesDir, "corrections")) }
 private val correctionCredentials by lazy { CredentialStore(this, "retraining") }
 private val correctionWorker = Executors.newSingleThreadExecutor()
 private val correctionCleanup = object : Runnable {
  override fun run() { corrections.cleanup(); if (alive) clock.postDelayed(this, 60_000) }
 }
 private var correctionPlayer: android.media.MediaPlayer? = null
 private fun showCorrections() {
  if (voiceProfile == null) { status.text = "Stel eerst Voice Match in"; return }
  corrections.cleanup()
  val rows = corrections.list()
  android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
   .setTitle("Spraakcorrecties · ${rows.size}")
   .setItems(rows.map { "${it.state}: ${it.original}" }.toTypedArray()) { _, index ->
    val s = rows[index]
    val edit = EditText(this).apply { setText(s.corrected); isEnabled = s.state == "draft" }
    android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
     .setTitle("Correctie · ${s.model}")
     .setMessage("Controleer dat uitsluitend jouw eigen spraak hoorbaar is. Submit geeft toestemming voor ASR-training; Voice Match blijft apart. Ingediend blijft bewaard tot geslaagde training.")
     .setView(edit)
     .setNeutralButton("Afspelen") { _, _ ->
      correctionPlayer?.release()
      val wav = java.io.File(cacheDir, "correction-preview.wav")
      wav.writeBytes(WhisperClient.encodeWav(corrections.audio(s.id).readBytes()))
      correctionPlayer = android.media.MediaPlayer().apply {
       setDataSource(wav.absolutePath); setOnCompletionListener { it.release(); correctionPlayer = null; wav.delete() }
       prepare(); start()
      }
     }
     .setPositiveButton(if (s.state == "draft") "Submit" else "Opnieuw proberen") { _, _ ->
      try { corrections.queue(s.id, edit.text.toString()); syncCorrections() }
      catch (_: Exception) { status.text = "Geldige correctie vereist" }
     }.setNegativeButton("Sluiten", null).show()
   }.setPositiveButton("Synchroniseer / status") { _, _ -> syncCorrections() }
   .setNegativeButton("Sluiten", null).show()
 }
 private fun syncCorrections() {
  val base = prefs.getString("retraining_url", "") ?: ""
  val credential = try { correctionCredentials.load() } catch (_: Exception) { "" }
  if (base.isBlank() || credential.isBlank()) { status.text = "Configureer eerst de aparte trainingsservice"; return }
  correctionWorker.execute {
   try {
    CorrectionClient.sync(corrections, base, credential)
    val states = org.json.JSONArray(CorrectionClient.jobs(base, credential))
    val summary = (0 until states.length()).map { states.getJSONObject(it).getString("state") }.groupingBy { it }.eachCount()
    ui { status.text = "Trainingsjobs: $summary (geen automatische activatie)" }
   } catch (_: Exception) { ui { status.text = "Synchronisatie mislukt; ingediende audio blijft vastgezet. Probeer opnieuw." } }
  }
 }
 private fun saveCorrection(pcm: ByteArray, text: String, model: String, ownSpeech: Boolean) {
  val profile = prefs.getString("voice_match_profile", "") ?: ""
  val profileId = java.security.MessageDigest.getInstance("SHA-256").digest(profile.toByteArray()).joinToString("") { "%02x".format(it) }
  corrections.capture(pcm, text, model, if (voiceProfile != null) profileId else "",
   prefs.getBoolean("correction_opt_in", false), ownSpeech)
 }
 override fun onCreate(savedInstanceState: Bundle?) {
	super.onCreate(savedInstanceState)
	voiceLoop.wakePhrases = WakePhrases.fromStored(prefs.getString(WakePhrases.PREF_KEY, null))
	currentLanguage = AppLanguage.fromStored(prefs.getString(AppLanguage.PREF_KEY, null))
  @Suppress("DEPRECATION")
  window.statusBarColor = 0xFF111318.toInt()
  @Suppress("DEPRECATION")
  window.navigationBarColor = 0xFF1A1B21.toInt()
  store = CredentialStore(this)
  val bgColor = 0xFF111318.toInt()
  val dockColor = 0xFF1A1B21.toInt()
  val cardColor = 0xFF1E2025.toInt()
  val surfaceHigh = 0xFF282A2F.toInt()
  val inputColor = 0xFF111318.toInt()
  val borderColor = 0xFF43474F.toInt()
  val textPrimary = 0xFFE2E2E9.toInt()
  val textMuted = 0xFFC3C6D0.toInt()
  val accentBlue = 0xFFA8C7FA.toInt()
  val onPrimaryDark = 0xFF0A315B.toInt()
  val accentGreen = 0xFF238636.toInt()
  val accentRed = 0xFF93000A.toInt()
  val onErrorText = 0xFFFFDAD6.toInt()
  val btnSecondary = 0xFF1E2430.toInt()
  fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
  fun rounded(fill: Int, stroke: Int = borderColor, radiusDp: Int = 16): GradientDrawable =
   GradientDrawable().apply {
    setColor(fill)
    cornerRadius = dp(radiusDp).toFloat()
    if (stroke != 0) setStroke(dp(1), stroke)
   }
  fun styleBtn(b: Button, fill: Int, stroke: Int = borderColor, fg: Int = textPrimary, radiusDp: Int = 20) {
   b.background = rounded(fill, stroke, radiusDp)
   b.setTextColor(ColorStateList(
    arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
    intArrayOf(0xFF8B949E.toInt(), fg)
   ))
   b.minimumHeight = dp(48)
   b.minimumWidth = dp(48)
   b.isAllCaps = false
   b.setPadding(dp(14), dp(10), dp(14), dp(10))
  }
  fun applyGlow(v: View, glowColor: Int, elevationDp: Int) {
   v.elevation = dp(elevationDp).toFloat()
   v.outlineAmbientShadowColor = glowColor
   v.outlineSpotShadowColor = glowColor
  }
  fun attachPressBounce(v: View) {
   v.setOnTouchListener { target, event ->
    when (event.actionMasked) {
     android.view.MotionEvent.ACTION_DOWN ->
      target.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start()
     android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
      target.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
    }
    false
   }
  }
  fun cardBox(parent: LinearLayout): LinearLayout = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   background = rounded(cardColor, surfaceHigh, 20)
   setPadding(dp(14), dp(12), dp(14), dp(12))
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(12) }
   parent.addView(this)
  }

  val outerFrame = android.widget.FrameLayout(this).apply {
   setBackgroundColor(bgColor)
  }
  val root = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   setBackgroundColor(bgColor)
   layoutParams = android.widget.FrameLayout.LayoutParams(
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
   )
  }
  outerFrame.addView(root)
  setContentView(outerFrame)

  fun label(text: String, parent: LinearLayout = root, muted: Boolean = false, bold: Boolean = false, sizeSp: Float = 14f): TextView =
   TextView(this).apply {
    this.text = text
    textSize = sizeSp
    setTextColor(if (muted) textMuted else textPrimary)
    if (bold) setTypeface(typeface, Typeface.BOLD)
    parent.addView(this)
   }
  fun field(hint: String, value: String = "", parent: LinearLayout = root): EditText =
   EditText(this).apply {
    this.hint = hint
    setHintTextColor(0xFF8D9199.toInt())
    setTextColor(textPrimary)
    setText(value)
    background = rounded(inputColor, borderColor, 14)
    setPadding(dp(12), dp(10), dp(12), dp(10))
    layoutParams = LinearLayout.LayoutParams(
     LinearLayout.LayoutParams.MATCH_PARENT,
     LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(6); bottomMargin = dp(6) }
    parent.addView(this)
   }
  fun button(text: String, icon: Int, parent: LinearLayout = root, fill: Int = btnSecondary, action: () -> Unit): Button =
   Button(this).apply {
    this.text = text
    styleBtn(this, fill)
    actionIcon(this, icon)
    layoutParams = LinearLayout.LayoutParams(
     LinearLayout.LayoutParams.MATCH_PARENT,
     LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(6) }
    setOnClickListener { action() }
    parent.addView(this)
   }

  // Minimal M3 Top App Bar
  val headerRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   setBackgroundColor(bgColor)
   setPadding(dp(16), dp(12), dp(16), dp(8))
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   )
   root.addView(this)
  }
  val titleCol = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
   headerRow.addView(this)
  }
  label("Hermes Vox", titleCol, bold = true, sizeSp = 21f)
  label("● Offline Lokaal", titleCol, sizeSp = 11f).setTextColor(accentBlue)

  // Central Frame: scrollable chat feed + floating M3 overlay menus
  val contentFrame = android.widget.FrameLayout(this).apply {
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    0,
    1f
   )
   root.addView(this)
  }
  val layout = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   setBackgroundColor(bgColor)
   setPadding(dp(16), dp(6), dp(16), dp(12))
  }
  scroll = ScrollView(this).apply {
   setBackgroundColor(bgColor)
   clipToPadding = false
   layoutParams = android.widget.FrameLayout.LayoutParams(
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
   )
   addView(layout)
  }
  contentFrame.addView(scroll)

  val overlayScrim = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   setBackgroundColor(bgColor)
   setPadding(dp(16), dp(14), dp(16), dp(16))
   isClickable = true
   isFocusable = true
   visibility = View.GONE
   layoutParams = android.widget.FrameLayout.LayoutParams(
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
   )
   outerFrame.addView(this)
  }
  val overlayHeader = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(10) }
   overlayScrim.addView(this)
  }
  val overlayTitle = label("", overlayHeader, bold = true, sizeSp = 20f).apply {
   layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
  }
  val overlayClose = Button(this).apply {
   text = ""
   contentDescription = "Sluiten"
   styleBtn(this, btnSecondary, surfaceHigh, textPrimary, 24)
   actionIcon(this, R.drawable.ic_close, 22)
   compoundDrawablePadding = 0
   setPadding(dp(13), 0, 0, 0)
   layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
   applyGlow(this, accentBlue, 4)
   attachPressBounce(this)
   overlayHeader.addView(this)
  }
  val overlayContainer = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.MATCH_PARENT
   )
  }
  val overlayScroll = ScrollView(this).apply {
   isFillViewport = true
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    0,
    1f
   )
   addView(overlayContainer)
  }
  overlayScrim.addView(overlayScroll)
  fun syncOverlay() {
   val open = sessionsPanel.visibility == View.VISIBLE || settingsPanel.visibility == View.VISIBLE
   if (open && overlayScrim.visibility != View.VISIBLE) {
    overlayScrim.alpha = 0f
    overlayScrim.translationY = dp(18).toFloat()
    overlayScrim.visibility = View.VISIBLE
    overlayScrim.animate().alpha(1f).translationY(0f).setDuration(180).start()
   } else if (!open) {
    overlayScrim.visibility = View.GONE
   }
   overlayTitle.text = when {
    sessionsPanel.visibility == View.VISIBLE -> "Gesprekken"
    settingsPanel.visibility == View.VISIBLE -> "Opties"
    else -> ""
   }
  }
  overlayClose.setOnClickListener {
   sessionsPanel.visibility = View.GONE
   settingsPanel.visibility = View.GONE
   syncOverlay()
  }

  // Voice Match Onboarding Overlay (Stitch Design 1: Fullscreen dark, solid cards, glowing orb & calibration steps)
  voiceEnrollOverlay = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   setBackgroundColor(bgColor)
   isClickable = true
   isFocusable = true
   visibility = View.GONE
   layoutParams = android.widget.FrameLayout.LayoutParams(
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
   )
   outerFrame.addView(this)
  }
  val enrollHeader = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(8) }
   voiceEnrollOverlay.addView(this)
  }
  val enrollTitle = label("Voice Match", enrollHeader, bold = true, sizeSp = 20f).apply {
   layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
  }
  val enrollClose = Button(this).apply {
   text = ""
   contentDescription = "Sluiten"
   styleBtn(this, btnSecondary, surfaceHigh, textPrimary, 24)
   actionIcon(this, R.drawable.ic_close, 22)
   compoundDrawablePadding = 0
   setPadding(dp(13), 0, 0, 0)
   layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
   applyGlow(this, accentBlue, 4)
   attachPressBounce(this)
   setOnClickListener { closeVoiceEnroll() }
   enrollHeader.addView(this)
  }

  // Segmented Progress Bar (4 steps)
  val progressRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    dp(6)
   ).apply { bottomMargin = dp(6) }
   voiceEnrollOverlay.addView(this)
  }
  voiceEnrollProgressBars = (0 until 4).map { idx ->
   View(this).apply {
    background = rounded(surfaceHigh, 0, 3)
    layoutParams = LinearLayout.LayoutParams(0, dp(6), 1f).apply {
     if (idx < 3) marginEnd = dp(6)
    }
    progressRow.addView(this)
   }
  }
  voiceEnrollStepLabel = label("Stap 1 van 4 · Fonetische kalibratie", voiceEnrollOverlay, muted = true, sizeSp = 13f).apply {
   gravity = Gravity.CENTER_HORIZONTAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(16) }
  }

  // Central Visual: Glowing Voice Orb + Waveform
  val orbContainer = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   gravity = Gravity.CENTER_HORIZONTAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(16) }
   voiceEnrollOverlay.addView(this)
  }
  voiceEnrollOrbHalo = LinearLayout(this).apply {
   gravity = Gravity.CENTER
   background = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(0x66A8C7FA, 0x33A8C7FA)
   ).apply {
    shape = GradientDrawable.OVAL
    gradientType = GradientDrawable.RADIAL_GRADIENT
    gradientRadius = dp(64).toFloat()
    setColors(intArrayOf(0x99A8C7FA.toInt(), 0x446DD5ED.toInt(), 0x00111318))
   }
   setPadding(dp(16), dp(16), dp(16), dp(16))
   layoutParams = LinearLayout.LayoutParams(dp(128), dp(128)).apply { bottomMargin = dp(12) }
   orbContainer.addView(this)
  }
  voiceEnrollOrb = button("", R.drawable.ic_mic, voiceEnrollOrbHalo, accentBlue) {}.apply {
   styleBtn(this, accentBlue, 0xFFD2E3FC.toInt(), onPrimaryDark, 48)
   applyGlow(this, accentBlue, 18)
   actionIcon(this, R.drawable.ic_mic, 40)
   compoundDrawablePadding = 0
   setPadding(dp(28), 0, 0, 0)
   layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
  }
  val enrollEqRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    dp(32)
   ).apply { bottomMargin = dp(8) }
   orbContainer.addView(this)
  }
  voiceEnrollEqBars = (0 until 9).map { idx ->
   View(this).apply {
    background = rounded(if (idx % 2 == 0) accentBlue else 0xFF6DD5ED.toInt(), 0, 2)
    layoutParams = LinearLayout.LayoutParams(dp(4), dp(28)).apply {
     marginStart = dp(3)
     marginEnd = dp(3)
    }
    enrollEqRow.addView(this)
   }
  }
  label("Lokaal Vosk · Sprekerprofiel", orbContainer, muted = true, sizeSp = 12f)

  // Calibration Sentence Card (solid #1E2025, crisp border, bright high contrast text)
  val sentenceCard = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   background = rounded(cardColor, surfaceHigh, 22)
   setPadding(dp(20), dp(18), dp(20), dp(18))
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(20) }
   applyGlow(this, 0x40A8C7FA, 6)
   voiceEnrollOverlay.addView(this)
  }
  label("LEES DE ZIN HARDOP VOOR", sentenceCard, bold = true, sizeSp = 12f).apply {
   setTextColor(accentBlue)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(10) }
  }
  voiceEnrollSentenceText = label("", sentenceCard, bold = true, sizeSp = 18f).apply {
   setTextColor(textPrimary)
   setLineSpacing(dp(4).toFloat(), 1.1f)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(12) }
  }
  voiceEnrollHintText = label("", sentenceCard, muted = true, sizeSp = 13f)

  // Bottom dock: Status pill + Retry + Later instellen
  val enrollDock = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   gravity = Gravity.CENTER_HORIZONTAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    0,
    1f
   ).apply { gravity = Gravity.BOTTOM }
   voiceEnrollOverlay.addView(this)
  }
  voiceEnrollStatusPill = label("Luisteren naar jouw stem…", enrollDock, bold = true, sizeSp = 14f).apply {
   gravity = Gravity.CENTER
   background = rounded(btnSecondary, accentBlue, 24)
   setTextColor(accentBlue)
   setPadding(dp(20), dp(10), dp(20), dp(10))
   applyGlow(this, accentBlue, 8)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(12) }
  }
  val enrollActions = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(8) }
   enrollDock.addView(this)
  }
  voiceEnrollRetryBtn = Button(this).apply {
   text = "Opnieuw inspreken"
   styleBtn(this, btnSecondary, surfaceHigh, textPrimary, 24)
   actionIcon(this, R.drawable.ic_refresh, 20)
   applyGlow(this, accentBlue, 4)
   attachPressBounce(this)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { marginEnd = dp(12) }
   setOnClickListener { retryCurrentVoiceEnrollStep() }
   enrollActions.addView(this)
  }
  Button(this).apply {
   text = "Later instellen"
   styleBtn(this, 0, 0, textMuted, 20)
   attachPressBounce(this)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   )
   setOnClickListener { closeVoiceEnroll() }
   enrollActions.addView(this)
  }

  sessionsPanel = cardBox(overlayContainer).apply {
   visibility = View.GONE
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.MATCH_PARENT
   )
  }
  sessionLabel = label("", sessionsPanel, muted = true, sizeSp = 12f).apply { setPadding(0, 0, 0, dp(6)) }
  sessionControls += button("Kies servergesprek", R.drawable.ic_sessions, sessionsPanel) { sessionsPanel.visibility = View.GONE; syncOverlay(); listSessions() }
  sessionControls += button("Herlaad gesprek", R.drawable.ic_refresh, sessionsPanel) { sessionsPanel.visibility = View.GONE; syncOverlay(); if (sessions.id.isNotBlank()) restoreSession(sessions.id) }
  sessionControls += button("Nieuw gesprek", R.drawable.ic_add_conversation, sessionsPanel) {
   if (!busy) android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
    .setTitle("Nieuw gesprek?")
    .setMessage("Het huidige servergesprek blijft bewaard. Een nieuwe serversessie wordt pas gemaakt bij Verstuur.")
    .setNegativeButton("Annuleer", null)
    .setPositiveButton("Nieuw gesprek") { _, _ ->
     if (sessions.newConversation()) {
      sessionsPanel.visibility = View.GONE; syncOverlay()
      stopSpeech(); cancelCapture(); history.clear(); renderChat(); transcript.text.clear()
      persistSession(); refreshSessionControls()
      progress.text = "Nog geen taak verstuurd"
      status.text = "Nieuw gesprek klaar; pas Verstuur maakt een nieuwe serversessie."
     }
    }.show()
  }
  Button(this).apply {
   text = "Wis scherm"
   styleBtn(this, btnSecondary)
   actionIcon(this, R.drawable.ic_clear)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { topMargin = dp(6) }
   setOnClickListener { if (!busy) { sessionsPanel.visibility = View.GONE; syncOverlay(); history.clear(); renderChat(); status.text = "Scherm gewist; Herlaad of heropen toont servergeschiedenis opnieuw" } }
   sessionControls += this
   sessionsPanel.addView(this)
  }

  settingsPanel = cardBox(overlayContainer).apply {
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.MATCH_PARENT
   )
  }
  // Categorized submenus: only one category is visible at a time.
  val settingsHome = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; settingsPanel.addView(this) }
  val categoryPanels = mutableListOf<LinearLayout>()
  fun category(title: String): LinearLayout {
   val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; settingsPanel.addView(this) }
   categoryPanels += panel
   button(title, R.drawable.ic_settings, settingsHome) {
    settingsHome.visibility = View.GONE; categoryPanels.forEach { it.visibility = if (it == panel) View.VISIBLE else View.GONE }
    overlayTitle.text = title
   }
   button("Terug naar opties", R.drawable.ic_close, panel) {
    categoryPanels.forEach { it.visibility = View.GONE }; settingsHome.visibility = View.VISIBLE; overlayTitle.text = "Opties"
   }
   return panel
  }
  var settingsTarget = category("Verbinding")
  fun settingsLabel(text: String) { label(text, settingsTarget, muted = true, sizeSp = 13f) }
  fun settingsField(hint: String, value: String = ""): EditText = field(hint, value, settingsTarget)
  fun settingsButton(text: String, fill: Int = btnSecondary, action: () -> Unit): Button = button(text, R.drawable.ic_settings, settingsTarget, fill, action)
  endpoint = settingsField("HTTPS gateway URL", prefs.getString("endpoint", "") ?: "")
  token = settingsField("Gateway token (versleuteld opgeslagen)").apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
  try { token.setText(store.load()) } catch (_: Exception) { store.clear(); settingsLabel("Opgeslagen sleutel ongeldig; voer token opnieuw in.") }
  configuredBase = endpoint.text.toString()
  configuredToken = token.text.toString().trim()
  prefs.edit().remove("session").apply()
  sessions = SessionState("")
  session = settingsField("Huidige sessie-ID (kies hierboven)", sessions.id).apply { isEnabled = false }
  configControls += endpoint
  configControls += token
  configControls += settingsButton("Instellingen opslaan", accentGreen) {
   if (busy) return@settingsButton
   try {
    val url = EndpointPolicy.validate(endpoint.text.toString(), BuildConfig.DEBUG)
    val cleanToken = token.text.toString().trim()
    require(cleanToken.isNotBlank())
    store.save(cleanToken)
    val changedServer = url != configuredBase
    configuredBase = url; configuredToken = cleanToken
    prefs.edit().putString("endpoint",url).apply()
    if (changedServer) {
     sessions.newConversation(); history.clear(); renderChat(); transcript.text.clear(); persistSession()
    }
    status.text = "Opgeslagen"
    refreshSessionControls()
    if (sessions.id.isNotBlank()) restoreSession(sessions.id)
   } catch (_: Exception) { status.text = "Ongeldige URL/token of sleutelopslag niet beschikbaar" }
  }
  configControls += settingsButton("Token wissen", btnSecondary) {
   if (!busy) { token.text.clear(); store.clear(); configuredToken = ""; stopSpeech(); status.text = "Token gewist" }
  }
  settingsTarget = category("Spraak en afspelen")
  label("Taal", settingsTarget, muted = true, sizeSp = 13f)
  val languageOptions = AppLanguage.entries
  Spinner(this).apply {
	adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, languageOptions.map { it.displayName })
	setSelection(languageOptions.indexOf(currentLanguage))
	onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
		override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
			val selection = languageOptions.getOrNull(position) ?: AppLanguage.NL
			if (selection != currentLanguage) {
                  stopSpeech()
                currentLanguage = selection
                renderPapDownload(PapOfflineController.state)
				prefs.edit().putString(AppLanguage.PREF_KEY, selection.name).apply()
				tts?.let { updateTtsVoicesForLanguage(it) }
			}
		}
		override fun onNothingSelected(parent: AdapterView<*>?) {}
	}
	minimumHeight = dp(48)
	settingsTarget.addView(this)
  }
  label("Wakewoorden", settingsTarget, muted = true, sizeSp = 13f)
  val wakeOptions = WakePhrases.entries
  Spinner(this).apply {
   adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, wakeOptions.map { it.label })
   setSelection(wakeOptions.indexOf(voiceLoop.wakePhrases))
   onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
     val selection = wakeOptions[position]
     prefs.edit().putString(WakePhrases.PREF_KEY, selection.storedValue).apply()
     voiceLoop.wakePhrases = selection
     liveEngine?.setWakePhrases(selection)
    }
    override fun onNothingSelected(parent: AdapterView<*>?) {}
   }
   minimumHeight = dp(48)
   settingsTarget.addView(this)
  }
  label("Hé Hermes herkent ook he/hey hermes. Voice Match blijft ongewijzigd; een langere wakezin garandeert geen herkenning.", settingsTarget, muted = true, sizeSp = 13f)
  speechRate = SpeechRate.clamp(prefs.getFloat("speech_rate", SpeechRate.DEFAULT))
  rateLabel = label(SpeechRate.format(speechRate), settingsTarget, sizeSp = 14f).apply { setPadding(0, dp(10), 0, 0) }
  rateSlider = SeekBar(this).apply {
   max = SpeechRate.STEP_MAX
   progress = SpeechRate.toProgress(speechRate)
   progressTintList = ColorStateList.valueOf(accentBlue)
   thumbTintList = ColorStateList.valueOf(textPrimary)
   setPadding(0, dp(6), 0, dp(10))
   setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
     speechRate = SpeechRate.fromProgress(value)
     rateLabel.text = SpeechRate.format(speechRate)
     tts?.setSpeechRate(speechRate)
     if (fromUser) prefs.edit().putFloat("speech_rate", speechRate).apply()
    }
    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
   })
   settingsTarget.addView(this)
  }
  label("Offline Nederlandse stem", settingsTarget, muted = true, sizeSp = 13f)
  voiceSpinner = Spinner(this).apply {
   isEnabled = false
   background = rounded(inputColor, borderColor, 12)
   setPadding(dp(8), dp(6), dp(8), dp(6))
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { topMargin = dp(6) }
   settingsTarget.addView(this)
  }
  testVoiceButton = button("Test stem (offline)", R.drawable.ic_volume, settingsTarget, btnSecondary) { previewOfflineVoice() }.apply { isEnabled = false }
  papDownloadCard = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(18), dp(16), dp(18), dp(16))
      background = roundedDrawable(0xFF1E2430.toInt(), 0, 20)
  }
  settingsTarget.addView(papDownloadCard)
  papDownloadLabel = TextView(this).apply { setTextColor(textPrimary); textSize = 16f }
  papDownloadCard.addView(papDownloadLabel)
  papDownloadBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
      max = 10000
      progressTintList = android.content.res.ColorStateList.valueOf(0xFFA8C7FA.toInt())
      progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF282A2F.toInt())
      layoutParams = LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(14); bottomMargin = dp(12) }
  }
  papDownloadCard.addView(papDownloadBar)
  papDownloadDetail = TextView(this).apply { setTextColor(0xFFC4C6D0.toInt()); textSize = 13f
      text = "Eenmalig 108,7 MiB via HTTPS. Daarna offline voorlezen. Meta AI MMS · CC-BY-NC 4.0: alleen niet-commercieel. Papiamentu dicteren blijft via de server." }
  papDownloadCard.addView(papDownloadDetail)
  papDownloadAction = button("Download stem", R.drawable.ic_refresh, papDownloadCard, btnSecondary) {
	if (PapOfflineController.state.phase in listOf("downloading", "verifying")) PapOfflineController.cancel()
	else PapOfflineController.download()
  }
  papDeleteAction = button("Stem verwijderen", R.drawable.ic_clear, papDownloadCard, btnSecondary) {
	if (!busy) {
		android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
			.setTitle("Stemmodel verwijderen?")
			.setMessage("Weet je zeker dat je het offline Papiamentu-stemmodel (108,7 MiB) wilt verwijderen van dit apparaat?")
			.setNegativeButton("Annuleer", null)
			.setPositiveButton("Verwijder") { _, _ ->
				stopSpeech()
				PapOfflineController.delete(applicationContext)
				status.text = "Papiamentu-stemmodel verwijderd"
			}
			.show()
	}
  }
  PapOfflineController.observe(applicationContext) { if (alive) renderPapDownload(it) }
  renderPapDownload(PapOfflineController.state)
  tts?.let { updateTtsVoicesForLanguage(it) }
  backgroundVoiceSwitch = Switch(this).apply {
   text = "Luisteren met scherm uit (melding)"
   setTextColor(textPrimary)
   isChecked =  prefs.getBoolean("handsfree_background", true)
   setPadding(0, dp(10), 0, dp(4))
   setOnCheckedChangeListener { _, checked ->
    prefs.edit().putBoolean("handsfree_background", checked).apply()
    if (checked && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
     requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
    }
    syncBackgroundService()
   }
   settingsTarget.addView(this)
  }
  Switch(this).apply {
   text = "Whisper STT via server (betere NL)"
   setTextColor(textPrimary)
   isChecked = prefs.getBoolean("whisper_stt", true)
   setPadding(0, dp(6), 0, dp(4))
   setOnCheckedChangeListener { _, checked ->
    prefs.edit().putBoolean("whisper_stt", checked).apply()
   }
   settingsTarget.addView(this)
  }
  settingsTarget = category("Voice Match")
  voiceProfile = VoiceMatch.decode(prefs.getString("voice_match_profile", null))
  fun refreshVoiceMatchUi() {
   val active = voiceProfile != null
   voiceMatchStatus.text = if (active) {
    "Voice Match: actief (eigen stem herkend)"
   } else {
    "Voice Match: niet ingesteld (optioneel)"
   }
   clearVoiceMatchBtn.isEnabled = active
   clearVoiceMatchBtn.alpha = if (active) 1f else 0.45f
  }
  voiceMatchStatus = label("", settingsTarget)
  settingsButton("Train Voice Match (4 voorbeeldzinnen)", accentBlue) {
   if (!modelReady || speakerModel == null) {
    status.text = "Spraakmodel is nog niet gereed"
    return@settingsButton
   }
   if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    return@settingsButton
   }
   settingsPanel.visibility = View.GONE
   syncOverlay()
   openVoiceEnroll()
  }
  clearVoiceMatchBtn = settingsButton("Wis Voice Match") {
   voiceProfile = null
   voiceEnrollActive = false
   voiceEnrollSamples.clear()
   prefs.edit().remove("voice_match_profile").apply()
   refreshVoiceMatchUi()
   status.text = "Voice Match gewist"
  }
  refreshVoiceMatchUi()
  settingsTarget = category("Privacy en correcties")
  settingsLabel("Alleen expliciete handmatige opnames. Geen ambient/handsfree-opslag. Voice Match verbetert geen woordherkenning. Niet ingediend: maximaal 7 dagen; ingediend: tot succesvolle training.")
  Switch(this).apply {
   text = "Eigen handmatige spraak bewaren voor correctie (opt-in)"
   setTextColor(textPrimary)
   isChecked = prefs.getBoolean("correction_opt_in", false)
   setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("correction_opt_in", checked).apply() }
   settingsTarget.addView(this)
  }
  val trainingUrl = settingsField("Aparte HTTPS trainingsservice URL", prefs.getString("retraining_url", "") ?: "")
  val trainingToken = settingsField("Aparte trainingssleutel").apply {
   inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
   try { setText(correctionCredentials.load()) } catch (_: Exception) {}
  }
  settingsButton("Trainingsverbinding opslaan") {
   try {
    val url = EndpointPolicy.validate(trainingUrl.text.toString(), BuildConfig.DEBUG)
    require(trainingToken.text.isNotBlank())
    correctionCredentials.save(trainingToken.text.toString().trim())
    prefs.edit().putString("retraining_url", url).apply()
    status.text = "Trainingsverbinding opgeslagen; niets automatisch geactiveerd"
   } catch (_: Exception) { status.text = "Ongeldige trainingsverbinding" }
  }
  settingsButton("Spraakcorrecties / dashboard") { showCorrections() }
  settingsButton("Synchroniseren / opnieuw proberen") { syncCorrections() }
  clock.post(correctionCleanup)
  val hasConfig = endpoint.text.isNotBlank() && token.text.isNotBlank()
  settingsPanel.visibility = if (hasConfig) View.GONE else View.VISIBLE
  syncOverlay()
  toggleSessions = Button(this).apply {
   text = ""
   contentDescription = "Sessies"
   styleBtn(this, btnSecondary, surfaceHigh, textPrimary, 24)
   actionIcon(this, R.drawable.ic_sessions, 22)
   compoundDrawablePadding = 0
   setPadding(dp(13), 0, 0, 0)
   layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) }
   applyGlow(this, accentBlue, 4)
   attachPressBounce(this)
   setOnClickListener {
    val show = sessionsPanel.visibility != View.VISIBLE
    sessionsPanel.visibility = if (show) View.VISIBLE else View.GONE
    if (show) settingsPanel.visibility = View.GONE
    syncOverlay()
   }
   headerRow.addView(this)
  }
  toggleSettings = Button(this).apply {
   text = ""
   contentDescription = "Instellingen"
   styleBtn(this, btnSecondary, surfaceHigh, textPrimary, 24)
   actionIcon(this, R.drawable.ic_settings, 22)
   compoundDrawablePadding = 0
   setPadding(dp(13), 0, 0, 0)
   layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
   applyGlow(this, accentBlue, 4)
   attachPressBounce(this)
   setOnClickListener {
    val show = settingsPanel.visibility != View.VISIBLE
    settingsPanel.visibility = if (show) View.VISIBLE else View.GONE
    if (show) sessionsPanel.visibility = View.GONE
    syncOverlay()
   }
   headerRow.addView(this)
  }

  chatCard = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   )
   layout.addView(this)
  }
  chatBubbles = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   )
   chatCard.addView(this)
  }
  output = TextView(this).apply { visibility = View.GONE; chatCard.addView(this) }

  // Bottom Voice-First Orb Dock (Design 1)
  val dock = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   background = GradientDrawable().apply {
    setColor(dockColor)
    setStroke(dp(1), surfaceHigh)
    val r = dp(24).toFloat()
    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
   }
   setPadding(dp(16), dp(12), dp(16), dp(14))
   root.addView(this)
  }
  outerFrame.setOnApplyWindowInsetsListener { _, insets ->
   val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
   headerRow.setPadding(dp(16) + bars.left, dp(10) + bars.top, dp(16) + bars.right, dp(8))
   dock.setPadding(dp(16) + bars.left, dp(12), dp(16) + bars.right, dp(14) + bars.bottom)
   overlayScrim.setPadding(dp(16) + bars.left, dp(10) + bars.top, dp(16) + bars.right, dp(14) + bars.bottom)
   voiceEnrollOverlay.setPadding(dp(16) + bars.left, dp(10) + bars.top, dp(16) + bars.right, dp(14) + bars.bottom)
   insets
  }
  outerFrame.requestApplyInsets()

  // Status & Progress Pill (centered, sleek M3 pill with animated equalizer)
  val statusPill = LinearLayout(this).apply {
   orientation = LinearLayout.VERTICAL
   gravity = Gravity.CENTER_HORIZONTAL
   background = rounded(btnSecondary, surfaceHigh, 24)
   setPadding(dp(16), dp(8), dp(16), dp(8))
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12) }
   dock.addView(this)
  }
  val statusRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   statusPill.addView(this)
  }
  val eqRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   setPadding(0, 0, dp(10), 0)
   statusRow.addView(this)
  }
  eqBars.clear()
  for (h in listOf(10, 14, 16, 10)) {
   val bar = View(this).apply {
    background = rounded(accentBlue, 0, 2)
    layoutParams = LinearLayout.LayoutParams(dp(3), dp(h)).apply { marginEnd = dp(2) }
   }
   eqBars += bar
   eqRow.addView(bar)
  }
  status = label("Gereed", statusRow, sizeSp = 12f).apply {
   gravity = Gravity.CENTER_HORIZONTAL
  }
  progress = label("", statusPill, muted = true, sizeSp = 11f).apply {
   gravity = Gravity.CENTER_HORIZONTAL
   visibility = View.GONE
   setPadding(0, dp(2), 0, 0)
  }

  // Orb Row: Handsfree pill + Circular M3 Voice Orb + Stop pill
  val orbRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   ).apply { bottomMargin = dp(12) }
   dock.addView(this)
  }
  fun updateHandsfreePill(enabled: Boolean) {
   handsfreePill.background = rounded(
    if (enabled) 0xFF1F2B3E.toInt() else btnSecondary,
    if (enabled) accentBlue else surfaceHigh,
    24
   )
   handsfreeDot.background = rounded(if (enabled) accentBlue else 0xFF8D9199.toInt(), 0, 4)
   handsfreeLabel.setTextColor(if (enabled) accentBlue else textMuted)
   applyGlow(handsfreePill, if (enabled) accentBlue else 0xFF000000.toInt(), if (enabled) 8 else 2)
  }
  handsfreePill = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER
   minimumHeight = dp(48)
   isClickable = true
   isFocusable = true
   contentDescription = "Handsfree modus aan of uit"
   setPadding(dp(14), dp(10), dp(14), dp(10))
   layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(12) }
   attachPressBounce(this)
   orbRow.addView(this)
  }
  handsfreeDot = View(this).apply {
   layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) }
   handsfreePill.addView(this)
  }
  handsfreeLabel = TextView(this).apply {
   text = "Handsfree"
   textSize = 13f
   setTypeface(typeface, Typeface.BOLD)
   handsfreePill.addView(this)
  }
  updateHandsfreePill(prefs.getBoolean("handsfree_enabled", false))
  handsfreePill.setOnClickListener {
   val checked = !prefs.getBoolean("handsfree_enabled", false)
   prefs.edit().putBoolean("handsfree_enabled", checked).apply()
   if (checked) {
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
     prefs.edit().putBoolean("handsfree_enabled", false).apply()
     updateHandsfreePill(false)
     requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
     return@setOnClickListener
    }
    updateHandsfreePill(true)
    cancelCapture()
    voiceLoop.setHandsfreeEnabled(true)
    startLiveLoopIfReady()
   } else {
    updateHandsfreePill(false)
    voiceLoop.setHandsfreeEnabled(false)
    stopLiveLoop(stopService = true)
    status.text = "Handsfree uit; handmatig spreken blijft werken."
   }
   updateTalk()
  }
  orbHalo = LinearLayout(this).apply {
   gravity = Gravity.CENTER
   background = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(0x66A8C7FA, 0x33A8C7FA)
   ).apply {
    shape = GradientDrawable.OVAL
    gradientType = GradientDrawable.RADIAL_GRADIENT
    gradientRadius = dp(56).toFloat()
    setColors(intArrayOf(0x88A8C7FA.toInt(), 0x38A8C7FA, 0x00A8C7FA))
   }
   setPadding(dp(12), dp(12), dp(12), dp(12))
   layoutParams = LinearLayout.LayoutParams(dp(106), dp(106)).apply { marginEnd = dp(12) }
   orbRow.addView(this)
  }
  talk = button("Nederlands model laden…", R.drawable.ic_mic, orbHalo, accentBlue) {
   if (listening) finishCapture?.invoke() else startListening()
  }.apply {
   styleBtn(this, accentBlue, 0xFFD2E3FC.toInt(), onPrimaryDark, 40)
   applyGlow(this, accentBlue, 14)
   attachPressBounce(this)
   actionIcon(this, R.drawable.ic_mic, 36)
   compoundDrawablePadding = 0
   setPadding(dp(22), 0, 0, 0)
   layoutParams = LinearLayout.LayoutParams(dp(80), dp(80))
  }
  Button(this).apply {
   text = "Stop"
   styleBtn(this, accentRed, 0x80FF897D.toInt(), onErrorText, 24)
   applyGlow(this, 0xFFFF5252.toInt(), 8)
   attachPressBounce(this)
   actionIcon(this, R.drawable.ic_stop)
   layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
   setOnClickListener { hardStop() }
   orbRow.addView(this)
  }

  // Compact Composer Row (editable transcript + explicit Send)
  val composerRow = LinearLayout(this).apply {
   orientation = LinearLayout.HORIZONTAL
   gravity = Gravity.CENTER_VERTICAL
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.MATCH_PARENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   )
   dock.addView(this)
  }
  transcript = EditText(this).apply {
   hint = "Bewerk of typ bericht…"
   setHintTextColor(0xFF8D9199.toInt())
   setTextColor(textPrimary)
   maxLines = 2
   inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
   background = rounded(inputColor, borderColor, 20)
   setPadding(dp(14), dp(10), dp(14), dp(10))
   layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
   composerRow.addView(this)
  }
  send = Button(this).apply {
   text = "Verstuur"
   styleBtn(this, btnSecondary, 0x66A8C7FA, accentBlue, 22)
   applyGlow(this, accentBlue, 6)
   attachPressBounce(this)
   actionIcon(this, R.drawable.ic_send)
   layoutParams = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    LinearLayout.LayoutParams.WRAP_CONTENT
   )
   setOnClickListener { submit() }
   composerRow.addView(this)
  }
  talk.isEnabled = false
  renderChat()
  status.text = "Nederlands Vosk-model lokaal voorbereiden… Typen blijft mogelijk."
  voiceWorker.execute {
   try {
    val directory = ModelInstaller.install(assets.open("vosk-model-small-nl-0.22.zip"), modelHome, ModelInstaller.MODEL_SHA256)
    model = Model(directory.absolutePath)
    speakerModel = try {
     val spkDir = ModelInstaller.installSpeakerModel(assets.open("vosk-model-spk-0.4.zip"), modelHome)
     SpeakerModel(spkDir.absolutePath)
    } catch (e: Exception) {
     android.util.Log.w("HermesVox", "SpeakerModel init failed", e)
     null
    }
    ui {
     modelReady = true
     updateTalk()
     if (prefs.getBoolean("handsfree_enabled", false) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      voiceLoop.setHandsfreeEnabled(true)
      startLiveLoopIfReady()
     } else {
      status.text = "Vosk Nederlands gereed. Spraak blijft op dit apparaat; kies zelf Verstuur."
     }
    }
   } catch (e: LinkageError) {
    android.util.Log.e("HermesVox", "Offline native library unavailable", e)
    ui { status.text = "Lokale Vosk-bibliotheek niet beschikbaar; alleen typen. Geen cloudfallback." }
   } catch (e: Exception) {
    android.util.Log.e("HermesVox", "Offline model initialization failed", e)
    ui { status.text = "Lokaal Nederlands model kon niet laden; alleen typen. Geen cloudfallback." }
   }
  }
  tts = TextToSpeech(this) { result ->
	if (result == TextToSpeech.SUCCESS && alive) {
		val engine = tts ?: return@TextToSpeech
		engine.setSpeechRate(speechRate)
		engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
			override fun onStart(utteranceId: String?) {
				if (utteranceId?.startsWith("response-") == true) ui {
					voiceLoop.setSpeaking(true, android.os.SystemClock.elapsedRealtime())
					syncLiveEngineMode()
				}
			}
			override fun onDone(utteranceId: String?) {
				if (utteranceId?.startsWith("response-") == true) ui {
					if (activeUtterances.decrementAndGet() <= 0) {
						activeUtterances.set(0)
						voiceLoop.setSpeaking(false, android.os.SystemClock.elapsedRealtime())
						syncLiveEngineMode()
						enterConversationListeningIfReady()
					}
				}
			}
			@Deprecated("Deprecated in Java")
			override fun onError(utteranceId: String?) {
				if (utteranceId?.startsWith("response-") == true) ui {
					if (activeUtterances.decrementAndGet() <= 0) {
						activeUtterances.set(0)
						voiceLoop.setSpeaking(false, android.os.SystemClock.elapsedRealtime())
						syncLiveEngineMode()
						enterConversationListeningIfReady()
					}
				}
			}
		})
		ui {
			updateTtsVoicesForLanguage(engine)
		}
	} else {
		android.util.Log.w("HermesVox", "TextToSpeech init result=$result")
	}
  }
  refreshSessionControls()
  if (hasConfig && sessions.id.isNotBlank()) restoreSession(sessions.id)
 }
 private fun persistSession() {
  session.setText(sessions.id)
  prefs.edit().putString("session", sessions.id).apply()
 }
 private fun refreshSessionControls() {
  busy = sessions.busy
  progress.visibility = if (busy) View.VISIBLE else View.GONE
  send.isEnabled = sessions.canSend
  sessionControls.forEach { it.isEnabled = !busy }
  configControls.forEach { it.isEnabled = !busy }
  sessionLabel.text = if (sessions.id.isBlank()) "Nieuw gesprek · serversessie bij Verstuur" else "Serversessie: ${sessions.id}"
  updateTalk()
 }
 private fun connection(): Pair<String, String>? {
  return try {
   require(endpoint.text.toString().trimEnd('/') == configuredBase.trimEnd('/') && token.text.toString().trim() == configuredToken)
   require(configuredToken.isNotBlank())
   EndpointPolicy.validate(configuredBase, BuildConfig.DEBUG) to configuredToken
  } catch (_: Exception) { status.text = "Sla eerst geldige gateway-instellingen op"; null }
 }
 private fun restoreSession(id: String) {
  if (busy) return
  val (base, credential) = connection() ?: return
  if (!sessions.select(id)) return
  val ticket = sessions.begin(SessionState.Operation.HISTORY) ?: return
  stopSpeech(); cancelCapture(); history.clear(); output.text = ""; transcript.text.clear()
  persistSession(); refreshSessionControls()
  status.text = "Gesprek ophalen; oude berichten worden niet voorgelezen…"
  executor.execute {
   try {
    val messages = client.messages(base, credential, id)
    ui {
     if (!sessions.accepts(ticket)) return@ui
     history.restore(messages); renderChat()
     sessions.finish(ticket, true); refreshSessionControls()
     status.text = "Gesprek hersteld van server; niet voorgelezen."
    }
   } catch (_: Exception) {
    ui {
     if (!sessions.finish(ticket, false)) return@ui
     refreshSessionControls()
     status.text = "Gesprek niet geladen. Herlaad of kies Nieuw gesprek; niets verstuurd."
    }
   }
  }
 }
 private fun listSessions(offset: Int = 0) {
  val (base, credential) = connection() ?: return
  val ticket = sessions.begin(SessionState.Operation.LIST) ?: return
  stopSpeech(); cancelCapture(); refreshSessionControls()
  status.text = "Servergesprekken ophalen…"
  executor.execute {
   try {
    val page = client.sessions(base, credential, offset)
    ui {
     if (!sessions.finish(ticket, true)) return@ui
     refreshSessionControls()
     if (!foreground) return@ui
     val rows = page.sessions.distinctBy { it.id }
     val labels = rows.map { "${it.title.ifBlank { "Zonder titel" }} · ${it.source}\n${it.id}" } + if (page.hasMore) listOf("Meer gesprekken…") else emptyList()
     status.text = if (rows.isEmpty()) "Geen servergesprekken gevonden" else "Kies een gesprek"
     android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
      .setTitle("Servergesprekken")
      .setItems(labels.toTypedArray()) { _, index ->
       if (index == rows.size) listSessions(offset + 50) else restoreSession(rows[index].id)
      }.setNegativeButton("Sluiten", null).show()
    }
   } catch (_: Exception) {
    ui { if (sessions.finish(ticket, false)) { refreshSessionControls(); status.text = "Servergesprekken niet beschikbaar; controleer verbinding/token." } }
   }
  }
 }
 private fun openVoiceEnroll() {
  voiceEnrollActive = true
  voiceEnrollStep = 0
  voiceEnrollSamples.clear()
  stopSpeech()
  cancelCapture()
  if (!voiceLoop.handsfreeEnabled) handsfreePill.performClick()
  voiceEnrollOverlay.visibility = View.VISIBLE
  voiceEnrollOverlay.alpha = 0f
  voiceEnrollOverlay.translationY = dp(24).toFloat()
  voiceEnrollOverlay.animate().alpha(1f).translationY(0f).setDuration(220).start()
  renderVoiceEnrollStep()
  startLiveLoopIfReady()
  liveEngine?.setGrammarMode(false)
  startEnrollAnimations()
 }
 private fun closeVoiceEnroll() {
  voiceEnrollActive = false
  voiceEnrollStep = 0
  voiceEnrollSamples.clear()
  stopEnrollAnimations()
  voiceEnrollOverlay.animate().alpha(0f).translationY(dp(20).toFloat()).setDuration(160).withEndAction {
   voiceEnrollOverlay.visibility = View.GONE
  }.start()
  syncLiveEngineMode()
 }
 private fun retryCurrentVoiceEnrollStep() {
  if (voiceEnrollStep < voiceEnrollSamples.size) {
   voiceEnrollSamples.removeAt(voiceEnrollStep)
  }
  voiceEnrollStatusPill.text = "Luisteren naar jouw stem…"
  liveEngine?.clearRecordedPcm()
 }
 private fun renderVoiceEnrollStep() {
  val total = voiceEnrollSentences.size
  val stepIdx = voiceEnrollStep.coerceIn(0, total - 1)
  voiceEnrollStepLabel.text = "Stap ${stepIdx + 1} van $total · Fonetische kalibratie"
  voiceEnrollProgressBars.forEachIndexed { idx, bar ->
   bar.background = roundedDrawable(if (idx <= stepIdx) 0xFFA8C7FA.toInt() else 0xFF282A2F.toInt(), 0, 3)
  }
  val (sentence, hint) = voiceEnrollSentences[stepIdx]
  voiceEnrollSentenceText.text = "“$sentence”"
  voiceEnrollHintText.text = hint
  voiceEnrollStatusPill.text = "Luisteren naar jouw stem…"
 }
 private fun startEnrollAnimations() {
  stopEnrollAnimations()
  listOf(
   ObjectAnimator.ofFloat(voiceEnrollOrbHalo, View.SCALE_X, 0.95f, 1.15f).apply { duration = 800; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE },
   ObjectAnimator.ofFloat(voiceEnrollOrbHalo, View.SCALE_Y, 0.95f, 1.15f).apply { duration = 800; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE },
   ObjectAnimator.ofFloat(voiceEnrollOrbHalo, View.ALPHA, 0.7f, 1f).apply { duration = 800; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE }
  ).forEach { it.start(); enrollAnimators += it }
  voiceEnrollEqBars.forEachIndexed { idx, bar ->
   val anim = ObjectAnimator.ofFloat(bar, View.SCALE_Y, 0.25f, 1.15f).apply {
    duration = 340L + (idx * 70L)
    startDelay = idx * 60L
    repeatCount = ValueAnimator.INFINITE
    repeatMode = ValueAnimator.REVERSE
   }
   anim.start()
   enrollAnimators += anim
  }
 }
 private fun stopEnrollAnimations() {
  enrollAnimators.forEach { it.cancel() }
  enrollAnimators.clear()
 }
 private fun updateTtsVoicesForLanguage(engine: TextToSpeech) {
     if (currentLanguage == AppLanguage.PAP) {
         availableVoices = emptyList()
         voiceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Meta MMS · Papiamentu · offline"))
         voiceSpinner.isEnabled = false
         renderPapDownload(PapOfflineController.state)
         return
     }
	testVoiceButton.text = "Test stem (offline)"
	val byName = engine.voices?.associateBy { it.name }.orEmpty()
	val sortedOptions = VoiceSelection.filterAndSort(
		byName.values.map {
			VoiceOption(it.name, it.locale.language, it.locale.country, it.isNetworkConnectionRequired)
		},
		currentLanguage
	)
	availableVoices = sortedOptions.mapNotNull { byName[it.name] }
	val savedVoiceKey = if (currentLanguage == AppLanguage.NL) "tts_voice" else "tts_voice_${currentLanguage.code}"
	val pickedOption = VoiceSelection.pick(sortedOptions, prefs.getString(savedVoiceKey, null))
	val voice = pickedOption?.let { byName[it.name] }
	android.util.Log.i("HermesVox", "tts count=${availableVoices.size} lang=${currentLanguage.code} voice=${voice?.name}")
	if (voice != null && engine.setVoice(voice) == TextToSpeech.SUCCESS) {
		offlineTts = true
	} else {
		offlineTts = false
		if (modelReady) status.text = "Geen offline ${currentLanguage.displayName} TTS-stem geïnstalleerd; tekst blijft beschikbaar"
	}
	val labels = if (sortedOptions.isEmpty()) {
		listOf("Geen offline ${currentLanguage.displayName} stem gevonden")
	} else {
		sortedOptions.map { VoiceSelection.label(it, currentLanguage) }
	}
	voiceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
	val initialIndex = pickedOption?.let { sortedOptions.indexOf(it) }?.takeIf { it >= 0 } ?: 0
	voiceSpinner.setSelection(initialIndex, false)
	voiceSpinner.isEnabled = availableVoices.isNotEmpty()
	testVoiceButton.isEnabled = offlineTts
	voiceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
		override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
			val chosen = availableVoices.getOrNull(position) ?: return
			if (chosen.isNetworkConnectionRequired || !chosen.locale.language.equals(currentLanguage.code, ignoreCase = true)) return
			if (engine.setVoice(chosen) == TextToSpeech.SUCCESS) {
				offlineTts = true
				testVoiceButton.isEnabled = true
				prefs.edit().putString(savedVoiceKey, chosen.name).apply()
			}
		}
		override fun onNothingSelected(parent: AdapterView<*>?) {}
	}
 }
 private fun previewOfflineVoice() {
     if (currentLanguage == AppLanguage.PAP) {
         stopSpeech()
         speakRemote(listOf(currentLanguage.testSentence))
         return
     }
	val engine = tts ?: return
	if (!alive || !foreground || !offlineTts || engine.voice?.isNetworkConnectionRequired != false ||
		!engine.voice?.locale?.language.equals(currentLanguage.code, ignoreCase = true)
	) {
		status.text = "Geen offline ${currentLanguage.displayName} stem beschikbaar voor test"; return
	}
	tts?.stop()
	engine.setSpeechRate(speechRate)
	if (engine.speak(VoiceSelection.testSentence(currentLanguage), TextToSpeech.QUEUE_FLUSH, null, "preview-${++utterance}") == TextToSpeech.ERROR) {
		status.text = "Testzin voorlezen mislukt"
	} else {
		status.text = "Testzin wordt lokaal voorgelezen…"
	}
 }
 private fun syncLiveEngineMode() {
  liveEngine?.setGrammarMode(voiceLoop.mode != VoiceLoopState.Mode.DICTATING)
  syncListeningAnimations()
  syncAudioFocus()
 }
 private fun syncAudioFocus() {
  val want = alive && AudioFocusPolicy.shouldHold(listening, voiceLoop.mode, activeUtterances.get() > 0)
  if (want == hasAudioFocus) return
  val am = audioManager ?: getSystemService(AudioManager::class.java).also { audioManager = it } ?: return
  if (want) {
   val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
    .setAudioAttributes(
     AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_ASSISTANT)
      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
      .build()
    )
    .setAcceptsDelayedFocusGain(false)
    .build()
    .also { audioFocusRequest = it }
   hasAudioFocus = am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
  } else {
   audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
   hasAudioFocus = false
  }
 }
 private fun syncListeningAnimations() {
  val active = alive && modelReady && (listening || voiceLoop.handsfreeEnabled || activeUtterances.get() > 0)
  if (active == animationsActive && pulseAnimators.isNotEmpty()) return
  animationsActive = active
  pulseAnimators.forEach { it.cancel() }
  pulseAnimators.clear()
  if (active) {
   listOf(
    ObjectAnimator.ofFloat(orbHalo, View.SCALE_X, 0.98f, 1.14f).apply { duration = 700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE },
    ObjectAnimator.ofFloat(orbHalo, View.SCALE_Y, 0.98f, 1.14f).apply { duration = 700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE },
    ObjectAnimator.ofFloat(orbHalo, View.ALPHA, 0.72f, 1f).apply { duration = 700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE }
   ).forEach { it.start(); pulseAnimators += it }
   if (voiceLoop.handsfreeEnabled) {
    ObjectAnimator.ofFloat(handsfreeDot, View.ALPHA, 0.45f, 1f).apply {
     duration = 650; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
    }.also { it.start(); pulseAnimators += it }
   } else {
    handsfreeDot.alpha = 1f
   }
   eqBars.forEachIndexed { idx, bar ->
    val anim = ObjectAnimator.ofFloat(bar, View.SCALE_Y, 0.3f, 1.05f).apply {
     duration = 380L + (idx * 85L)
     startDelay = idx * 75L
     repeatCount = ValueAnimator.INFINITE
     repeatMode = ValueAnimator.REVERSE
    }
    anim.start()
    pulseAnimators += anim
   }
  } else {
   listOf(
    ObjectAnimator.ofFloat(orbHalo, View.SCALE_X, 0.98f, 1.04f).apply { duration = 2200; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE },
    ObjectAnimator.ofFloat(orbHalo, View.SCALE_Y, 0.98f, 1.04f).apply { duration = 2200; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE },
    ObjectAnimator.ofFloat(orbHalo, View.ALPHA, 0.55f, 0.85f).apply { duration = 2200; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE }
   ).forEach { it.start(); pulseAnimators += it }
   handsfreeDot.alpha = 1f
   eqBars.forEach { it.scaleY = 0.45f }
  }
 }
 private fun scheduleSilenceTick() {
  clock.removeCallbacks(silenceTick)
  clock.postDelayed(silenceTick, 250)
 }
 private fun enterConversationListeningIfReady() {
  if (voiceLoop.handsfreeEnabled && voiceLoop.inConversation && voiceLoop.mode == VoiceLoopState.Mode.DICTATING) {
   scheduleSilenceTick()
   status.text = if (voiceLoop.currentDictation.isBlank()) {
    "In gesprek: spreek je vervolgvraag in (stopt na 45s stilte), of zeg \"Stop\"."
   } else {
    "Ik luister… (verstuurt na 2s stilte)"
   }
  }
 }
 private fun syncBackgroundService() {
  val wantService = alive && voiceLoop.handsfreeEnabled &&  prefs.getBoolean("handsfree_background", true) &&
   checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
  val intent = android.content.Intent(this, VoiceLoopService::class.java)
  if (wantService) startForegroundService(intent) else stopService(intent)
 }
 private fun startLiveLoopIfReady() {
  val m = model ?: return
  if (!alive || !modelReady || !voiceLoop.handsfreeEnabled) return
  if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
  if (listening) return
  if (liveEngine == null) {
   liveEngine = LiveVoiceEngine(
    model = m,
    onPartial = { isGrammar, text ->
     ui {
      if (!voiceLoop.handsfreeEnabled || voiceEnrollActive) return@ui
      val now = android.os.SystemClock.elapsedRealtime()
      if (!isGrammar && voiceLoop.mode == VoiceLoopState.Mode.DICTATING) {
       voiceLoop.onDictationPartial(text, now)
       transcript.setText(voiceLoop.currentDictation)
      }
     }
    },
    onFinal = { _, _ -> },
    onError = { msg -> ui { voiceEnrollActive = false; status.text = msg; stopLiveLoop(stopService = true) } },
    speakerModel = speakerModel,
    onFinalWithSpeaker = { isGrammar, text, spk, frames ->
     ui {
      if (voiceEnrollActive) {
       if (spk != null && text.isNotBlank()) {
        voiceEnrollSamples += spk
        voiceEnrollStep++
        val total = voiceEnrollSentences.size
        if (voiceEnrollStep >= total) {
         val avg = VoiceMatch.averageProfile(voiceEnrollSamples)
         voiceEnrollActive = false
         voiceEnrollSamples.clear()
         stopEnrollAnimations()
         voiceEnrollOverlay.visibility = View.GONE
         if (avg != null) {
          voiceProfile = avg
          prefs.edit().putString("voice_match_profile", VoiceMatch.encode(avg)).apply()
          voiceMatchStatus.text = "Voice Match: actief (eigen stem herkend)"
          clearVoiceMatchBtn.isEnabled = true
          clearVoiceMatchBtn.alpha = 1f
          status.text = "Voice Match opgeslagen. Dit sprekerprofiel verandert de woordherkenning niet."
         } else {
          status.text = "Voice Match opslaan mislukt; probeer opnieuw."
         }
         liveEngine?.clearRecordedPcm()
         syncLiveEngineMode()
        } else {
         renderVoiceEnrollStep()
         voiceEnrollStatusPill.text = "Geregistreerd! Spreek de volgende zin…"
        }
       }
       return@ui
      }
      if (!voiceLoop.handsfreeEnabled || text.isBlank()) return@ui
      val now = android.os.SystemClock.elapsedRealtime()
      if (isGrammar) {
       val decision = VoiceMatch.evaluate(voiceProfile, spk)
       android.util.Log.i("HermesVoxVoiceMatch", decision.diagnostic(frames))
       if (!decision.accepted) {
        status.text = decision.feedback
        return@ui
       }
       if (voiceLoop.mode == VoiceLoopState.Mode.BARGE_IN_WATCH) {
        if (voiceProfile == null && !VoiceLoopParser.isStopCommand(text)) {
         return@ui
        }
        when (voiceLoop.onBargeSpeech(text, now)) {
         VoiceLoopState.BargeAction.STOP_SPEECH -> hardStop()
         VoiceLoopState.BargeAction.INTERRUPT_AND_LISTEN -> {
          stopSpeech()
          if (busy) stopActiveRunForFollowup()
          transcript.setText(voiceLoop.currentDictation)
          syncLiveEngineMode()
          scheduleSilenceTick()
          status.text = if (voiceLoop.currentDictation.isBlank()) {
           "Onderbroken. Spreek je aanvulling in (stopt na 45s stilte)…"
          } else {
           "Ik luister… (verstuurt na 2s stilte)"
          }
         }
         VoiceLoopState.BargeAction.NONE -> {}
        }
       } else if (voiceLoop.mode == VoiceLoopState.Mode.WAKE_STANDBY) {
        if (busy && VoiceLoopParser.isStopCommand(text)) {
         hardStop()
        } else if (voiceLoop.onWakeSpeech(text, now)) {
         transcript.setText(voiceLoop.currentDictation)
         syncLiveEngineMode()
         scheduleSilenceTick()
         status.text = if (voiceLoop.currentDictation.isBlank()) {
          "Ik luister… (stopt na 45s stilte)"
         } else {
          "Ik luister… (verstuurt na 2s stilte)"
         }
        }
       }
      } else if (voiceLoop.mode == VoiceLoopState.Mode.DICTATING) {
       if (voiceLoop.inConversation && voiceLoop.currentDictation.isBlank() && VoiceLoopParser.isStandaloneStopCommand(text)) {
        hardStop()
       } else {
        voiceLoop.onDictationFinal(text, now)
        transcript.setText(voiceLoop.currentDictation)
        if (voiceLoop.currentDictation.isNotBlank()) {
         status.text = "Ik luister… (verstuurt na 2s stilte)"
        }
       }
      }
     }
    }
   ).also {
    it.setWakePhrases(voiceLoop.wakePhrases)
    it.start(voiceLoop.mode != VoiceLoopState.Mode.DICTATING)
   }
  }
  syncLiveEngineMode()
  syncBackgroundService()
  if (voiceLoop.mode == VoiceLoopState.Mode.WAKE_STANDBY) {
   status.text = "Handsfree actief: zeg ${voiceLoop.wakePhrases.label} om te beginnen."
  } else {
   enterConversationListeningIfReady()
  }
 }
 private fun stopActiveRunForFollowup() {
  val rid = activeRunId
  val conn = connection()
  stopExecutor.execute {
   try {
    if (rid.isNotEmpty() && conn != null) client.stopRun(conn.first, conn.second, rid)
   } catch (_: Exception) {
   } finally {
    client.cancelActiveCall()
   }
  }
 }
 private fun hardStop() {
  pendingFollowup = null
  stopSpeech()
  cancelCapture()
  voiceLoop.stopConversation()
  syncLiveEngineMode()
  if (busy) {
   val rid = activeRunId
   val conn = connection()
   status.text = "Servertaak en spraak worden hard gestopt…"
   stopExecutor.execute {
    var serverStopped = false
    var stopAttempted = false
    try {
     if (rid.isNotEmpty() && conn != null) {
      stopAttempted = true
      client.stopRun(conn.first, conn.second, rid)
      serverStopped = true
     }
    } catch (_: Exception) {
    } finally {
     client.cancelActiveCall()
     ui {
      status.text = when {
       !stopAttempted -> "Spraak gestopt; actieve stream afgebroken."
       serverStopped -> "Servertaak en spraak gestopt."
       else -> "Spraak gestopt; serverstop mislukt."
      }
     }
    }
   }
  } else {
   status.text = "Spraak en gesprek gestopt."
  }
 }
 private fun stopLiveLoop(stopService: Boolean) {
  clock.removeCallbacks(silenceTick)
  voiceLoop.stopConversation()
  liveEngine?.stop()
  liveEngine = null
  if (stopService) stopService(android.content.Intent(this, VoiceLoopService::class.java))
 }
 private fun updateTalk() {
  talk.isEnabled = modelReady && foreground && !busy
  actionIcon(talk, if (listening) R.drawable.ic_done else R.drawable.ic_mic, 36)
  talk.text = ""
  talk.contentDescription = when {
   !modelReady -> "Nederlands model laden"
   listening -> "Klaar met spreken"
   else -> "Spreek lokaal met Hermes Vox"
  }
  syncListeningAnimations()
  syncAudioFocus()
 }
 private fun releaseCapture() {
  speech?.cancel(); speech?.shutdown(); speech = null
  recognizer?.close(); recognizer = null
 }
 private fun cancelCapture() {
  manualEngine?.stop(); manualEngine = null
  capture.cancel(); voiceGeneration++; listening = false; finishCapture = null
  transcript.isEnabled = true; updateTalk()
  voiceWorker.execute { releaseCapture() }
 }
 @Volatile private var voiceGeneration = 0L
 private fun startListening() {
  if (busy || !modelReady || !foreground || listening) return
  stopLiveLoop(stopService = false)
  stopSpeech()
  if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
   if (!permissionPending) { permissionPending = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
   return
  }
  tts?.stop()
  if ((prefs.getBoolean("whisper_stt", true) || prefs.getBoolean("correction_opt_in", false)) && model != null) {
   val id = capture.start()
   listening = true; transcript.isEnabled = false; updateTalk()
   status.text = "Luisteren (Whisper)… Tik op vinkje om af te ronden."
   var voskParts = ""
   manualEngine?.stop()
   manualEngine = LiveVoiceEngine(
    checkNotNull(model),
    onPartial = { _, partial ->
     ui {
      if (capture.accept(id, "") != null && partial.isNotBlank()) {
       val preview = listOf(voskParts, partial).filter { it.isNotBlank() }.joinToString(" ")
       transcript.setText(preview)
      }
     }
    },
    onFinal = { _, final ->
     ui {
      if (capture.accept(id, "") != null && final.isNotBlank()) {
       voskParts = listOf(voskParts, final).filter { it.isNotBlank() }.joinToString(" ")
       transcript.setText(voskParts)
      }
     }
    },
    onError = { msg ->
     ui {
      if (capture.accept(id, "") != null) {
       manualEngine?.stop()
       cancelCapture()
       status.text = msg
      }
     }
    }
   ).also { it.start(initialGrammarMode = false) }
   finishCapture = {
    if (capture.accept(id, "") != null) {
     talk.isEnabled = false
     status.text = "Whisper verwerkt spraak…"
     val engine = manualEngine
     val fallback = transcript.text.toString().trim()
     executor.execute {
      engine?.stop()
      val pcm = engine?.consumeRecordedPcm() ?: ByteArray(0)
      val conn = connection()
      val refined = if (prefs.getBoolean("whisper_stt", true) && conn != null && pcm.size >= 1600) {
      	WhisperClient.transcribeOrFallback(pcm, fallback) {
      		WhisperClient.transcribeWav(conn.first, conn.second, it, language = currentLanguage.code)
      	}
      } else fallback
      ui {
      	if (!alive || capture.accept(id, "") == null) return@ui
      	saveCorrection(pcm, refined, if (currentLanguage == AppLanguage.PAP) "mms-1b-pap" else if (prefs.getBoolean("whisper_stt", true) && refined != fallback) "whisper-small-unversioned" else "vosk-nl-0.22", true)
      	cancelCapture()
       if (refined.isNotBlank()) transcript.setText(refined)
       status.text = "Bewerk transcript en kies Verstuur"
       if (voiceLoop.handsfreeEnabled) startLiveLoopIfReady()
      }
     }
    }
   }
   return
  }
  val id = capture.start()
  val generation = ++voiceGeneration
  listening = true; transcript.isEnabled = false; updateTalk()
  status.text = "Luisteren met Vosk… Kies Spreek / klaar om te bewerken (max. 60 seconden)."
  fun current() = capture.accept(id, "") != null
  fun result(json: String) {
   if (!current()) return
   try {
    val text = capture.accept(id, JSONObject(json).optString("text")) ?: return
    if (text.isNotBlank()) transcript.setText(text)
   } catch (_: Exception) { status.text = "Ongeldig lokaal spraakresultaat; geen verzending." }
  }
  fun finished() {
   if (!current()) return
   cancelCapture(); status.text = "Bewerk transcript en kies Verstuur"
  }
  val listener = object : RecognitionListener {
   override fun onResult(hypothesis: String) { result(hypothesis) }
   override fun onFinalResult(hypothesis: String) { result(hypothesis); finished() }
   override fun onPartialResult(hypothesis: String) {} // Never overwrite editable text with partials.
   override fun onError(exception: Exception) {
    if (current()) { cancelCapture(); status.text = "Lokale microfoon/spraakfout; alleen typen. Geen cloudfallback." }
   }
   override fun onTimeout() {
    if (!current()) return
    voiceWorker.execute {
     // Vosk timeout does not return its pending final utterance itself.
     if (generation != voiceGeneration) return@execute
     val final = recognizer?.finalResult ?: "{}"
     ui { result(final); finished() }
    }
   }
  }
  finishCapture = {
   if (current()) {
    talk.isEnabled = false; status.text = "Lokale herkenning afronden…"
    voiceWorker.execute { speech?.stop() } // delivers onFinalResult; cancellation fences queued callbacks.
   }
  }
  voiceWorker.execute {
   if (generation != voiceGeneration) return@execute
   try {
    releaseCapture()
    recognizer = Recognizer(checkNotNull(model), 16000f)
    speech = SpeechService(recognizer, 16000f)
    if (generation != voiceGeneration) { releaseCapture(); return@execute }
    check(speech!!.startListening(listener, 60000))
   } catch (e: Exception) {
    releaseCapture(); ui { listener.onError(e) }
   }
  }
 }
 override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
  super.onRequestPermissionsResult(requestCode, permissions, grantResults)
  if (requestCode == 1) {
   permissionPending = false
   status.text = if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) "Microfoon toegestaan. Kies Spreek om lokaal te beginnen." else "Microfoon niet toegestaan; typen blijft mogelijk."
   updateTalk()
  }
 }
 private fun submit() {
  if (!sessions.canSend) return
  val (base, credential) = connection() ?: return
  val id = sessions.id; val message = transcript.text.toString().trim()
  if (message.isEmpty()) { status.text = "Transcript vereist"; return }
  val ticket = sessions.begin(SessionState.Operation.RUN) ?: return
  activeRunId = ""
  cancelCapture(); stopSpeech()
  voiceLoop.setRunActive(true, android.os.SystemClock.elapsedRealtime())
  syncLiveEngineMode()
  refreshSessionControls(); answer.clear(); approvalPending = false
  history.addUser(message); renderChat()
  run.start(android.os.SystemClock.elapsedRealtime()); clock.removeCallbacks(tick); tick.run()
  val allowBackground = voiceLoop.handsfreeEnabled && prefs.getBoolean("handsfree_background", true)
  if (!foreground && !allowBackground) stopSpeech()
  status.text = if (voiceLoop.handsfreeEnabled && voiceLoop.inConversation) {
   "Hermes werkt; zeg \"Stop\" om te stoppen of \"Wacht\" voor aanvulling."
  } else {
   "Hermes werkt; Stop stopt spraak en servertaak."
  }
  executor.execute {
   try {
    client.chat(base, credential, id, message, { newId -> ui { if (sessions.updateId(ticket, newId)) { persistSession(); refreshSessionControls() } } }) { event, json ->
     ui {
      if (!sessions.accepts(ticket)) return@ui
      val rid = json.optString("run_id")
      if (rid.isNotEmpty()) activeRunId = rid
      val chunks = run.event(event, when (event) { "assistant.delta" -> json.optString("delta"); "assistant.completed" -> json.optString("content"); else -> "" }, json.optString("tool_name"))
      when (event) {
       "assistant.delta" -> { val d = json.optString("delta"); answer.append(d); history.appendAssistantDelta(d); renderChat() }
       "assistant.completed" -> { val c = json.optString("content"); answer.clear(); answer.append(c); history.completeAssistant(c); renderChat(); val effectiveId = json.optString("session_id"); if (effectiveId.isNotEmpty() && sessions.updateId(ticket, effectiveId)) { persistSession(); refreshSessionControls() } }
       "approval.request" -> { approvalPending = true; pendingFollowup = null; stopSpeech(); voiceLoop.stopConversation(); syncLiveEngineMode(); status.text = "Goedkeuring vereist. Open de vertrouwde Hermes-interface; Vox keurt niets goed." }
       "tool.failed" -> stopSpeech()
       "run.failed", "run.cancelled", "error" -> { stopSpeech(); status.text = "Gatewaytaak mislukt/gestopt; controleer sessie in Hermes" }
      }
      progress.text = run.progress(android.os.SystemClock.elapsedRealtime())
      speak(chunks)
     }
    }
   } catch (e: Exception) {
    android.util.Log.w("HermesVox", "Chat transport failed (${e.javaClass.simpleName})")
    ui { if (sessions.accepts(ticket)) { stopSpeech(); run.event("error"); status.text = "Verbinding/stream mislukt. Controleer bestaande sessie vóór opnieuw verzenden." } }
   }
   finally { ui {
    if (sessions.accepts(ticket)) activeRunId = ""
    if (!sessions.finish(ticket, true)) return@ui
    refreshSessionControls()
    run.finish(android.os.SystemClock.elapsedRealtime()); clock.removeCallbacks(tick)
    progress.text = run.progress(android.os.SystemClock.elapsedRealtime())
    val queued = pendingFollowup
    if (queued != null && alive) {
     pendingFollowup = null
     transcript.setText(queued)
     submit()
     return@ui
    }
    voiceLoop.setRunActive(false, android.os.SystemClock.elapsedRealtime())
    syncLiveEngineMode()
    enterConversationListeningIfReady()
   } }
  }
 }
 private fun ui(action: ()->Unit) { runOnUiThread { if (alive) action() } }
 override fun onStart() {
  super.onStart()
  foreground = true
  updateTalk()
  if (voiceLoop.handsfreeEnabled && modelReady) startLiveLoopIfReady()
 }
 override fun onStop() {
  foreground = false
  val keepBackground = voiceLoop.handsfreeEnabled && prefs.getBoolean("handsfree_background", true)
  if (!keepBackground) {
   cancelCapture()
   stopSpeech()
   stopLiveLoop(stopService = true)
  }
  super.onStop()
 }
 override fun onDestroy() {
     PapOfflineController.detach()
  clock.removeCallbacks(correctionCleanup)
  correctionPlayer?.release(); java.io.File(cacheDir, "correction-preview.wav").delete()
  correctionWorker.shutdownNow()
  pulseAnimators.forEach { it.cancel() }
  enrollAnimators.forEach { it.cancel() }
  stopSpeech(); clock.removeCallbacks(tick); clock.removeCallbacks(silenceTick)
  alive = false; capture.cancel(); voiceGeneration++
  stopLiveLoop(stopService = true)
  syncAudioFocus()
  client.cancel(); executor.shutdownNow(); stopExecutor.shutdownNow(); tts?.shutdown()
  // Queue close behind initialization/capture operations; never close a model in use.
  voiceWorker.execute { releaseCapture(); model?.close(); model = null; speakerModel?.close(); speakerModel = null; modelHome.deleteRecursively() }
  voiceWorker.shutdown()
  super.onDestroy()
 }
}
