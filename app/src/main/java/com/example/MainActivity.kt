package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.MyApplicationTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private val viewModel: TunerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme(darkTheme = true) {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0F0F11)),
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    TunerAppScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun TunerAppScreen(
    viewModel: TunerViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasPermission by viewModel.hasMicPermission.collectAsState()
    val state by viewModel.tunerState.collectAsState()
    
    // Check permission on startup
    LaunchedEffect(Unit) {
        val isGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermissionGranted(isGranted)
    }

    // Handle lifecycle events to pause microphone and reference tones
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.startTuning()
            } else if (event == Lifecycle.Event.ON_STOP) {
                viewModel.stopTuning()
                viewModel.stopReferencePitch()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.setMicPermissionGranted(isGranted)
    }

    if (!hasPermission) {
        // Beautiful permission onboarding layout
        OnboardingPermissionScreen(
            onGrantPermission = {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            modifier = modifier
        )
    } else {
        // Main active tuner layout
        TunerMainContent(
            state = state,
            viewModel = viewModel,
            modifier = modifier
        )
    }
}

@Composable
fun OnboardingPermissionScreen(
    onGrantPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F11))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Decorative Hero image card
        Card(
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, Color(0x33FFC107), RoundedCornerShape(24.dp)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = R.drawable.piano_tuner_hero),
                    contentDescription = "Piano Background",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC0F0F11)),
                                startY = 100f
                            )
                        )
                )
            }
        }
        
        Spacer(modifier = Modifier.height(32.dp))
        
        // Microphone Icon
        Box(
            modifier = Modifier
                .size(80.dp)
                .background(Color(0x1AFFC107), CircleShape)
                .border(2.dp, Color(0xFFE5A93B), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Microphone",
                tint = Color(0xFFFFC107),
                modifier = Modifier.size(40.dp)
            )
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Text(
            text = "Piano Tuner Pro",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(12.dp))
        
        Text(
            text = "To start tuning, the app needs permission to access your device's microphone to analyze the pitch of your piano keys.",
            color = Color(0xFF9E9E9E),
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        
        Spacer(modifier = Modifier.height(40.dp))
        
        Button(
            onClick = onGrantPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFFE5A93B),
                contentColor = Color.Black
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("grant_permission_button"),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
        ) {
            Text(
                text = "Enable Microphone",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun TunerMainContent(
    state: TunerState,
    viewModel: TunerViewModel,
    modifier: Modifier = Modifier
) {
    var playingPitch by remember { mutableStateOf<PianoNote?>(null) }
    
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F11))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // App Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "PIANO TUNER",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                if (state.isRecording) Color(0xFF4CAF50) else Color(0xFFF44336),
                                CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.isRecording) "Listening..." else "Mic Inactive",
                        color = Color(0xFF9E9E9E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            
            // Mode Select buttons (Auto vs Target Note Locked)
            Row(
                modifier = Modifier
                    .background(Color(0xFF1F1F24), RoundedCornerShape(12.dp))
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (state.targetNote == null) Color(0xFF2C2C35) else Color.Transparent)
                        .clickable { viewModel.selectTargetNote(null) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("auto_mode_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Auto",
                        color = if (state.targetNote == null) Color(0xFFFFC107) else Color(0xFF9E9E9E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (state.targetNote != null) Color(0xFF2C2C35) else Color.Transparent)
                        .clickable {
                            // Default lock to A4 (MIDI 69) if not selected
                            if (state.targetNote == null) {
                                viewModel.selectTargetNote(viewModel.pianoNotes.firstOrNull { it.midiNumber == 69 })
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("manual_mode_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Lock Note",
                        color = if (state.targetNote != null) Color(0xFFFFC107) else Color(0xFF9E9E9E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Active State Display Card (Tuning Needle Gauge + Note)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp)
                .testTag("tuner_container"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF16161C)),
            border = BorderStroke(1.dp, Color(0x16FFFFFF))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header of the card describing mode
                Text(
                    text = if (state.targetNote != null) {
                        "TUNING TO TARGET: ${state.targetNote.name} (${String.format("%.1f", state.targetNote.frequency)} Hz)"
                    } else {
                        "AUTOMATIC NOTE DETECTION"
                    },
                    color = Color(0xFF7A7A85),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                // Cents Gauge
                CentsTuningGauge(
                    centsDeviation = state.centsDeviation,
                    isQuiet = state.isQuiet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )

                // Main Note Display
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.offset(y = (-10).dp)
                ) {
                    // Big Note Name (e.g. A4)
                    Text(
                        text = if (state.isQuiet) "--" else state.closestNote?.name ?: "--",
                        color = if (state.isQuiet) Color(0x33FFFFFF) 
                                else if (Math.abs(state.centsDeviation) <= 5) Color(0xFF4CAF50) 
                                else Color(0xFFFFFFFF),
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("note_display")
                    )
                    
                    // Frequency & Target Frequency
                    Text(
                        text = if (state.isQuiet) {
                            "No signal detected"
                        } else {
                            val diff = state.detectedFrequency - (state.closestNote?.frequency ?: 0.0)
                            val sign = if (diff >= 0) "+" else ""
                            "${String.format("%.2f", state.detectedFrequency)} Hz  ($sign${String.format("%.2f", diff)} Hz)"
                        },
                        color = if (state.isQuiet) Color(0x66FFFFFF) else Color(0xFFE5A93B),
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("frequency_display")
                    )
                }

                // Waveform oscilloscope preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color(0xFF0F0F13), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TunerWaveformVisualizer(
                        waveform = state.waveform,
                        isQuiet = state.isQuiet,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Tuning Instruction Action Bar
                TuningInstructionPanel(
                    centsDeviation = state.centsDeviation,
                    isQuiet = state.isQuiet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tuning_instruction")
                )
            }
        }

        // Piano Keyboard Selection / Ref pitches
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = "Tone",
                        tint = Color(0xFFFFC107),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Piano Soundboard (Touch to Hear Reference Tone)",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                
                // Stop reference pitch button
                if (playingPitch != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x33FF5722))
                            .clickable {
                                viewModel.stopReferencePitch()
                                playingPitch = null
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("stop_tone_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeMute,
                            contentDescription = "Mute",
                            tint = Color(0xFFFF5722),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Stop Tone",
                            color = Color(0xFFFF5722),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            
            // Render the piano keys scrollable board
            PianoKeyboard(
                notes = viewModel.pianoNotes,
                detectedNote = if (state.isQuiet) null else state.closestNote,
                playingPitch = playingPitch,
                onKeyTapped = { note ->
                    if (playingPitch == note) {
                        viewModel.stopReferencePitch()
                        playingPitch = null
                    } else {
                        viewModel.playReferencePitch(note)
                        playingPitch = note
                        
                        // Also automatically select this note as target if Lock Note mode is active
                        if (state.targetNote != null) {
                            viewModel.selectTargetNote(note)
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun CentsTuningGauge(
    centsDeviation: Float,
    isQuiet: Boolean,
    modifier: Modifier = Modifier
) {
    // Smooth physical motion for the needle
    val animatedCents by animateFloatAsState(
        targetValue = if (isQuiet) 0f else centsDeviation,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "NeedleCents"
    )

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        
        // Arc Center at bottom middle
        val centerX = width / 2f
        val centerY = height - 10f
        
        val radius = minOf(width / 2f - 40f, height - 30f)
        
        // Define Gauge Arc Angles
        // We sweep from 200 degrees (flat left) to 340 degrees (sharp right)
        // Midpoint is 270 (pointing straight up)
        val startAngle = 200f
        val sweepAngle = 140f
        
        // Draw background track
        drawArc(
            color = Color(0x22FFFFFF),
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(centerX - radius, centerY - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 12f, cap = StrokeCap.Round)
        )

        // Draw sectors (Flat left, In Tune middle, Sharp right)
        // Flat sector: 200 to 263 degrees (63 deg width)
        drawArc(
            color = Color(0x40E5A93B),
            startAngle = 200f,
            sweepAngle = 63f,
            useCenter = false,
            topLeft = Offset(centerX - radius, centerY - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 12f, cap = StrokeCap.Butt)
        )

        // In Tune sector: 263 to 277 degrees (14 deg width)
        drawArc(
            color = if (!isQuiet && Math.abs(centsDeviation) <= 5f) Color(0xFF4CAF50) else Color(0x334CAF50),
            startAngle = 263f,
            sweepAngle = 14f,
            useCenter = false,
            topLeft = Offset(centerX - radius, centerY - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 16f, cap = StrokeCap.Butt)
        )

        // Sharp sector: 277 to 340 degrees (63 deg width)
        drawArc(
            color = Color(0x40F44336),
            startAngle = 277f,
            sweepAngle = 63f,
            useCenter = false,
            topLeft = Offset(centerX - radius, centerY - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 12f, cap = StrokeCap.Butt)
        )

        // Draw Tick marks
        // Cents from -50 to +50
        for (cents in -50..50 step 10) {
            val angleRatio = (cents + 50) / 100f
            val angleDeg = startAngle + angleRatio * sweepAngle
            val angleRad = angleDeg * (PI / 180f)
            
            val isMajor = cents == 0 || cents == -50 || cents == 50
            val tickLen = if (isMajor) 25f else 15f
            val tickColor = when {
                cents == 0 -> Color(0xFF4CAF50)
                cents < 0 -> Color(0xB3E5A93B)
                else -> Color(0xB3F44336)
            }
            val strokeW = if (isMajor) 4f else 2f
            
            val innerR = radius - tickLen
            val outerR = radius
            
            val startX = centerX + innerR * cos(angleRad).toFloat()
            val startY = centerY + innerR * sin(angleRad).toFloat()
            val endX = centerX + outerR * cos(angleRad).toFloat()
            val endY = centerY + outerR * sin(angleRad).toFloat()
            
            drawLine(
                color = tickColor,
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = strokeW
            )
        }

        // Draw Needle Shadow
        val needleAngleDeg = startAngle + ((animatedCents + 50f) / 100f) * sweepAngle
        val needleAngleRad = needleAngleDeg * (PI / 180f)
        val needleLen = radius - 10f
        
        val needleEndX = centerX + needleLen * cos(needleAngleRad).toFloat()
        val needleEndY = centerY + needleLen * sin(needleAngleRad).toFloat()

        // Draw Needle Body
        val needleColor = when {
            isQuiet -> Color(0x669E9E9E)
            Math.abs(animatedCents) <= 5f -> Color(0xFF4CAF50) // Emerald Green
            animatedCents < 0f -> Color(0xFFE5A93B) // Gold Flat
            else -> Color(0xFFF44336) // Red Sharp
        }
        
        drawLine(
            color = needleColor,
            start = Offset(centerX, centerY),
            end = Offset(needleEndX, needleEndY),
            strokeWidth = 6f,
            cap = StrokeCap.Round
        )

        // Draw Pivot Center circle
        drawCircle(
            color = Color(0xFF16161C),
            radius = 16f,
            center = Offset(centerX, centerY)
        )
        drawCircle(
            color = needleColor,
            radius = 10f,
            center = Offset(centerX, centerY),
            style = Stroke(width = 4f)
        )
        drawCircle(
            color = Color.White,
            radius = 4f,
            center = Offset(centerX, centerY)
        )
        
        // Draw Cents guidelines text
        // Display -50, 0, +50 labels
        // Draw in-tune indicators
    }
}

@Composable
fun TunerWaveformVisualizer(
    waveform: FloatArray,
    isQuiet: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val centerY = height / 2f
        
        if (isQuiet || waveform.isEmpty()) {
            // Draw a slightly noisy ambient flat line representing an open live mic
            val path = Path()
            path.moveTo(0f, centerY)
            val numSteps = 50
            val stepX = width / numSteps
            for (i in 0..numSteps) {
                val noise = if (i % 2 == 0) 1.5f else -1.5f
                path.lineTo(i * stepX, centerY + noise)
            }
            drawPath(
                path = path,
                color = Color(0x44FFC107),
                style = Stroke(width = 2f, cap = StrokeCap.Round)
            )
        } else {
            // Draw actual real-time captured waveform
            val path = Path()
            val pointCount = waveform.size
            val stepX = width / (pointCount - 1)
            
            path.moveTo(0f, centerY + waveform[0] * centerY)
            for (i in 1 until pointCount) {
                val x = i * stepX
                val y = centerY + (waveform[i] * centerY)
                path.lineTo(x, y)
            }
            
            drawPath(
                path = path,
                color = Color(0xFFE5A93B),
                style = Stroke(width = 3f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun TuningInstructionPanel(
    centsDeviation: Float,
    isQuiet: Boolean,
    modifier: Modifier = Modifier
) {
    val (bgColor, contentColor, mainText, helperText) = when {
        isQuiet -> listOf(
            Color(0xFF1E1E24),
            Color(0xFF9E9E9E),
            "PLAY A KEY",
            "Pluck a piano string or tap a key"
        )
        Math.abs(centsDeviation) <= 5 -> listOf(
            Color(0xFF1E3524),
            Color(0xFF4CAF50),
            "IN TUNE! 🎉",
            "Perfect fundamental frequency!"
        )
        centsDeviation < 0 -> listOf(
            Color(0xFF2C241B),
            Color(0xFFE5A93B),
            "TUNE UP ⬆️",
            "The pitch is flat (${String.format("%.0f", -centsDeviation)} cents low). Tighten string."
        )
        else -> listOf(
            Color(0xFF351F1F),
            Color(0xFFF44336),
            "TUNE DOWN ⬇️",
            "The pitch is sharp (${String.format("%.0f", centsDeviation)} cents high). Loosen string."
        )
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor as Color)
            .border(1.dp, (contentColor as Color).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = mainText as String,
                color = contentColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = helperText as String,
                color = Color(0xFFC0C0C5),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Normal
            )
        }
    }
}

@Composable
fun PianoKeyboard(
    notes: List<PianoNote>,
    detectedNote: PianoNote?,
    playingPitch: PianoNote?,
    onKeyTapped: (PianoNote) -> Unit
) {
    val listState = rememberLazyListState()
    
    // We filter the notes to a practical midrange (C3 to B5, MIDI 48 to 83)
    // representing the core register of the piano for tuning reference
    val keyboardNotes = remember(notes) {
        notes.filter { it.midiNumber in 48..83 }
    }
    
    // Auto-scroll to center on the detected note when it changes in real time
    LaunchedEffect(detectedNote) {
        if (detectedNote != null) {
            val index = keyboardNotes.indexOfFirst { it.midiNumber == detectedNote.midiNumber }
            if (index != -1) {
                // Smoothly scroll to place the note in view
                val targetIndex = (index - 2).coerceAtLeast(0)
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0A0C))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)),
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        contentPadding = PaddingValues(1.dp)
    ) {
        items(keyboardNotes) { note ->
            val isBlackKey = note.name.contains("#")
            val isDetected = detectedNote?.midiNumber == note.midiNumber
            val isPlayingTone = playingPitch?.midiNumber == note.midiNumber
            
            PianoKeyItem(
                note = note,
                isBlackKey = isBlackKey,
                isDetected = isDetected,
                isPlaying = isPlayingTone,
                onTap = { onKeyTapped(note) }
            )
        }
    }
}

@Composable
fun PianoKeyItem(
    note: PianoNote,
    isBlackKey: Boolean,
    isDetected: Boolean,
    isPlaying: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Style settings
    val keyBg = when {
        isPlaying -> Color(0xFFE5A93B) // Active playing synthesized tone is gold
        isDetected -> Color(0xFF4CAF50) // Active microphone detection is green
        isBlackKey -> Color(0xFF1A1A24) // Black key base
        else -> Color(0xFFF9F9FB) // White key base
    }
    
    val borderCol = when {
        isPlaying -> Color(0xFFB57F24)
        isDetected -> Color(0xFF388E3C)
        isBlackKey -> Color(0xFF333344)
        else -> Color(0xFFE0E0E6)
    }
    
    val textCol = when {
        isPlaying || isDetected -> Color.Black
        isBlackKey -> Color(0xFF888899)
        else -> Color(0xFF666677)
    }

    Box(
        modifier = modifier
            .width(if (isBlackKey) 36.dp else 46.dp)
            .fillMaxSize()
            .background(keyBg, RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
            .border(
                1.dp, 
                borderCol, 
                RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp)
            )
            .clickable { onTap() }
            .padding(4.dp)
            .testTag("piano_key_${note.midiNumber}"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize()
        ) {
            // Little audio ripple indicator on top of key
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(
                        if (isPlaying) Color.Black 
                        else if (isDetected) Color.Black 
                        else Color.Transparent, 
                        CircleShape
                    )
            )
            
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = note.name,
                    color = textCol,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    textAlign = TextAlign.Center
                )
                
                Text(
                    text = "${note.midiNumber}",
                    color = textCol.copy(alpha = 0.5f),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun TuningGaugePreview() {
    MyApplicationTheme(darkTheme = true) {
        CentsTuningGauge(
            centsDeviation = 15f,
            isQuiet = false,
            modifier = Modifier
                .width(300.dp)
                .height(200.dp)
        )
    }
}
