package com.nib.obstaclebotai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val ESP = "http://192.168.4.1"
private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243B)
private val Cyan = Color(0xFF31D7F5)
private val Green = Color(0xFF36E0A1)
private val Red = Color(0xFFFF5263)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private val executor = Executors.newSingleThreadExecutor()
    private var speech: SpeechRecognizer? = null
    private var hasCameraPermission by mutableStateOf(false)
    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }
    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        hasCameraPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, background = Navy, surface = Panel,
                onBackground = Color.White, onSurface = Color.White
            )) {
                RobotApp(
                    send = { path -> request(path) },
                    poll = { path, callback -> request(path, callback) },
                    voice = { startVoice() },
                    cameraGranted = hasCameraPermission,
                    requestCamera = { cameraPermission.launch(Manifest.permission.CAMERA) },
                    speak = { say(it) }
                )
            }
        }
    }

    private fun request(path: String, onResult: ((String?) -> Unit)? = null) {
        executor.execute {
            var result: String? = null
            try {
                val conn = (URL("$ESP$path").openConnection() as HttpURLConnection)
                conn.requestMethod = "GET"
                conn.connectTimeout = 1800
                conn.readTimeout = 1800
                result = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
            } catch (_: Exception) { }
            runOnUiThread { onResult?.invoke(result) }
        }
    }

    private fun startVoice() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            say("Speech recognition is not available")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        speech?.destroy()
        speech = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speech?.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { say("Please try again") }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.lowercase(Locale.ROOT) ?: return
                when {
                    "forward" in spoken || "आगे" in spoken -> request("/cmd?c=F")
                    "back" in spoken || "पीछे" in spoken -> request("/cmd?c=B")
                    "left" in spoken || "बाएं" in spoken || "बायें" in spoken -> request("/cmd?c=L")
                    "right" in spoken || "दाएं" in spoken || "दायें" in spoken -> request("/cmd?c=R")
                    "stop" in spoken || "रुको" in spoken -> request("/cmd?c=S")
                    "auto" in spoken -> request("/mode?m=auto")
                    "manual" in spoken -> request("/mode?m=manual")
                    else -> say("Command not recognised")
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        speech?.startListening(intent)
    }

    private fun say(text: String) {
        runOnUiThread {
            tts?.language = Locale("en", "IN")
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "robot-voice")
        }
    }

    override fun onInit(status: Int) {}
    override fun onDestroy() {
        speech?.destroy()
        tts?.shutdown()
        executor.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun RobotApp(
    send: (String) -> Unit,
    poll: (String, (String?) -> Unit) -> Unit,
    voice: () -> Unit,
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    speak: (String) -> Unit
) {
    var distance by remember { mutableStateOf("--") }
    var status by remember { mutableStateOf("CONNECT TO ROBOT") }
    var mode by remember { mutableStateOf("AUTO") }
    var speed by remember { mutableFloatStateOf(200f) }
    var cameraOn by remember { mutableStateOf(false) }
    var cameraDetection by remember { mutableStateOf("No object detected") }

    LaunchedEffect(Unit) {
        while (true) {
            poll("/distance") { response ->
                response?.substringBefore(",")?.let { distance = it }
                status = if (response == null) "ROBOT OFFLINE" else "LINK ACTIVE"
            }
            kotlinx.coroutines.delay(1000)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Navy).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("OBSTACLE BOT", color = Color.White, fontSize = 24.sp)
                Text("AI ROBOTICS CONTROL SYSTEM", color = Cyan, fontSize = 10.sp)
            }
            Surface(color = Panel, shape = RoundedCornerShape(50)) {
                Text("● $status", color = Green, modifier = Modifier.padding(10.dp), fontSize = 10.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("DISTANCE", "$distance cm", Modifier.weight(1f))
            MetricCard("MODE", mode, Modifier.weight(1f))
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Text("DRIVE CONTROL", color = Cyan)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    DriveButton("▲", "F") { send("/cmd?c=F") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    DriveButton("◀", "L") { send("/cmd?c=L") }
                    DriveButton("STOP", "S", Red) { send("/cmd?c=S") }
                    DriveButton("▶", "R") { send("/cmd?c=R") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    DriveButton("▼", "B") { send("/cmd?c=B") }
                }
                Text("Press STOP before changing modes or testing.", color = Color.LightGray, fontSize = 11.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Text("AUTONOMOUS SYSTEM", color = Cyan)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        mode = "AUTO"
                        send("/mode?m=auto")
                    }, modifier = Modifier.weight(1f)) { Text("AUTO MODE") }
                    OutlinedButton(onClick = {
                        mode = "MANUAL"
                        send("/mode?m=manual")
                    }, modifier = Modifier.weight(1f)) { Text("MANUAL") }
                }
                Text("MOTOR POWER  ${speed.toInt()}", color = Color.White, fontSize = 12.sp)
                Slider(value = speed, onValueChange = {
                    speed = it
                    send("/speed?val=${it.toInt()}")
                }, valueRange = 100f..255f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { send("/cmd?c=SERVO_LEFT") }) { Text("SCAN L") }
                    OutlinedButton(onClick = { send("/cmd?c=SERVO_CENTER") }) { Text("CENTER") }
                    OutlinedButton(onClick = { send("/cmd?c=SERVO_RIGHT") }) { Text("SCAN R") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Text("VOICE & ALERTS", color = Cyan)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = voice, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Mic, null); Spacer(Modifier.width(5.dp)); Text("VOICE COMMAND")
                    }
                    OutlinedButton(onClick = { send("/buzzer?on=1") }) { Text("BUZZER ON") }
                    OutlinedButton(onClick = { send("/buzzer?on=0") }) { Text("BUZZER OFF") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("PHONE AI CAMERA", color = Cyan, modifier = Modifier.weight(1f))
                    Switch(checked = cameraOn, onCheckedChange = { enabled ->
                        cameraOn = enabled
                        cameraDetection = if (enabled) "Waiting for camera permission…" else "Camera stopped"
                        if (enabled && !cameraGranted) requestCamera()
                        if (!enabled) send("/vision?detected=0")
                    })
                }
                Text(
                    "Camera analysis is an optional add-on. The ESP32 ultrasonic sensor remains the primary safety sensor.",
                    color = Color.LightGray, fontSize = 11.sp
                )
                when {
                    !cameraOn -> Text("Turn on the switch to start the live camera and AI detection.", color = Color.LightGray, fontSize = 12.sp)
                    !cameraGranted -> Text("Camera permission is needed. Allow it in the Android permission popup, then turn the camera switch on again.", color = Color.Yellow, fontSize = 12.sp)
                    else -> {
                        Text("AI STATUS: $cameraDetection", color = Green, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        CameraAiPreview(
                            onDetection = { label ->
                                cameraDetection = "Detected: $label"
                                send("/vision?detected=1&class=${java.net.URLEncoder.encode(label, "UTF-8")}")
                            },
                            onClear = {
                                cameraDetection = "No object detected"
                                send("/vision?detected=0")
                            },
                            speak = speak
                        )
                    }
                }
            }
        }
        Text("Wi-Fi: Obstacle_Bot  •  Controller: 192.168.4.1", color = Color.Gray, fontSize = 10.sp)
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, color = Cyan, fontSize = 10.sp)
            Text(value, color = Color.White, fontSize = 21.sp)
        }
    }
}

@Composable
private fun DriveButton(label: String, command: String, color: Color = Cyan, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Navy),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.padding(3.dp).height(52.dp).widthIn(min = 78.dp)
    ) { Text(label, fontSize = 16.sp) }
}

@Composable
private fun CameraAiPreview(
    onDetection: (String) -> Unit,
    onClear: () -> Unit,
    speak: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val sent = remember { AtomicBoolean(false) }
    var lastLabel by remember { mutableStateOf("") }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { cameraExecutor.shutdown() }
    }

    AndroidView(
        modifier = Modifier.fillMaxWidth().height(210.dp),
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val options = ObjectDetectorOptions.Builder()
                    .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                    .enableClassification()
                    .build()
                val detector = ObjectDetection.getClient(options)
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { proxy ->
                    val media = proxy.image
                    if (media == null) { proxy.close(); return@setAnalyzer }
                    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    detector.process(image)
                        .addOnSuccessListener { objects ->
                            val candidate = objects.firstOrNull { obj ->
                                val b = obj.boundingBox
                                val center = b.centerX().toFloat() / proxy.width.coerceAtLeast(1)
                                val area = b.width().toFloat() * b.height() /
                                    (proxy.width.coerceAtLeast(1) * proxy.height.coerceAtLeast(1))
                                center in 0.25f..0.75f && area > 0.12f
                            }
                            if (candidate != null) {
                                val label = candidate.labels.firstOrNull()?.text ?: "object"
                                if (label != lastLabel) {
                                    lastLabel = label
                                    sent.set(true)
                                    onDetection(label)
                                    speak("$label ahead")
                                }
                            } else if (sent.compareAndSet(true, false)) {
                                lastLabel = ""
                                onClear()
                            }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (_: Exception) { }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}
