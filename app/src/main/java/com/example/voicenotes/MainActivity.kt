package com.example.voicenotes

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.KeyEvent
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.voicenotes.databinding.ActivityMainBinding
import androidx.core.widget.addTextChangedListener
import android.text.InputFilter
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var db: AppDatabase
    private lateinit var adapter: VoiceNoteAdapter

    private var isRecording = false
    
    private var mediaPlayer: MediaPlayer? = null

    private lateinit var tts: TextToSpeech
    private lateinit var speechRecognizer: SpeechRecognizer
    private var isYtRecording = false

    private var currentSelectedIndex = -1
    private var isDeleteConfirmationActive = false
    private var isPlaying = false
    private var activeEditText: EditText? = null
    private var isSaveDialogActive = false
    
    private var enterClickCount = 0
    private val enterClickHandler = Handler(Looper.getMainLooper())
    private val enterClickRunnable = Runnable {
        processEnterClick(enterClickCount)
    }
    
    // T9 State
    private var lastKeyPressed = -1
    private var pressCount = 0
    private val t9Handler = Handler(Looper.getMainLooper())
    private val t9Runnable = Runnable { finalizeCharacter() }
    private val t9Map = mapOf(
        KeyEvent.KEYCODE_NUMPAD_8 to listOf('a', 'b', 'c'),
        KeyEvent.KEYCODE_8 to listOf('a', 'b', 'c'),
        KeyEvent.KEYCODE_NUMPAD_9 to listOf('d', 'e', 'f'),
        KeyEvent.KEYCODE_9 to listOf('d', 'e', 'f'),
        KeyEvent.KEYCODE_NUMPAD_4 to listOf('g', 'h', 'i'),
        KeyEvent.KEYCODE_4 to listOf('g', 'h', 'i'),
        KeyEvent.KEYCODE_NUMPAD_5 to listOf('j', 'k', 'l'),
        KeyEvent.KEYCODE_5 to listOf('j', 'k', 'l'),
        KeyEvent.KEYCODE_NUMPAD_6 to listOf('m', 'n', 'o'),
        KeyEvent.KEYCODE_6 to listOf('m', 'n', 'o'),
        KeyEvent.KEYCODE_NUMPAD_1 to listOf('p', 'q', 'r', 's'),
        KeyEvent.KEYCODE_1 to listOf('p', 'q', 'r', 's'),
        KeyEvent.KEYCODE_NUMPAD_2 to listOf('t', 'u', 'v'),
        KeyEvent.KEYCODE_2 to listOf('t', 'u', 'v'),
        KeyEvent.KEYCODE_NUMPAD_3 to listOf('w', 'x', 'y', 'z'),
        KeyEvent.KEYCODE_3 to listOf('w', 'x', 'y', 'z'),
        KeyEvent.KEYCODE_NUMPAD_0 to listOf(' '),
        KeyEvent.KEYCODE_0 to listOf(' '),
        KeyEvent.KEYCODE_NUMPAD_7 to emptyList<Char>(),
        KeyEvent.KEYCODE_7 to emptyList<Char>()
    )

    private fun isT9Key(keyCode: Int): Boolean {
        // Key 7 is reserved for YouTube search, not for T9 text input
        if (keyCode == KeyEvent.KEYCODE_7 || keyCode == KeyEvent.KEYCODE_NUMPAD_7) return false
        return t9Map.containsKey(keyCode)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = AppDatabase.getDatabase(this)

        tts = TextToSpeech(this) { status ->
            if (status != TextToSpeech.ERROR) {
                tts.setSpeechRate(0.8f)
                val locale = Locale("en", "IN")
                val result = tts.setLanguage(locale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e("VoiceNotes", "TTS: English (India) is not supported, falling back to English (US)")
                    tts.language = Locale.US
                } else {
                    Log.d("VoiceNotes", "TTS: English (India) initialized successfully")
                    speak("voice recorder opened. press slash to start and stop recording, plus to scroll through past recordings, double-press enter to play current recording, star to delete current recording")
                }
            } else {
                Log.e("VoiceNotes", "TTS: Initialization failed")
            }
        }

        setupTtsListener()
        setupRecyclerView()
        setupSearch()
        setupSpeechRecognizer()
        registerRecordingReceiver()
        
        binding.root.setOnClickListener {
            if (!isSaveDialogActive) {
                binding.tvSearchBar.requestFocus()
            }
        }

        binding.btnRecord.setOnClickListener {
            if (checkPermissions()) {
                startRecordingProcess()
            } else {
                requestPermissions()
            }
        }
    }

    private fun setupRecyclerView() {
        adapter = VoiceNoteAdapter(
            emptyList(),
            onItemClicked = { _, note ->
                playAudio(note.filePath)
            },
            onDeleteClicked = { noteToDelete ->
                Thread {
                    val file = File(noteToDelete.filePath)
                    if (file.exists()) file.delete()
                    db.voiceNoteDao().deleteNote(noteToDelete)
                    runOnUiThread {
                        refreshList()
                    }
                }.start()
            }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
        refreshList()
    }

    private fun refreshList() {
        Thread {
            val notes = db.voiceNoteDao().getAllNotes()
            runOnUiThread {
                adapter.updateData(notes)
                currentSelectedIndex = -1
            }
        }.start()
    }

    private fun setupSearch() {
        val filter = InputFilter { source, start, end, _, _, _ ->
            for (i in start until end) {
                val char = source[i]
                if (char == '+' || char == '-' || char == '*' || char == '/' || char == '.') {
                    return@InputFilter ""
                }
            }
            null
        }
        binding.tvSearchBar.filters = arrayOf(filter)

        binding.tvSearchBar.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                activeEditText = binding.tvSearchBar
            } else {
                if (activeEditText == binding.tvSearchBar) {
                    if (!isSaveDialogActive) {
                        v.post { v.requestFocus() }
                    } else {
                        activeEditText = null
                    }
                }
            }
        }
        
        binding.tvSearchBar.isFocusable = true
        binding.tvSearchBar.isFocusableInTouchMode = true
        
        binding.tvSearchBar.addTextChangedListener { text ->
            val query = text?.toString()
            Thread {
                val notes = if (query.isNullOrBlank()) {
                    db.voiceNoteDao().getAllNotes()
                } else {
                    db.voiceNoteDao().searchNotes("%$query%")
                }
                runOnUiThread {
                    adapter.updateData(notes)
                    currentSelectedIndex = -1
                }
            }.start()
        }
    }

    private fun startRecordingProcess() {
        if (RecordingService.isServiceRunning) {
            stopRecordingAndSave()
        } else {
            actuallyStartRecording()
        }
    }

    private fun actuallyStartRecording() {
        val serviceIntent = Intent(this, RecordingService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        isRecording = true
        binding.btnRecord.text = "Stop"
        speak("recording started")
        Toast.makeText(this, "Recording started...", Toast.LENGTH_SHORT).show()
    }

    private fun stopRecordingAndSave() {
        val serviceIntent = Intent(this, RecordingService::class.java).apply {
            action = "STOP_RECORDING"
        }
        startService(serviceIntent)

        isRecording = false
        binding.btnRecord.text = "Record"
    }

    private fun showSaveDialog(filePath: String) {
        speak("recording stopped, default title is current date, time. you can edit it. and double-press enter to save")
        
        val defaultTitle = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 20, 60, 20)
            isFocusable = false
        }

        val input = CommandModeEditText(this).apply {
            isEnabled = true
            isFocusable = true
            isFocusableInTouchMode = true
            hint = defaultTitle
            activeEditText = this
            
            val filter = InputFilter { source, start, end, _, _, _ ->
                for (i in start until end) {
                    val char = source[i]
                    if (char == '+' || char == '-' || char == '*' || char == '/' || char == '.') {
                        return@InputFilter ""
                    }
                }
                null
            }
            filters = arrayOf(filter)
        }
        container.addView(input)

        val buttonContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END
            setPadding(0, 20, 0, 0)
            isFocusable = false
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Save Voice Note")
            .setView(container)
            .setCancelable(false)
            .setOnDismissListener { 
                activeEditText = null
                isSaveDialogActive = false
                binding.tvSearchBar.requestFocus()
            }
            .create()

        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (handleT9Input(keyCode)) return@setOnKeyListener true
                handleGlobalKeyEvent(keyCode, event)
            } else {
                false
            }
        }
        
        isSaveDialogActive = true

        val btnCancel = TextView(this).apply {
            text = "Cancel"
            setPadding(40, 20, 40, 20)
            textSize = 16f
            setTextColor(android.graphics.Color.parseColor("#E91E63"))
            isFocusable = false
            isFocusableInTouchMode = false
            setOnClickListener {
                File(filePath).delete()
                dialog.dismiss()
            }
        }

        val btnSave = TextView(this).apply {
            text = "Save"
            setPadding(40, 20, 40, 20)
            textSize = 16f
            setTextColor(android.graphics.Color.parseColor("#E91E63"))
            isFocusable = false
            isFocusableInTouchMode = false
            setOnClickListener {
                if (lastKeyPressed != -1) finalizeCharacter()
                val enteredTitle = input.text.toString().trim()
                val finalTitle = enteredTitle.ifEmpty { defaultTitle }
                
                val voiceNote = VoiceNote(
                    title = finalTitle,
                    filePath = filePath,
                    timestamp = System.currentTimeMillis()
                )
                Thread {
                    db.voiceNoteDao().insertNote(voiceNote)
                    runOnUiThread {
                        refreshList()
                    }
                }.start()
                dialog.dismiss()
            }
        }

        buttonContainer.addView(btnCancel)
        buttonContainer.addView(btnSave)
        container.addView(buttonContainer)
        
        dialog.show()
    }

    private fun playAudio(filePath: String) {
        mediaPlayer?.release()
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(filePath)
                setOnCompletionListener {
                    this@MainActivity.isPlaying = false
                    speak("Playback finished")
                }
                prepare()
                start()
            }
            Toast.makeText(this, "Playing audio...", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onStop() {
        super.onStop()
        // No longer stopping recording here as it is handled by the Foreground Service
        mediaPlayer?.release()
        mediaPlayer = null
    }

    override fun onResume() {
        super.onResume()
        isRecording = RecordingService.isServiceRunning
        binding.btnRecord.text = if (isRecording) "Stop" else "Record"

        Handler(Looper.getMainLooper()).postDelayed({
            binding.tvSearchBar.isFocusable = true
            binding.tvSearchBar.isFocusableInTouchMode = true
            binding.tvSearchBar.requestFocus()
            activeEditText = binding.tvSearchBar
        }, 100)
    }

    override fun onPause() {
        super.onPause()
        lastKeyPressed = -1
        pressCount = 0
        t9Handler.removeCallbacks(t9Runnable)
    }

    private fun setupSpeechRecognizer() {
        Log.d("VoiceNotes", "Setting up SpeechRecognizer")
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.d("VoiceNotes", "SpeechRecognizer: Ready for speech")
            }
            override fun onBeginningOfSpeech() {
                Log.d("VoiceNotes", "SpeechRecognizer: Beginning of speech")
            }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                Log.d("VoiceNotes", "SpeechRecognizer: End of speech")
            }
            override fun onError(error: Int) {
                Log.e("VoiceNotes", "SpeechRecognizer: Error $error")
                speak("Voice recognition error")
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                Log.d("VoiceNotes", "SpeechRecognizer: Results received: $matches")
                if (!matches.isNullOrEmpty()) {
                    val query = matches[0]
                    // fetchVideoAndPlay(query) removed
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun registerRecordingReceiver() {
        val filter = IntentFilter("RECORDING_SAVED")
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val filePath = intent?.getStringExtra("FILE_PATH") ?: return
                runOnUiThread {
                    isRecording = false
                    binding.btnRecord.text = "Record"
                    showSaveDialog(filePath)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun stopYtRecording() {
        Log.d("VoiceNotes", "stopYtRecording: isYtRecording=$isYtRecording")
        if (isYtRecording) {
            val serviceIntent = Intent(this, RecordingService::class.java).apply {
                action = "STOP_RECORDING"
            }
            startService(serviceIntent)
            isYtRecording = false
            speak("recording saved")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tts.stop()
        tts.shutdown()
        speechRecognizer.destroy()
    }

    private fun speak(text: String, utteranceId: String? = null) {
        if (::tts.isInitialized) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    private fun setupTtsListener() {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "START_RECORDING") {
                    runOnUiThread {
                        startRecordingProcess()
                    }
                }
            }
            override fun onError(utteranceId: String?) {
                Log.e("VoiceNotes", "TTS Error for utterance: $utteranceId")
            }
        })
    }

    private fun speakNoteTitle(title: String) {
        speak(title)
    }

    private fun resetDeleteState() {
        isDeleteConfirmationActive = false
    }

    private fun processEnterClick(count: Int) {
        val currentNotesList = adapter.getNotes()
        
        when (count) {
            1 -> {
                if (isSaveDialogActive && activeEditText != null) {
                    val currentTitle = activeEditText!!.text.toString().ifEmpty { activeEditText!!.hint.toString() }
                    speak("$currentTitle, double press enter to save, backspace to cancel")
                } else if (isDeleteConfirmationActive && currentSelectedIndex != -1) {
                    val noteToDelete = currentNotesList[currentSelectedIndex]
                    Thread {
                        val file = File(noteToDelete.filePath)
                        if (file.exists()) file.delete()
                        db.voiceNoteDao().deleteNote(noteToDelete)
                        runOnUiThread {
                            refreshList()
                            speak("Deleted")
                        }
                    }.start()
                    resetDeleteState()
                    currentSelectedIndex = -1
                } else if (currentSelectedIndex != -1) {
                    if (!isSaveDialogActive && activeEditText != null) {
                        val query = activeEditText!!.text.toString()
                        if (query.isNotEmpty()) speak(query)
                    }
                } else if (!isSaveDialogActive && activeEditText != null) {
                    val query = activeEditText!!.text.toString()
                    if (query.isNotEmpty()) speak(query)
                }
            }
            2 -> {
                if (isSaveDialogActive && activeEditText != null) {
                    val container = activeEditText!!.parent as? LinearLayout
                    val buttonContainer = container?.getChildAt(1) as? LinearLayout
                    val btnSave = buttonContainer?.getChildAt(1)
                    btnSave?.performClick()
                    speak("voice note saved")
                } else if (currentSelectedIndex != -1) {
                    playAudio(currentNotesList[currentSelectedIndex].filePath)
                    this@MainActivity.isPlaying = true
                }
            }
            3 -> {
                speak("quitting voice recorder app")
                enterClickHandler.postDelayed({ finish() }, 1000)
            }
        }
        enterClickCount = 0
    }

    private fun finalizeCharacter() {
        val chars = t9Map[lastKeyPressed] ?: return
        if (chars.isEmpty()) {
            lastKeyPressed = -1
            pressCount = 0
            return
        }
        val char = chars[(pressCount - 1) % chars.size]
        activeEditText?.let {
            val start = it.selectionStart
            val end = it.selectionEnd
            if (start >= 0 && end >= 0) {
                it.text.replace(start, end, char.toString())
                it.setSelection(start + 1)
                speak(char.toString())
            }
        }
        lastKeyPressed = -1
        pressCount = 0
    }

    private fun handleT9Input(keyCode: Int): Boolean {
        if (activeEditText != null && isT9Key(keyCode)) {
            val chars = t9Map[keyCode] ?: return false
            if (chars.isEmpty()) {
                if (lastKeyPressed != -1) finalizeCharacter()
                return true
            }

            if (keyCode == lastKeyPressed) {
                pressCount++
            } else {
                if (lastKeyPressed != -1) finalizeCharacter()
                lastKeyPressed = keyCode
                pressCount = 1
            }
            t9Handler.removeCallbacks(t9Runnable)
            t9Handler.postDelayed(t9Runnable, 700)
            return true
        }
        return false
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        var keyCode = event.keyCode
        
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN || keyCode == KeyEvent.KEYCODE_8) {
            val unicodeChar = event.getUnicodeChar(event.metaState).toChar()
            if (unicodeChar == '*') {
                keyCode = KeyEvent.KEYCODE_STAR
            } else if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
                keyCode = when (unicodeChar) {
                    '0' -> KeyEvent.KEYCODE_0
                    '1' -> KeyEvent.KEYCODE_1
                    '2' -> KeyEvent.KEYCODE_2
                    '3' -> KeyEvent.KEYCODE_3
                    '4' -> KeyEvent.KEYCODE_4
                    '5' -> KeyEvent.KEYCODE_5
                    '6' -> KeyEvent.KEYCODE_6
                    '7' -> KeyEvent.KEYCODE_7
                    '8' -> KeyEvent.KEYCODE_8
                    '9' -> KeyEvent.KEYCODE_9
                    '+' -> KeyEvent.KEYCODE_PLUS
                    '-' -> KeyEvent.KEYCODE_MINUS
                    '/' -> KeyEvent.KEYCODE_SLASH
                    '.' -> KeyEvent.KEYCODE_PERIOD
                    else -> keyCode
                }
            }
        }
        
        val isShortcutKey = when (keyCode) {
            KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS,
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_MINUS,
            KeyEvent.KEYCODE_NUMPAD_MULTIPLY, KeyEvent.KEYCODE_STAR,
            KeyEvent.KEYCODE_NUMPAD_DIVIDE, KeyEvent.KEYCODE_SLASH,
            KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_PERIOD -> true
            else -> false
        }

        if (isShortcutKey) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                handleGlobalKeyEvent(keyCode, event)
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            if (activeEditText != null && isT9Key(keyCode)) {
                if (handleT9Input(keyCode)) return true
            }
            if (handleGlobalKeyEvent(keyCode, event)) return true
        } else if (event.action == KeyEvent.ACTION_UP) {
            if (isT9Key(keyCode) && activeEditText != null) return true
        }

        return super.dispatchKeyEvent(event)
    }

    private fun handleGlobalKeyEvent(keyCode: Int, event: KeyEvent): Boolean {
        if (isSaveDialogActive) {
            when (keyCode) {
                KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS,
                KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_MINUS,
                KeyEvent.KEYCODE_NUMPAD_MULTIPLY, KeyEvent.KEYCODE_STAR,
                KeyEvent.KEYCODE_NUMPAD_DIVIDE, KeyEvent.KEYCODE_SLASH,
                KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_PERIOD -> return true
            }
        }

        if (isPlaying) {
            if (keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                mediaPlayer?.let {
                    if (it.isPlaying) it.pause() else it.start()
                }
                return true
            } else if (keyCode == KeyEvent.KEYCODE_DEL) {
                mediaPlayer?.stop()
                this@MainActivity.isPlaying = false
                speak("Playback stopped")
                return true
            }
            return true
        }

        if (event.getUnicodeChar(event.metaState).toChar() == '*' || keyCode == KeyEvent.KEYCODE_STAR || keyCode == KeyEvent.KEYCODE_NUMPAD_MULTIPLY) {
            if (currentSelectedIndex != -1) {
                isDeleteConfirmationActive = true
                speak("Press enter to delete, backspace to cancel")
            }
            return true
        }

        if (keyCode == KeyEvent.KEYCODE_7 || keyCode == KeyEvent.KEYCODE_NUMPAD_7) {
            return true
        }

        if (activeEditText != null && isT9Key(keyCode)) return true

        val currentNotesList = adapter.getNotes()

        when (keyCode) {
            KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS -> {
                if (currentNotesList.isNotEmpty()) {
                    currentSelectedIndex = if (currentSelectedIndex < currentNotesList.size - 1) currentSelectedIndex + 1 else 0
                    speakNoteTitle(currentNotesList[currentSelectedIndex].title)
                    resetDeleteState()
                    binding.recyclerView.scrollToPosition(currentSelectedIndex)
                } else {
                    speak("No notes found")
                }
                return true
            }
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_MINUS -> {
                if (currentNotesList.isNotEmpty()) {
                    currentSelectedIndex = if (currentSelectedIndex > 0) currentSelectedIndex - 1 else 0
                    speakNoteTitle(currentNotesList[currentSelectedIndex].title)
                    resetDeleteState()
                    binding.recyclerView.scrollToPosition(currentSelectedIndex)
                } else {
                    speak("No notes found")
                }
                return true
            }
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_ENTER -> {
                enterClickCount++
                enterClickHandler.removeCallbacks(enterClickRunnable)
                if (enterClickCount >= 3) {
                    processEnterClick(3)
                } else {
                    enterClickHandler.postDelayed(enterClickRunnable, 500)
                }
                return true
            }
            KeyEvent.KEYCODE_NUMPAD_DIVIDE, KeyEvent.KEYCODE_SLASH -> {
                if (isYtRecording) {
                    stopYtRecording()
                } else {
                    if (checkPermissions()) {
                        startRecordingProcess()
                    } else {
                        requestPermissions()
                    }
                }
                return true
            }
            KeyEvent.KEYCODE_DEL -> {
                if (isDeleteConfirmationActive) {
                    resetDeleteState()
                    speak("Cancelled")
                    return true
                }
                if (activeEditText != null) {
                    if (lastKeyPressed != -1) {
                        finalizeCharacter()
                        return true
                    }
                    val text = activeEditText!!.text
                    if (text.isNotEmpty()) {
                        val start = activeEditText!!.selectionStart
                        if (start > 0) {
                            val lastChar = text[start - 1]
                            activeEditText!!.text.delete(start - 1, start)
                            speak("removed $lastChar")
                        }
                    } else {
                        speak("cancelled")
                        if (isSaveDialogActive) {
                            val container = activeEditText!!.parent as? LinearLayout
                            val buttonContainer = container?.getChildAt(1) as? LinearLayout
                            val btnCancel = buttonContainer?.getChildAt(0)
                            btnCancel?.performClick()
                        }
                    }
                    return true
                }
                return false
            }
            KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_PERIOD -> return true
            else -> {}
        }

        return false
    }

    private fun checkPermissions(): Boolean {
        val micPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notificationPermission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return micPermission && notificationPermission
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, permissions.toTypedArray(), 200)
    }
}
