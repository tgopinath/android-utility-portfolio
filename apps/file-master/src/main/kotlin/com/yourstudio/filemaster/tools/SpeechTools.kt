package com.yourstudio.filemaster.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.filemaster.data.FileDatabase
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.data.SavedTextEntity
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.BreakIterator
import java.util.Locale
import javax.inject.Inject

// ================================================================ 84 Text to Speech

sealed interface Speech {
    data object Idle : Speech
    data class Speaking(val part: Int, val parts: Int) : Speech
    data class Paused(val part: Int, val parts: Int) : Speech
}

/** Splits text into sentence-sized pieces (each under the engine's input limit) so playback can pause and resume. */
internal fun speechChunks(text: String, locale: Locale, max: Int = 3000): List<String> {
    val it = BreakIterator.getSentenceInstance(locale).apply { setText(text) }
    val out = mutableListOf<String>()
    var start = it.first(); var end = it.next()
    while (end != BreakIterator.DONE) {
        var s = text.substring(start, end).trim()
        while (s.length > max) { out += s.take(max); s = s.drop(max) }
        if (s.isNotEmpty()) out += s
        start = end; end = it.next()
    }
    return out
}

@HiltViewModel
class TtsViewModel @Inject constructor(@ApplicationContext private val context: Context, val output: OutputStore) : WorkViewModel() {
    val ready = MutableStateFlow<Boolean?>(null)
    val speech = MutableStateFlow<Speech>(Speech.Idle)
    val languages = MutableStateFlow<List<Locale>>(emptyList())
    private var chunks: List<String> = emptyList()
    private var params = Triple(1f, 1f, null as Voice?)
    private var pendingFile: CompletableDeferred<Boolean>? = null

    private val tts: TextToSpeech = TextToSpeech(context) { status ->
        val ok = status == TextToSpeech.SUCCESS
        ready.value = ok
        if (ok) languages.value = runCatching { engine.availableLanguages?.toList() }.getOrNull().orEmpty().sortedBy { it.displayName }
            .ifEmpty { listOf(Locale.getDefault(), Locale.US, Locale.UK, Locale.forLanguageTag("hi-IN")) }
    }
    private val engine get() = tts

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                when {
                    id == "file" -> pendingFile?.complete(true)
                    id?.startsWith("part-") == true -> viewModelScope.launch {
                        val s = speech.value as? Speech.Speaking ?: return@launch
                        val next = s.part + 1
                        if (next < chunks.size) { speech.value = Speech.Speaking(next, chunks.size); speakPart(next) } else speech.value = Speech.Idle
                    }
                }
            }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { if (id == "file") pendingFile?.complete(false) else viewModelScope.launch { speech.value = Speech.Idle } }
            override fun onError(id: String?, errorCode: Int) { if (id == "file") pendingFile?.complete(false) else viewModelScope.launch { speech.value = Speech.Idle } }
            override fun onStop(id: String?, interrupted: Boolean) {}
        })
    }

    fun voices(locale: Locale): List<Voice> = runCatching { tts.voices.orEmpty().filter { it.locale.language == locale.language && it.locale.country == locale.country && !it.features.contains("notInstalled") } }
        .getOrDefault(emptyList()).sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))

    /** LANG_MISSING_DATA / LANG_NOT_SUPPORTED are negative. */
    fun languageStatus(locale: Locale): Int = tts.isLanguageAvailable(locale)

    private fun configure(locale: Locale, voice: Voice?, rate: Float, pitch: Float) {
        tts.language = locale
        if (voice != null) tts.voice = voice
        tts.setSpeechRate(rate); tts.setPitch(pitch)
        params = Triple(rate, pitch, voice)
    }

    private fun speakPart(i: Int) { tts.speak(chunks[i], TextToSpeech.QUEUE_FLUSH, null, "part-$i") }

    fun play(text: String, locale: Locale, voice: Voice?, rate: Float, pitch: Float) {
        configure(locale, voice, rate, pitch)
        chunks = speechChunks(text, locale)
        if (chunks.isEmpty()) return
        speech.value = Speech.Speaking(0, chunks.size); speakPart(0)
    }
    /** Stops mid-sentence; Resume restarts that sentence. */
    fun pause() { (speech.value as? Speech.Speaking)?.let { speech.value = Speech.Paused(it.part, it.parts); tts.stop() } }
    fun resume() { (speech.value as? Speech.Paused)?.let { speech.value = Speech.Speaking(it.part, it.parts); speakPart(it.part) } }
    fun stop() { speech.value = Speech.Idle; tts.stop() }

    val maxLength: Int get() = TextToSpeech.getMaxSpeechInputLength()

    /** Writes the speech to a WAV file through the engine; some engines can't, and that's reported. */
    fun save(text: String, locale: Locale, voice: Voice?, rate: Float, pitch: Float) {
        configure(locale, voice, rate, pitch)
        launchWork("Saving audio…") {
            val out = output.newFile("Speech.wav")
            val done = CompletableDeferred<Boolean>().also { pendingFile = it }
            val r = tts.synthesizeToFile(text, Bundle(), out, "file")
            if (r != TextToSpeech.SUCCESS || !done.await() || out.length() == 0L) throw java.io.IOException("This phone's speech engine couldn't save audio. Playback still works.")
            Work.Done(listOf(out), "audio/wav", "Audio saved · ${Sizes.format(out.length())}")
        }
    }

    override fun onCleared() { tts.stop(); tts.shutdown() }
}

@Composable
internal fun TtsScreen(host: ToolHost, vm: TtsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val ready by vm.ready.collectAsStateWithLifecycle()
    val langs by vm.languages.collectAsStateWithLifecycle()
    val speech by vm.speech.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var langTag by rememberSaveable { mutableStateOf(Locale.getDefault().toLanguageTag()) }
    var voiceName by rememberSaveable { mutableStateOf<String?>(null) }
    var rate by rememberSaveable { mutableFloatStateOf(1f) }
    var pitch by rememberSaveable { mutableFloatStateOf(1f) }
    val locale = Locale.forLanguageTag(langTag)

    ToolBody("Have text read aloud with your phone's speech engine, and save it as an audio file.") {
        when (ready) {
            null -> Text("Starting the speech engine…", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            false -> PortfolioCard(Modifier.fillMaxWidth()) {
                InfoBanner("No text-to-speech engine is available. Install or enable one (for example Speech Services by Google) in system settings.", tone = BannerTone.Error)
                TertiaryButton("Open speech settings", { context.startSafely(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), host) })
            }
            true -> {
                InputField(text, { text = it }, "Text", singleLine = false, minLines = 5, supporting = "${text.length} characters")
                val options = (langs + locale).distinctBy { it.toLanguageTag() }
                DropdownPicker(options, options.first { it.toLanguageTag() == langTag }, "Language", { it.displayName }, { langTag = it.toLanguageTag(); voiceName = null })
                val status = vm.languageStatus(locale)
                if (status < TextToSpeech.LANG_AVAILABLE) PortfolioCard(Modifier.fillMaxWidth()) {
                    InfoBanner(if (status == TextToSpeech.LANG_MISSING_DATA) "Voice data for ${locale.displayName} isn't installed yet." else "${locale.displayName} isn't supported by this speech engine.", tone = BannerTone.Warning)
                    if (status == TextToSpeech.LANG_MISSING_DATA) TertiaryButton("Install voice data", { context.startSafely(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), host) })
                }
                val voices = remember(langTag, ready) { vm.voices(locale) }
                if (voices.size > 1) DropdownPicker(listOf<Voice?>(null) + voices, voices.firstOrNull { it.name == voiceName }, "Voice",
                    { v -> v?.let { "Voice ${voices.indexOf(it) + 1}" + if (it.isNetworkConnectionRequired) " (online)" else "" } ?: "Default" }, { voiceName = it?.name })
                Text("Speed ${"%.1f".format(rate)}×", style = MaterialTheme.typography.labelLarge)
                Slider(rate, { rate = it }, valueRange = 0.5f..2f, steps = 14)
                Text("Pitch ${"%.1f".format(pitch)}", style = MaterialTheme.typography.labelLarge)
                Slider(pitch, { pitch = it }, valueRange = 0.5f..2f, steps = 14)
                val voice = voices.firstOrNull { it.name == voiceName }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (val s = speech) {
                        Speech.Idle -> PrimaryButton("Play", { vm.play(text, locale, voice, rate, pitch) }, Modifier.weight(1f), enabled = text.isNotBlank())
                        is Speech.Speaking -> { SecondaryButton("Pause", vm::pause, Modifier.weight(1f)); SecondaryButton("Stop", vm::stop, Modifier.weight(1f)) }
                        is Speech.Paused -> { PrimaryButton("Resume", vm::resume, Modifier.weight(1f)); SecondaryButton("Stop", vm::stop, Modifier.weight(1f)) }
                    }
                }
                (speech as? Speech.Speaking)?.let { Text("Reading part ${it.part + 1} of ${it.parts}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary) }
                SecondaryButton("Save as audio file", { vm.save(text, locale, voice, rate, pitch) }, Modifier.fillMaxWidth(), enabled = text.isNotBlank() && text.length <= vm.maxLength && work !is Work.Running)
                if (text.length > vm.maxLength) InfoBanner("Saving audio works for up to ${vm.maxLength} characters at a time.", tone = BannerTone.Warning)
                Text("Voices marked “online” send the text to the speech engine's service; others work on the phone.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}

// ================================================================ 85 Speech to Text

/** Languages to offer; the speech service decides which it actually supports. */
internal val SttLanguages = listOf("", "en-IN", "en-US", "en-GB", "hi-IN", "ta-IN", "te-IN", "kn-IN", "ml-IN", "mr-IN", "bn-IN", "gu-IN", "pa-IN", "ur-IN",
    "es-ES", "fr-FR", "de-DE", "pt-BR", "ar-SA", "id-ID", "ja-JP", "ko-KR", "zh-CN")

@HiltViewModel
class SttViewModel @Inject constructor(@ApplicationContext private val context: Context, private val db: FileDatabase) : WorkViewModel() {
    val listening = MutableStateFlow(false)
    val partial = MutableStateFlow("")
    val transcript = MutableStateFlow("")
    val error = MutableStateFlow<String?>(null)
    val saved = db.dao().texts("speech").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private var recognizer: SpeechRecognizer? = null
    private var request: Intent? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun setTranscript(t: String) { transcript.value = t }

    /** Keeps listening across pauses until Stop: each finished phrase is appended to the transcript. */
    fun start(langTag: String, preferOffline: Boolean) {
        stop()
        error.value = null
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        if (langTag.isNotEmpty()) intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        request = intent
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply { setRecognitionListener(listener) }
        listening.value = true
        recognizer?.startListening(intent)
    }

    fun stop() {
        listening.value = false
        partial.value = ""
        recognizer?.let { runCatching { it.stopListening(); it.destroy() } }
        recognizer = null
    }

    private fun again() { if (listening.value) request?.let { r -> recognizer?.startListening(r) } }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(b: Bundle?) { partial.value = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty() }
        override fun onResults(b: Bundle?) {
            val best = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            if (best.isNotEmpty()) transcript.value = listOf(transcript.value.trimEnd(), best).filter { it.isNotEmpty() }.joinToString(" ")
            partial.value = ""
            again()
        }
        override fun onError(code: Int) {
            partial.value = ""
            when (code) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> again() // a pause, keep going
                else -> {
                    error.value = when (code) {
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "No connection. Turn on “Prefer offline” if your phone has the offline language installed."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
                        SpeechRecognizer.ERROR_AUDIO -> "The microphone couldn't be used — another app may be using it."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The speech service is busy. Try again."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "That language isn't available on this phone's speech service."
                        else -> "Speech recognition stopped (code $code)."
                    }
                    stop()
                }
            }
        }
    }

    fun save(title: String, lang: String) = viewModelScope.launch {
        db.dao().upsertText(SavedTextEntity(kind = "speech", title = title.ifBlank { transcript.value.take(40) }, text = transcript.value, language = lang, at = System.currentTimeMillis()))
    }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteText(id) }

    override fun onCleared() = stop()
}

@Composable
internal fun SttScreen(host: ToolHost, vm: SttViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val listening by vm.listening.collectAsStateWithLifecycle()
    val partial by vm.partial.collectAsStateWithLifecycle()
    val transcript by vm.transcript.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    var lang by rememberSaveable { mutableStateOf("") }
    var offline by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var micGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var refused by remember { mutableStateOf(false) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> micGranted = ok; refused = !ok; if (ok) vm.start(lang, offline) }
    OnResume { micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }

    ToolBody("Speak and see it typed. Edit the transcript, then copy or save it.") {
        PortfolioCard(Modifier.fillMaxWidth()) {
            Text("Good to know", style = MaterialTheme.typography.titleSmall)
            Text("Recognition is done by your phone's speech service (usually Google's). Depending on your phone and language, your voice may be sent to that service to be transcribed — turn on “Prefer offline” to keep it on the phone where an offline language is installed. " +
                "Accuracy depends on the language, accent and background noise, and some languages aren't available on every phone. Audio isn't saved by File Master.",
                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        if (!vm.available) InfoBanner("No speech recognition service is available on this phone.", tone = BannerTone.Error)
        else {
            DropdownPicker(SttLanguages, lang, "Language", { if (it.isEmpty()) "Phone default" else Locale.forLanguageTag(it).displayName }, { lang = it })
            SwitchRow("Prefer offline", offline, { offline = it }, supporting = "Uses on-phone recognition when it's available for the language")
            if (refused) InfoBanner("Microphone permission was refused. You can allow it in app settings.", tone = BannerTone.Warning)
            if (listening) PrimaryButton("Stop", vm::stop)
            else PrimaryButton("Start speaking", { if (micGranted) vm.start(lang, offline) else askMic.launch(Manifest.permission.RECORD_AUDIO) })
            if (listening) Text(if (partial.isBlank()) "Listening…" else "… $partial", style = MaterialTheme.typography.bodyLarge, color = Portfolio.colors.primary)
            error?.let { InfoBanner(it, tone = BannerTone.Error) }
        }
        InputField(transcript, vm::setTranscript, "Transcript", singleLine = false, minLines = 6, supporting = "You can edit this")
        if (transcript.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Copy", { host.copy("Transcript", transcript) }, Modifier.weight(1f))
                SecondaryButton("Share", { host.share(transcript) }, Modifier.weight(1f))
                SecondaryButton("Clear", { vm.setTranscript("") }, Modifier.weight(1f))
            }
            InputField(title, { title = it }, "Title (optional)")
            PrimaryButton("Save transcript", { vm.save(title, lang); title = ""; host.toast("Saved") })
        }
        if (saved.isNotEmpty()) {
            SectionTitle("Saved transcripts")
            saved.forEach { t ->
                ItemCard({ vm.setTranscript(t.text) }) {
                    TitleBlock(t.title, dateTime(t.at) + " · " + t.text.take(60))
                    IconButton(onClick = { vm.delete(t.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${t.title}") }
                }
            }
        }
    }
}
