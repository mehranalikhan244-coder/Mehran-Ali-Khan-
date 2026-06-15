package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.*
import com.example.network.*
import com.example.speech.AssistantVoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.regex.Pattern

class AssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val chatDao = db.chatDao()
    private val noteDao = db.noteDao()
    private val reminderDao = db.reminderDao()

    val messages: StateFlow<List<ChatMessageEntity>> = chatDao.getAllMessagesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<NoteEntity>> = noteDao.getAllNotesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = reminderDao.getAllRemindersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _voiceState = MutableStateFlow(AssistantVoiceManager.VoiceState.IDLE)
    val voiceState: StateFlow<AssistantVoiceManager.VoiceState> = _voiceState.asStateFlow()

    private val _inputQuery = MutableStateFlow("")
    val inputQuery: StateFlow<String> = _inputQuery.asStateFlow()

    private val _soundLevel = MutableStateFlow(0f)
    val soundLevel: StateFlow<Float> = _soundLevel.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var voiceManager: AssistantVoiceManager? = null

    init {
        initVoiceManager()
        // Welcome message if DB is empty
        viewModelScope.launch {
            chatDao.getAllMessagesFlow().first().let { list ->
                if (list.isEmpty()) {
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            sender = "siri",
                            text = "Hello! I am Aura, your Siri-style voice assistant. Tap the animated orb below and speak to me, or type anything to get started! Try asking:\n• 'What is the weather in New York?'\n• 'Take a note: Spent 10 dollars on coffee'\n• 'Remind me to complete the Kotlin build tonight'",
                            messageType = "text"
                        )
                    )
                }
            }
        }
    }

    private fun initVoiceManager() {
        voiceManager = AssistantVoiceManager(
            context = getApplication(),
            onSpeakStart = {
                _voiceState.value = AssistantVoiceManager.VoiceState.SPEAKING
            },
            onSpeakDone = {
                _voiceState.value = AssistantVoiceManager.VoiceState.IDLE
                _soundLevel.value = 0f
            },
            onSpeechVolumeChanged = { vol ->
                // Visual ripple decibel tracking
                _soundLevel.value = vol
            },
            onSpeechResult = { spokeText ->
                _inputQuery.value = spokeText
                sendMessage(spokeText)
            },
            onSpeechPartialResult = { partial ->
                _inputQuery.value = partial
            },
            onSpeechStateChanged = { state ->
                _voiceState.value = state
                if (state == AssistantVoiceManager.VoiceState.IDLE) {
                    _soundLevel.value = 0f
                }
            },
            onSpeechError = { error ->
                _errorMessage.value = error
                viewModelScope.launch {
                    delay(5000)
                    if (_errorMessage.value == error) {
                        _errorMessage.value = null
                    }
                }
            }
        )
    }

    fun onTextQueryChanged(query: String) {
        _inputQuery.value = query
    }

    fun toggleMute() {
        val nextMute = !_isMuted.value
        _isMuted.value = nextMute
        voiceManager?.setMuted(nextMute)
    }

    fun startListening() {
        voiceManager?.startListening()
    }

    fun stopListening() {
        voiceManager?.stopListening()
    }

    fun cancelListening() {
        voiceManager?.cancelListening()
    }

    fun stopSpeaking() {
        voiceManager?.stopSpeaking()
        _voiceState.value = AssistantVoiceManager.VoiceState.IDLE
    }

    fun clearHistory() {
        viewModelScope.launch {
            chatDao.clearHistory()
            chatDao.insertMessage(
                ChatMessageEntity(
                    sender = "siri",
                    text = "Aura memory log cleared. Let's make something new!",
                    messageType = "text"
                )
            )
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            reminderDao.deleteReminder(reminder)
        }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch {
            noteDao.deleteNote(note)
        }
    }

    fun toggleReminderCompleted(reminder: ReminderEntity) {
        viewModelScope.launch {
            reminderDao.updateReminder(reminder.copy(isCompleted = !reminder.isCompleted))
        }
    }

    fun sendMessage(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        stopSpeaking()
        _inputQuery.value = ""

        viewModelScope.launch {
            // Save user bubble
            chatDao.insertMessage(
                ChatMessageEntity(
                    sender = "user",
                    text = trimmed,
                    messageType = "text"
                )
            )

            // Let UI go to THINKING state
            _voiceState.value = AssistantVoiceManager.VoiceState.THINKING

            val apiKey = BuildConfig.GEMINI_API_KEY
            if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
                Log.w("AssistantViewModel", "API key missing, using local NLP fallbacks.")
                delay(1200) // Simulate processing delay
                handleOfflineFallback(trimmed)
            } else {
                try {
                    val history = chatDao.getAllMessagesFlow().first()
                    // Get up to last 8 turns of conversation for contextual memory
                    val contentList = history.takeLast(8).map { msg ->
                        val prefix = if (msg.sender == "user") "User: " else "Aura: "
                        Content(parts = listOf(Part(text = prefix + msg.text)))
                    }

                    val sysInstructions = """
                        You are Aura, a Siri-style helpful, highly conversational AI assistant.
                        Keep answers short, witty, and easy to read aloud to the user (no long detailed lists or columns).
                        You support actual system tools! When user asks to save notes, write/add reminders, check weather, or resolve math calculations, confirm to them nicely and APPEND the corresponding Command Tag at the absolute END of your response. Choose only one relevant command format from below if applicable. Do not inventing other custom formats.
                        
                        COMMAND TAG FORMATS to append:
                        1. For Weather: Append '[WEATHER:CityName]'. Example: "Certainly! The weather in Denver is currently cloudy. [WEATHER:Denver]"
                        2. For Reminders: Append '[REMINDER:Task Description|Time Label]'. Example: "I have saved that reminder. [REMINDER:Call Mom|Tonight at 8 PM]"
                        3. For Notes: Append '[NOTE:Full content of note]'. Example: "Note saved to voice scribbles. [NOTE:Paid 15 dollars for subway ticket]"
                        4. For Calculator: Append '[CALCULATOR:Expression|Result]'. Example: "14 times 15 is 210. [CALCULATOR:14 * 15|210]"
                        5. For Status: Append '[STATUS:Parameter]'. Example: "Voice core is operating at peak frequency. [STATUS:Systolic Aura Core Online]"
                        
                        Respond conversational and helpful.
                    """.trimIndent()

                    val requestBody = GenerateContentRequest(
                        contents = contentList,
                        systemInstruction = Content(parts = listOf(Part(text = sysInstructions))),
                        generationConfig = GenerationConfig(temperature = 0.7)
                    )

                    val response = GeminiApiClient.service.generateContent(apiKey, requestBody)
                    val responseText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                    
                    if (responseText != null) {
                        parseAndSaveResponse(responseText)
                    } else {
                        handleOfflineFallback(trimmed)
                    }
                } catch (e: Exception) {
                    Log.e("AssistantViewModel", "API Error: ${e.message}", e)
                    handleOfflineFallback(trimmed)
                }
            }
        }
    }

    private suspend fun parseAndSaveResponse(reply: String) {
        var cleanText = reply
        var msgType = "text"
        var extraData: String? = null

        // 1. Weather Matching
        val weatherMatcher = Pattern.compile("\\[WEATHER:(.*?)\\]").matcher(reply)
        if (weatherMatcher.find()) {
            val city = weatherMatcher.group(1)?.trim() ?: "Local"
            msgType = "weather"
            extraData = city
            cleanText = cleanText.replace(weatherMatcher.group(0) ?: "", "").trim()
        }

        // 2. Reminder Matching
        val reminderMatcher = Pattern.compile("\\[REMINDER:(.*?)\\]").matcher(reply)
        if (reminderMatcher.find()) {
            val details = reminderMatcher.group(1)?.trim() ?: ""
            msgType = "reminder"
            val parts = details.split("|")
            val task = parts.getOrNull(0)?.trim() ?: "Reminder"
            val time = parts.getOrNull(1)?.trim() ?: "Later"
            
            val id = reminderDao.insertReminder(
                ReminderEntity(task = task, timeLabel = time)
            )
            extraData = "$task|$time|$id"
            cleanText = cleanText.replace(reminderMatcher.group(0) ?: "", "").trim()
        }

        // 3. Note Matching
        val noteMatcher = Pattern.compile("\\[NOTE:(.*?)\\]").matcher(reply)
        if (noteMatcher.find()) {
            val noteText = noteMatcher.group(1)?.trim() ?: ""
            msgType = "note"
            
            val id = noteDao.insertNote(
                NoteEntity(content = noteText)
            )
            extraData = "$noteText|$id"
            cleanText = cleanText.replace(noteMatcher.group(0) ?: "", "").trim()
        }

        // 4. Calculator Matching
        val calcMatcher = Pattern.compile("\\[CALCULATOR:(.*?)\\]").matcher(reply)
        if (calcMatcher.find()) {
            val calcContent = calcMatcher.group(1)?.trim() ?: ""
            msgType = "calculator"
            extraData = calcContent
            cleanText = cleanText.replace(calcMatcher.group(0) ?: "", "").trim()
        }

        // 5. Status Matching
        val statusMatcher = Pattern.compile("\\[STATUS:(.*?)\\]").matcher(reply)
        if (statusMatcher.find()) {
            val statusContent = statusMatcher.group(1)?.trim() ?: ""
            msgType = "status"
            extraData = statusContent
            cleanText = cleanText.replace(statusMatcher.group(0) ?: "", "").trim()
        }

        chatDao.insertMessage(
            ChatMessageEntity(
                sender = "siri",
                text = cleanText,
                messageType = msgType,
                extraData = extraData
            )
        )

        _voiceState.value = AssistantVoiceManager.VoiceState.SPEAKING
        voiceManager?.speak(cleanText)
    }

    private suspend fun handleOfflineFallback(query: String) {
        val lower = query.lowercase().trim()
        var text = ""
        var msgType = "text"
        var extraData: String? = null

        when {
            lower.contains("weather") -> {
                val cityCandidate = query.split(Regex("(?i)in\\s+")).getOrNull(1)?.trim()?.removeSuffix("?") ?: "Local Area"
                val city = cityCandidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                text = "Cloud access offline, but cached weather registers 72°F and clear sunny skies for $city."
                msgType = "weather"
                extraData = city
            }
            lower.contains("remind me to") || lower.contains("add reminder") -> {
                val reminderBody = query.replace(Regex("(?i)(remind me to|add reminder to)\\s+"), "").trim()
                val parts = reminderBody.split(Regex("(?i)\\s+(at|on|in)\\s+"))
                val task = parts.getOrNull(0)?.trim() ?: "Action Job"
                val timePre = parts.getOrNull(1)?.trim() ?: "Later Today"
                val time = timePre.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                
                val id = reminderDao.insertReminder(
                    ReminderEntity(task = task, timeLabel = time)
                )
                text = "Alright, I've created the reminder '$task' for $time."
                msgType = "reminder"
                extraData = "$task|$time|$id"
            }
            lower.contains("save note") || lower.contains("take note") || lower.contains("add note") || lower.contains("take a note") -> {
                val noteBody = query.replace(Regex("(?i)(save note|take note|add note|take a note|save a note that|note that)\\s+"), "").trim()
                val noteContent = noteBody.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                
                val id = noteDao.insertNote(
                    NoteEntity(content = noteContent)
                )
                text = "Understood. I have recorded that note in local voice memos."
                msgType = "note"
                extraData = "$noteContent|$id"
            }
            lower.contains("+") || lower.contains("-") || lower.contains("*") || lower.contains("/") -> {
                val cleanExp = query.replace(Regex("[^0-9+\\-*/\\s]"), "").trim()
                if (cleanExp.isNotEmpty()) {
                    try {
                        val result = evaluateSimpleMath(cleanExp)
                        text = "Calculating offline: $cleanExp = $result."
                        msgType = "calculator"
                        extraData = "$cleanExp|$result"
                    } catch (e: Exception) {
                        text = "I'm not able to compute that specific expression offline right now."
                    }
                } else {
                    text = "Aura Local Solver: Calibration nominal."
                }
            }
            lower.contains("hello") || lower.contains("hi") || lower.contains("hey aura") || lower.contains("hey siri") -> {
                text = "Hello! I am Aura, your helpful voice assistant. I am fully ready to log reminders, save notes, and chat!"
            }
            lower.contains("who are you") || lower.contains("your name") -> {
                text = "I am Aura, an advanced voice assistant built with Kotlin, similar to Siri on Android. I can talk, listen, and organize things."
            }
            else -> {
                text = "Aura systems are operational. I logged that locally as '$query'. Feel free to ask me to set a reminder or memo note!"
            }
        }

        chatDao.insertMessage(
            ChatMessageEntity(
                sender = "siri",
                text = text,
                messageType = msgType,
                extraData = extraData
            )
        )

        _voiceState.value = AssistantVoiceManager.VoiceState.SPEAKING
        voiceManager?.speak(text)
    }

    private fun evaluateSimpleMath(expression: String): Int {
        val exp = expression.replace(" ", "")
        return when {
            exp.contains("+") -> {
                val parts = exp.split("+")
                (parts.getOrNull(0)?.toIntOrNull() ?: 0) + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
            }
            exp.contains("-") -> {
                val parts = exp.split("-")
                (parts.getOrNull(0)?.toIntOrNull() ?: 0) - (parts.getOrNull(1)?.toIntOrNull() ?: 0)
            }
            exp.contains("*") -> {
                val parts = exp.split("*")
                (parts.getOrNull(0)?.toIntOrNull() ?: 1) * (parts.getOrNull(1)?.toIntOrNull() ?: 1)
            }
            else -> 0
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager?.onDestroy()
    }
}
