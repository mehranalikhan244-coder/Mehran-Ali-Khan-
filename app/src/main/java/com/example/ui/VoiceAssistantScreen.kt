package com.example.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.speech.AssistantVoiceManager.VoiceState
import com.example.ui.theme.*
import com.example.viewmodel.AssistantViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAssistantScreen(
    viewModel: AssistantViewModel,
    modifier: Modifier = Modifier
) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val inputQuery by viewModel.inputQuery.collectAsStateWithLifecycle()
    val soundLevel by viewModel.soundLevel.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val keyboardController = LocalSoftwareKeyboardController.current

    // Auto-scroll list when message history grows
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    var showKeyboardInput by remember { mutableStateOf(false) }

    val mockSuggestions = listOf(
        "Add Note: Spend $15 on dinner",
        "Remind me to call Dad at 6 PM",
        "Weather in London?",
        "What is 12 * 14?",
        "Check Aura Status"
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(
                                    if (voiceState == VoiceState.LISTENING) Color.Green 
                                    else if (voiceState == VoiceState.THINKING) AccentCyan 
                                    else PrimaryNeon, 
                                    CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "AURA",
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.toggleMute() }) {
                        Icon(
                            imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute/Unmute Vocal Response",
                            tint = if (isMuted) TextSecondary else SecondaryPink
                        )
                    }
                    IconButton(onClick = { viewModel.clearHistory() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Memories",
                            tint = TextSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CosmicBackground,
                    titleContentColor = TextPrimary,
                    actionIconContentColor = TextPrimary
                )
            )
        },
        containerColor = CosmicBackground
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Main Conversational Dialog Feed
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                if (messages.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Connecting Oracle core...",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 100.dp, top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(messages) { message ->
                            ChatBubbleItem(
                                message = message,
                                onDeleteNote = { viewModel.deleteNote(it) },
                                onDeleteReminder = { viewModel.deleteReminder(it) },
                                onToggleReminder = { viewModel.toggleReminderCompleted(it) }
                            )
                        }
                    }
                }

                // Error Message floating notifier
                androidx.compose.animation.AnimatedVisibility(
                    visible = errorMessage != null,
                    enter = fadeIn() + slideInVertically(),
                    exit = fadeOut() + slideOutVertically(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                ) {
                    errorMessage?.let { error ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF2D1215)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, Color.Red.copy(0.4f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Info, contentDescription = "Error detail", tint = Color.Red)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = error, color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Suggestions List
            if (messages.size <= 2 && voiceState == VoiceState.IDLE) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(mockSuggestions) { suggestion ->
                        SuggestionChipItem(
                            text = suggestion,
                            onClick = {
                                keyboardController?.hide()
                                viewModel.sendMessage(suggestion)
                            }
                        )
                    }
                }
            }

            // Siri Neon Orb & Vocal Panel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, CosmicBackground.copy(alpha = 0.95f))
                        )
                    )
                    .padding(bottom = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Reactive speaking state textual feedback
                    Text(
                        text = when (voiceState) {
                            VoiceState.LISTENING -> "LISTENING TO YOU..."
                            VoiceState.THINKING -> "THINKING..."
                            VoiceState.SPEAKING -> "SPEAKING..."
                            VoiceState.IDLE -> "TAP TO SPEAK"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                        color = when (voiceState) {
                            VoiceState.LISTENING -> Color.Green
                            VoiceState.THINKING -> AccentCyan
                            VoiceState.SPEAKING -> SecondaryPink
                            VoiceState.IDLE -> TextSecondary
                        }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left Option: Toggle Keyboard / Mic Mode
                        IconButton(
                            onClick = { showKeyboardInput = !showKeyboardInput },
                            modifier = Modifier
                                .background(CosmicSurface, CircleShape)
                                .size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (showKeyboardInput) Icons.Default.Mic else Icons.Default.Keyboard,
                                contentDescription = "Toggle Keyboard input",
                                tint = AccentCyan
                            )
                        }

                        // Center: Siri Glow Orb
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clickable(
                                    interactionSource = null,
                                    indication = null
                                ) {
                                    when (voiceState) {
                                        VoiceState.IDLE -> viewModel.startListening()
                                        VoiceState.LISTENING -> viewModel.stopListening()
                                        VoiceState.SPEAKING -> viewModel.stopSpeaking()
                                        VoiceState.THINKING -> viewModel.cancelListening()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            VoiceOrbVisualizer(voiceState = voiceState, soundLevel = soundLevel)
                        }

                        // Right Option: Clear/Stop current vocal playbacks
                        IconButton(
                            onClick = {
                                if (voiceState == VoiceState.SPEAKING) {
                                    viewModel.stopSpeaking()
                                } else {
                                    // Simulated audio wave action for testing
                                    viewModel.sendMessage("Compute System Check")
                                }
                            },
                            modifier = Modifier
                                .background(CosmicSurface, CircleShape)
                                .size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (voiceState == VoiceState.SPEAKING) Icons.Default.Close else Icons.Default.Info,
                                contentDescription = "Status trigger",
                                tint = SecondaryPink
                            )
                        }
                    }

                    // Text Typing Input Field Drawer
                    AnimatedVisibility(
                        visible = showKeyboardInput,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .fillMaxWidth()
                                .background(CosmicSurface, RoundedCornerShape(24.dp))
                                .border(1.dp, PrimaryNeon.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = inputQuery,
                                onValueChange = { viewModel.onTextQueryChanged(it) },
                                placeholder = { Text("Ask Aura anything...", color = TextSecondary) },
                                modifier = Modifier.weight(1f),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    disabledContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Send
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (inputQuery.isNotBlank()) {
                                            keyboardController?.hide()
                                            viewModel.sendMessage(inputQuery)
                                        }
                                    }
                                ),
                                maxLines = 2
                            )

                            IconButton(
                                onClick = {
                                    if (inputQuery.isNotBlank()) {
                                        keyboardController?.hide()
                                        viewModel.sendMessage(inputQuery)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Send,
                                    contentDescription = "Send text",
                                    tint = AccentCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SuggestionChipItem(text: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = CosmicSurfaceCard,
        border = BorderStroke(1.dp, PrimaryNeon.copy(alpha = 0.3f))
    ) {
        Text(
            text = text,
            color = TextAccent,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun VoiceOrbVisualizer(
    voiceState: VoiceState,
    soundLevel: Float
) {
    val infiniteTransition = rememberInfiniteTransition(label = "Siri Orb")

    // Slow rotation animation
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "Orb Rotate"
    )

    // Glowing scales depending on status
    val basePulseSpec = infiniteRepeatable<Float>(
        animation = tween(2200, easing = EaseInOutSine),
        repeatMode = RepeatMode.Reverse
    )

    val waveScaleA by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.15f,
        animationSpec = basePulseSpec,
        label = "Wave A"
    )

    val waveScaleB by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Wave B"
    )

    val waveScaleC by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.10f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Wave C"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        // Glowing background light source
        Box(
            modifier = Modifier
                .size(70.dp)
                .blur(30.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            GlowOrbPink.copy(0.35f),
                            GlowOrbPurple.copy(0.2f),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                )
        )

        // Nested Vector Waves drawn on Canvas
        Canvas(
            modifier = Modifier
                .size(90.dp)
                .scale(
                    if (voiceState == VoiceState.LISTENING || voiceState == VoiceState.SPEAKING) {
                        1f + (soundLevel * 0.45f) // Grow with real decibels!
                    } else if (voiceState == VoiceState.THINKING) {
                        waveScaleA * 0.95f
                    } else {
                        waveScaleB * 0.9f
                    }
                )
        ) {
            val center = Offset(size.width / 2, size.height / 2)
            val radius = size.width / 2.2f

            // Wave A: Glowing Magenta Ring (offset by rotation)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(GlowOrbPink, GlowOrbPurple, Color.Transparent),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                ),
                radius = radius * waveScaleA,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
                alpha = if (voiceState == VoiceState.LISTENING) 0.85f else 0.5f
            )

            // Wave B: Cyan accent ring (spinning effect via rotation angle or inverse scaling)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(GlowOrbCyan, Color.Transparent, GlowOrbPurple),
                    start = Offset(size.width, 0f),
                    end = Offset(0f, size.height)
                ),
                radius = radius * waveScaleB,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
                alpha = if (voiceState == VoiceState.LISTENING) 0.9f else 0.6f
            )

            // Wave C: Outer breathing boundary
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlowOrbPurple.copy(0.4f), Color.Transparent),
                    center = center,
                    radius = radius * waveScaleC * 1.2f
                ),
                radius = radius * waveScaleC * 1.1f,
                center = center
            )
        }

        // Inner Core glowing sphere
        Box(
            modifier = Modifier
                .size(54.dp)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            GlowOrbPurple,
                            GlowOrbPink,
                            GlowOrbCyan
                        )
                    ),
                    CircleShape
                )
                .border(2.dp, Color.White.copy(0.3f), CircleShape)
        )
    }
}

@Composable
fun ChatBubbleItem(
    message: ChatMessageEntity,
    onDeleteNote: (NoteEntity) -> Unit,
    onDeleteReminder: (ReminderEntity) -> Unit,
    onToggleReminder: (ReminderEntity) -> Unit
) {
    val isUser = message.sender == "user"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (!isUser) {
            // Little Siri Aura Symbol
            Box(
                modifier = Modifier
                    .padding(end = 8.dp, top = 4.dp)
                    .size(24.dp)
                    .background(
                        Brush.linearGradient(listOf(GlowOrbPink, GlowOrbPurple)),
                        CircleShape
                    )
                    .border(1.dp, Color.White.copy(0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Aura Indicator",
                    modifier = Modifier.size(12.dp),
                    tint = Color.White
                )
            }
        }

        Column(
            modifier = Modifier.wrapContentSize(),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            // Speech Text Bubble
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isUser) 16.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 16.dp
                ),
                color = if (isUser) PrimaryNeon.copy(alpha = 0.85f) else CosmicSurface,
                border = if (isUser) null else BorderStroke(1.dp, CosmicSurfaceCard),
                modifier = Modifier.widthIn(max = 280.dp)
            ) {
                Text(
                    text = message.text,
                    fontSize = 14.sp,
                    color = TextPrimary,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            // Optional Dynamic Visual Widget Cards
            if (message.messageType != "text" && message.extraData != null) {
                Spacer(modifier = Modifier.height(8.dp))
                AnimatedVisibility(
                    visible = true,
                    enter = expandVertically() + fadeIn()
                ) {
                    when (message.messageType) {
                        "weather" -> WeatherWidgetCard(cityName = message.extraData)
                        "note" -> NoteWidgetCard(extraData = message.extraData, onDelete = onDeleteNote)
                        "reminder" -> ReminderWidgetCard(
                            extraData = message.extraData, 
                            onCheckChanged = onToggleReminder,
                            onDelete = onDeleteReminder
                        )
                        "calculator" -> CalculatorWidgetCard(extraData = message.extraData)
                        "status" -> StatusCoreWidgetCard(param = message.extraData)
                    }
                }
            }
        }
    }
}

// ======================== CUSTOM WIDGET CARDS ========================

@Composable
fun WeatherWidgetCard(cityName: String) {
    Card(
        modifier = Modifier
            .width(260.dp)
            .border(1.dp, AccentCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = CosmicSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.radialGradient(
                        colors = listOf(AccentCyan.copy(alpha = 0.15f), Color.Transparent),
                        radius = 240f
                    )
                )
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = cityName.uppercase(Locale.getDefault()),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = TextSecondary
                    )
                    Text(
                        text = "Sunny Skies",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = TextPrimary
                    )
                }
                // Text emoji weather symbol
                Text(text = "☀️", fontSize = 34.sp)
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "72°F",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Light,
                    color = AccentCyan
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = "HUMIDITY: 40%", fontSize = 10.sp, color = TextSecondary)
                    Text(text = "WIND: 8 mph NW", fontSize = 10.sp, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
fun NoteWidgetCard(
    extraData: String,
    onDelete: (NoteEntity) -> Unit
) {
    // extraData contains: content|noteId
    val parts = extraData.split("|")
    val content = parts.getOrNull(0) ?: "Empty Content"
    val id = parts.getOrNull(1)?.toLongOrNull() ?: 0L
    val noteEntity = NoteEntity(id = id, content = content)

    Card(
        modifier = Modifier
            .width(260.dp)
            .border(1.dp, Color(0xFFEAB308).copy(0.4f), RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1C12)), // Cozy sticky pad dark amber
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top
            ) {
                Text(text = "📝", fontSize = 18.sp, modifier = Modifier.padding(top = 2.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "LOCAL NOTE SAVED",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFEAB308),
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = content,
                        fontSize = 13.sp,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            if (id > 0) {
                IconButton(
                    onClick = { onDelete(noteEntity) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Remove note",
                        tint = Color.Red.copy(0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ReminderWidgetCard(
    extraData: String,
    onCheckChanged: (ReminderEntity) -> Unit,
    onDelete: (ReminderEntity) -> Unit
) {
    // extraData contains: task|timeLabel|reminderId
    val parts = extraData.split("|")
    val task = parts.getOrNull(0) ?: "Job Task"
    val time = parts.getOrNull(1) ?: "Later Today"
    val id = parts.getOrNull(2)?.toLongOrNull() ?: 0L
    val reminderEntity = ReminderEntity(id = id, task = task, timeLabel = time)

    Card(
        modifier = Modifier
            .width(260.dp)
            .border(1.dp, SecondaryPink.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = CosmicSurface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, if (reminderEntity.isCompleted) Color.Green else SecondaryPink, CircleShape)
                        .background(if (reminderEntity.isCompleted) Color.Green.copy(0.15f) else Color.Transparent)
                        .clickable { onCheckChanged(reminderEntity) },
                    contentAlignment = Alignment.Center
                ) {
                    if (reminderEntity.isCompleted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Completed",
                            tint = Color.Green,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = task,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        textDecoration = if (reminderEntity.isCompleted) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
                    )
                    Text(
                        text = "⏰ $time",
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
                }
            }
            if (id > 0) {
                IconButton(
                    onClick = { onDelete(reminderEntity) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Reminder",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CalculatorWidgetCard(extraData: String) {
    // extraData: Expression|Result
    val parts = extraData.split("|")
    val exp = parts.getOrNull(0) ?: "Math Expression"
    val result = parts.getOrNull(1) ?: "Answer"

    Card(
        modifier = Modifier
            .width(260.dp)
            .border(1.dp, PrimaryNeon.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = CosmicSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "🧮 SYSTEM SOLVER", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextAccent)
                Box(
                    modifier = Modifier
                        .background(PrimaryNeon.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(text = "COMPUTED", fontSize = 8.sp, color = TextAccent)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = exp, fontSize = 12.sp, color = TextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "= $result",
                fontSize = 22.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = Color.Green
            )
        }
    }
}

@Composable
fun StatusCoreWidgetCard(param: String) {
    Card(
        modifier = Modifier
            .width(260.dp)
            .border(1.dp, GlowOrbCyan.copy(0.4f), RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = CosmicSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AURA STATUS UNIT",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentCyan,
                    letterSpacing = 1.sp
                )
                Text(text = "🛰️", fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = param,
                fontSize = 12.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { 0.98f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = GlowOrbCyan,
                trackColor = CosmicSurfaceCard,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Processor throughput 98% efficiency",
                fontSize = 9.sp,
                color = TextSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
