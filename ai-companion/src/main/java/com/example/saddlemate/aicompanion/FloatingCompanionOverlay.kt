package com.example.saddlemate.aicompanion

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

/**
 * Floating, draggable, translucent round AI Riding Companion button rendered above the entire app.
 *
 * - Always reachable from every screen (Karte, Planer, Ritt, Ritte, Pferd, Feedback).
 * - Can be dragged smoothly to any comfortable position on screen (clamped within screen bounds).
 * - Supports live web research (Google Search Grounding with clickable sources), camera/gallery
 *   photo upload (e.g. toxic plant check), and voice-controlled app actions with touch confirmation.
 */
@Composable
fun FloatingCompanionOverlay(
    entitlement: CompanionEntitlement,
    turns: List<CompanionTurn>,
    pendingAction: CompanionAction? = null,
    attachedPhoto: Bitmap? = null,
    listening: Boolean,
    thinking: Boolean,
    onStartVoiceInput: () -> Unit,
    onSendText: (String) -> Unit,
    onAttachPhoto: (Bitmap?) -> Unit = {},
    onConfirmAction: (CompanionAction) -> Unit = {},
    onDismissAction: () -> Unit = {},
    onResetChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheetOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val buttonSizeDp = 62.dp
        val buttonPx = with(density) { buttonSizeDp.toPx() }
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val marginPx = with(density) { 14.dp.toPx() }
        val bottomClearancePx = with(density) { 104.dp.toPx() }

        var offsetX by remember(maxW) {
            mutableFloatStateOf((maxW - buttonPx - marginPx).coerceAtLeast(marginPx))
        }
        var offsetY by remember(maxH) {
            mutableFloatStateOf((maxH - buttonPx - bottomClearancePx).coerceAtLeast(marginPx))
        }

        val pulseTransition = rememberInfiniteTransition(label = "companionPulse")
        val pulseScale by pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = if (listening || thinking || pendingAction != null) 1.09f else 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(650),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "scale",
        )

        val containerColor = when {
            pendingAction != null -> MaterialTheme.colorScheme.tertiary
            listening -> MaterialTheme.colorScheme.tertiary
            thinking -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.primary
        }

        Surface(
            onClick = { sheetOpen = true },
            shape = CircleShape,
            color = containerColor.copy(alpha = 0.78f),
            contentColor = Color.White,
            shadowElevation = 6.dp,
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.55f)),
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .size(buttonSizeDp)
                .scale(pulseScale)
                .alpha(if (sheetOpen) 0.35f else 0.92f)
                .pointerInput(maxW, maxH) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(marginPx, (maxW - buttonPx - marginPx).coerceAtLeast(marginPx))
                        offsetY = (offsetY + dragAmount.y).coerceIn(marginPx, (maxH - buttonPx - marginPx).coerceAtLeast(marginPx))
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                when {
                    thinking -> CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = Color.White,
                    )
                    listening -> Icon(
                        Icons.Filled.GraphicEq,
                        contentDescription = "Reitbegleiter hört zu",
                        modifier = Modifier.size(28.dp),
                    )
                    pendingAction != null -> Icon(
                        Icons.Filled.TouchApp,
                        contentDescription = "Aktion bestätigen",
                        modifier = Modifier.size(28.dp),
                    )
                    else -> Icon(
                        if (entitlement.isUnlocked) Icons.Filled.AutoAwesome else Icons.Filled.Lock,
                        contentDescription = "KI-Reitbegleiter öffnen",
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }

    if (sheetOpen) {
        CompanionConversationDialog(
            entitlement = entitlement,
            turns = turns,
            pendingAction = pendingAction,
            attachedPhoto = attachedPhoto,
            listening = listening,
            thinking = thinking,
            onDismiss = { sheetOpen = false },
            onStartVoiceInput = onStartVoiceInput,
            onSendText = onSendText,
            onAttachPhoto = onAttachPhoto,
            onConfirmAction = onConfirmAction,
            onDismissAction = onDismissAction,
            onResetChat = onResetChat,
        )
    }
}

@Composable
private fun CompanionConversationDialog(
    entitlement: CompanionEntitlement,
    turns: List<CompanionTurn>,
    pendingAction: CompanionAction?,
    attachedPhoto: Bitmap?,
    listening: Boolean,
    thinking: Boolean,
    onDismiss: () -> Unit,
    onStartVoiceInput: () -> Unit,
    onSendText: (String) -> Unit,
    onAttachPhoto: (Bitmap?) -> Unit,
    onConfirmAction: (CompanionAction) -> Unit,
    onDismissAction: () -> Unit,
    onResetChat: () -> Unit,
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview(),
    ) { bmp: Bitmap? ->
        if (bmp != null) onAttachPhoto(bmp)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            val bmp = runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (bmp != null) onAttachPhoto(bmp)
        }
    }

    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) {
            listState.animateScrollToItem(turns.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(min = 340.dp, max = 630.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                "KI-Reitbegleiter",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "${entitlement.planLabel} · Gemini 3.8 + Web & Foto",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row {
                        if (entitlement.isUnlocked && turns.isNotEmpty()) {
                            IconButton(onClick = onResetChat) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Neues Gespräch")
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "Schließen")
                        }
                    }
                }

                if (!entitlement.isUnlocked) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "SaddleMate Premium",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Der persönliche KI-Reitbegleiter im Ohr (Pferdewissen, Web-Recherche, Giftpflanzen-Foto-Check & Sprachsteuerung auf Handy und Smartwatch) ist Teil der Premium-Variante.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(onClick = onDismiss) { Text("Verstanden") }
                        }
                    }
                } else {
                    // Conversation history
                    if (turns.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "Sprache, Foto-Check & Live-Web-Recherche",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "• Foto machen: „Ist diese Pflanze giftig für Pferde?“\n" +
                                        "• Web-Suche: Aktuelle Fragen zu Pferden, Wetter, Orten & Alltag\n" +
                                        "• Steuerung: „Pin setzen“, „Route ausblenden“, „Letzten Ritt löschen“ (erst nach Touch-Bestätigung)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(turns, key = { it.id }) { turn ->
                                val align = if (turn.fromRider) Alignment.End else Alignment.Start
                                val bubbleColor = if (turn.fromRider) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = align,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = bubbleColor,
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            turn.attachedPhoto?.let { bmp ->
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = "Hochgeladenes Foto",
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.75f)
                                                        .height(120.dp)
                                                        .clip(RoundedCornerShape(12.dp)),
                                                    contentScale = ContentScale.Crop,
                                                )
                                            }
                                            Text(text = turn.text, style = MaterialTheme.typography.bodyMedium)
                                            if (turn.sources.isNotEmpty()) {
                                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    turn.sources.forEach { src ->
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            modifier = Modifier.clickable {
                                                                runCatching {
                                                                    context.startActivity(
                                                                        Intent(Intent.ACTION_VIEW, Uri.parse(src.url)),
                                                                    )
                                                                }
                                                            },
                                                        ) {
                                                            Icon(
                                                                Icons.Filled.Public,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(13.dp),
                                                            )
                                                            Text(
                                                                text = src.title,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Attached photo preview before sending (e.g. plant/trail photo)
                    attachedPhoto?.let { bmp ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Foto-Vorschau",
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Foto bereit zur Analyse",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "Jetzt sprechen, Frage tippen oder direkt prüfen",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onSendText("Ist das auf dem Foto giftig oder gefährlich für mein Pferd?") },
                                    enabled = !thinking,
                                ) { Text("Prüfen") }
                                IconButton(onClick = { onAttachPhoto(null) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Filled.Close, contentDescription = "Foto entfernen", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    // Touch-confirmation card for any proposed AI app action
                    pendingAction?.let { action ->
                        ActionConfirmationCard(
                            action = action,
                            onConfirm = { onConfirmAction(action) },
                            onDismiss = onDismissAction,
                        )
                    }

                    // Voice CTA + Camera / Gallery photo buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onStartVoiceInput,
                            enabled = !thinking,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(
                                if (listening) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                                contentDescription = null,
                            )
                            Text(
                                when {
                                    listening -> " Höre zu …"
                                    thinking -> " Denkt …"
                                    attachedPhoto != null -> " Zum Foto fragen"
                                    else -> " Jetzt sprechen"
                                },
                            )
                        }
                        Surface(
                            onClick = { cameraLauncher.launch(null) },
                            enabled = !thinking,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.CameraAlt,
                                    contentDescription = "Foto aufnehmen",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !thinking,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.PhotoLibrary,
                                    contentDescription = "Foto aus Galerie wählen",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }

                    // Quick text input row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = {
                                Text(
                                    if (attachedPhoto != null) "Frage zum Foto…" else "Oder Frage / Befehl eintippen…",
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                val q = draft.trim()
                                if (q.isNotEmpty() || attachedPhoto != null) {
                                    draft = ""
                                    onSendText(q)
                                }
                            },
                            enabled = (draft.isNotBlank() || attachedPhoto != null) && !thinking,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Senden")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionConfirmationCard(
    action: CompanionAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val container = if (action.isDestructive) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val onContainer = if (action.isDestructive) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = container,
        border = BorderStroke(1.dp, onContainer.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (action.isDestructive) Icons.Filled.DeleteForever else Icons.Filled.TouchApp,
                    contentDescription = null,
                    tint = onContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = onContainer,
                )
            }
            Text(
                text = action.description,
                style = MaterialTheme.typography.bodySmall,
                color = onContainer,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = if (action.isDestructive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" ${action.confirmLabel}")
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Abbrechen")
                }
            }
        }
    }
}
