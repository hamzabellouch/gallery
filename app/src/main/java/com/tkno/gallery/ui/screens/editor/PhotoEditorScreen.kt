package com.tkno.gallery.ui.screens.editor

import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.ui.components.CustomIcons
import com.tkno.gallery.util.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class EditorTab {
    TRANSFORM,
    FILTERS,
    ADJUSTMENTS,
    DECORATIONS
}

enum class DecorationSubTab {
    DRAW,
    STICKERS,
    TEXT
}

private val EditorAccentBlue = Color(0xFF8AB4F8)

private data class PhotoEditorHistoryState(
    val rotationAngle: Float = 0f,
    val fineRotationAngle: Float = 0f,
    val isFlippedHorizontally: Boolean = false,
    val selectedFilter: FilterType = FilterType.NONE,
    val cropRectNormalized: RectF? = null,
    val selectedAspectRatio: String = "Free",
    val toneAdjustments: ToneAdjustments = ToneAdjustments(),
    val strokes: List<DrawStroke> = emptyList(),
    val textItems: List<TextItem> = emptyList()
)

@Composable
fun PhotoEditorScreen(
    mediaItem: MediaItem,
    onNavigateBack: () -> Unit,
    onSaveSuccess: (Uri) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val history = remember { mutableStateListOf(PhotoEditorHistoryState()) }
    var historyIndex by remember { mutableIntStateOf(0) }

    val currentState = history.getOrElse(historyIndex) { PhotoEditorHistoryState() }
    val rotationAngle = currentState.rotationAngle
    val fineRotationAngle = currentState.fineRotationAngle
    val isFlippedHorizontally = currentState.isFlippedHorizontally
    val selectedFilter = currentState.selectedFilter
    val cropRectNormalized = currentState.cropRectNormalized
    val selectedAspectRatio = currentState.selectedAspectRatio
    val toneAdjustments = currentState.toneAdjustments
    val strokes = currentState.strokes
    val textItems = currentState.textItems

    val canUndo = historyIndex > 0
    val canRedo = historyIndex < history.size - 1

    fun pushState(newState: PhotoEditorHistoryState) {
        if (newState == currentState) return
        while (history.size > historyIndex + 1) {
            history.removeAt(history.size - 1)
        }
        history.add(newState)
        historyIndex = history.size - 1
    }

    fun undo() {
        if (canUndo) historyIndex--
    }

    fun redo() {
        if (canRedo) historyIndex++
    }

    // Tabs & Tool Selection State (Defaults to TRANSFORM/Crop on enter)
    var activeTab by remember { mutableStateOf(EditorTab.TRANSFORM) }
    var decorationSubTab by remember { mutableStateOf(DecorationSubTab.DRAW) }
    var activeAdjustment by remember { mutableStateOf(AdjustmentType.BRIGHTNESS) }

    // Drawing state
    var activePen by remember { mutableStateOf(PenType.PENCIL) }
    var penThickness by remember { mutableFloatStateOf(12f) }
    var penOpacity by remember { mutableFloatStateOf(1f) }
    var penColor by remember { mutableStateOf(Color(0xFFE53935)) }
    var showPenSettings by remember { mutableStateOf(false) }
    val activeStrokePoints = remember { mutableStateListOf<DrawPoint>() }

    // Text tool state
    var showTextInputDialog by remember { mutableStateOf(false) }
    var editingTextContent by remember { mutableStateOf("") }
    var editingTextColor by remember { mutableStateOf(Color.White) }
    var editingTextAlign by remember { mutableIntStateOf(1) } // 0=Left, 1=Center, 2=Right
    var editingTextHasBackground by remember { mutableStateOf(false) }
    var editingTextIsBold by remember { mutableStateOf(false) }

    var showDiscardDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    val hasChanges = remember(
        rotationAngle, fineRotationAngle, isFlippedHorizontally, selectedFilter,
        cropRectNormalized, toneAdjustments, strokes, textItems
    ) {
        val normalizedAngle = ((rotationAngle % 360f) + 360f) % 360f
        normalizedAngle != 0f || fineRotationAngle != 0f || isFlippedHorizontally ||
                selectedFilter != FilterType.NONE || cropRectNormalized != null ||
                !toneAdjustments.isDefault() || strokes.isNotEmpty() || textItems.isNotEmpty()
    }

    val animatedRotation by animateFloatAsState(
        targetValue = rotationAngle,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "rotationAnimation"
    )

    // Sampled high-res bitmap for main editor & crop tool
    var editorBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isImageLoading by remember { mutableStateOf(true) }
    var imageLoadError by remember { mutableStateOf<String?>(null) }
    var retryTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(mediaItem.uri, retryTrigger) {
        isImageLoading = true
        imageLoadError = null
        try {
            val bmp = kotlinx.coroutines.withTimeoutOrNull(10000L) {
                ImageFilterUtils.decodeSampledBitmapFromUri(
                    context = context,
                    uri = mediaItem.uri,
                    reqWidth = 2048,
                    reqHeight = 2048,
                    fallbackPath = mediaItem.path
                )
            }
            if (bmp != null) {
                editorBitmap = bmp
                isImageLoading = false
                imageLoadError = null
            } else {
                isImageLoading = false
                imageLoadError = "Unable to load image. The format may be unsupported or restricted."
            }
        } catch (e: Throwable) {
            isImageLoading = false
            imageLoadError = e.localizedMessage ?: "Failed to load image"
        }
    }

    // Sampled small thumbnail for filter preview chips
    var previewThumbnailBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(mediaItem.uri, retryTrigger) {
        previewThumbnailBitmap = ImageFilterUtils.decodeSampledBitmapFromUri(
            context = context,
            uri = mediaItem.uri,
            reqWidth = 140,
            reqHeight = 140,
            fallbackPath = mediaItem.path
        )
    }

    // Cropped sub-bitmap for display when in non-transform tabs
    val displayBitmap = remember(
        editorBitmap, rotationAngle, fineRotationAngle, isFlippedHorizontally, cropRectNormalized
    ) {
        val bmp = editorBitmap ?: return@remember null
        ImageFilterUtils.createCroppedBitmap(
            sourceBitmap = bmp,
            rotationAngle = rotationAngle,
            fineRotationAngle = fineRotationAngle,
            isFlippedHorizontally = isFlippedHorizontally,
            cropRectNormalized = cropRectNormalized
        )
    }

    val uncroppedIntrinsicSize = remember(editorBitmap, mediaItem) {
        val bmp = editorBitmap
        if (bmp != null) {
            Size(bmp.width.toFloat(), bmp.height.toFloat())
        } else if (mediaItem.width > 0 && mediaItem.height > 0) {
            Size(mediaItem.width.toFloat(), mediaItem.height.toFloat())
        } else {
            Size.Zero
        }
    }

    var canvasSize by remember { mutableStateOf(Size.Zero) }

    // Hardware accelerated combined color matrix (Base Filter + 8 Tone Adjustments)
    val composeColorMatrix = remember(selectedFilter, toneAdjustments) {
        ImageFilterUtils.getCombinedComposeColorMatrix(selectedFilter, toneAdjustments)
    }
    val colorFilter = remember(composeColorMatrix) {
        composeColorMatrix?.let { ColorFilter.colorMatrix(it) }
    }

    BackHandler {
        if (showPenSettings) {
            showPenSettings = false
        } else if (hasChanges) {
            showDiscardDialog = true
        } else {
            onNavigateBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar: Back, Revert, and Save
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (hasChanges) {
                            showDiscardDialog = true
                        } else {
                            onNavigateBack()
                        }
                    }
                ) {
                    Icon(
                        imageVector = CustomIcons.ChevronLeft,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Revert button
                    TextButton(
                        onClick = {
                            if (hasChanges) {
                                pushState(PhotoEditorHistoryState())
                            }
                        },
                        enabled = hasChanges
                    ) {
                        Text(
                            text = "Revert",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (hasChanges) Color.White else Color.White.copy(alpha = 0.35f)
                        )
                    }

                    // Save button
                    Button(
                        onClick = {
                            if (!hasChanges || isSaving) return@Button
                            isSaving = true
                            coroutineScope.launch {
                                val savedUri = ImageFilterUtils.saveEditedImage(
                                    context = context,
                                    originalUri = mediaItem.uri,
                                    originalName = mediaItem.name,
                                    rotationAngle = rotationAngle,
                                    cropRectNormalized = cropRectNormalized,
                                    filterType = selectedFilter,
                                    toneAdjustments = toneAdjustments,
                                    strokes = strokes,
                                    textItems = textItems,
                                    isFlippedHorizontally = isFlippedHorizontally,
                                    fineRotationAngle = fineRotationAngle
                                )
                                isSaving = false
                                if (savedUri != null) {
                                    Toast.makeText(context, "Saved copy to Gallery", Toast.LENGTH_SHORT).show()
                                    onSaveSuccess(savedUri)
                                } else {
                                    Toast.makeText(context, "Failed to save image", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = hasChanges && !isSaving && editorBitmap != null && !isImageLoading,
                        shape = RoundedCornerShape(20.dp),
                        elevation = ButtonDefaults.buttonElevation(
                            defaultElevation = 0.dp,
                            pressedElevation = 0.dp,
                            focusedElevation = 0.dp,
                            hoveredElevation = 0.dp,
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFA8C7FA),
                            contentColor = Color(0xFF062E6F),
                            disabledContainerColor = Color(0xFF1E1E1E),
                            disabledContentColor = Color.White.copy(alpha = 0.35f)
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color(0xFF062E6F),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = "Save",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Main Image Canvas Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .onGloballyPositioned { coordinates ->
                        canvasSize = coordinates.size.toSize()
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isImageLoading) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(36.dp),
                            color = EditorAccentBlue,
                            strokeWidth = 3.dp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Loading photo...",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 14.sp
                        )
                    }
                } else if (imageLoadError != null || editorBitmap == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.BrokenImage,
                            contentDescription = "Error",
                            tint = Color(0xFFF28B82),
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Unable to load image",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = imageLoadError ?: "The file could not be read or decoded.",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FilledTonalButton(
                                onClick = onNavigateBack,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color(0xFF383A42),
                                    contentColor = Color.White
                                )
                            ) {
                                Text("Back")
                            }
                            Button(
                                onClick = { retryTrigger++ },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFA8C7FA),
                                    contentColor = Color(0xFF062E6F)
                                )
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                } else if (activeTab == EditorTab.TRANSFORM) {
                    TransformCropCanvas(
                        bitmap = editorBitmap,
                        rotationAngle = rotationAngle,
                        fineRotationAngle = fineRotationAngle,
                        isFlippedHorizontally = isFlippedHorizontally,
                        cropRectNormalized = cropRectNormalized,
                        selectedFilter = selectedFilter,
                        toneAdjustments = toneAdjustments,
                        onCropChange = { newCrop ->
                            pushState(
                                currentState.copy(
                                    cropRectNormalized = newCrop,
                                    selectedAspectRatio = if (newCrop == null) "Free" else "Custom"
                                )
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Standard image display with live filters, adjustments, strokes, and text
                    val bmp = displayBitmap
                    if (bmp != null) {
                        val cw = canvasSize.width
                        val ch = canvasSize.height
                        val scale = if (cw > 0f && ch > 0f && bmp.width > 0 && bmp.height > 0) {
                            kotlin.math.min(cw / bmp.width.toFloat(), ch / bmp.height.toFloat())
                        } else 1f
                        val dispW = bmp.width * scale
                        val dispH = bmp.height * scale

                        Box(
                            modifier = Modifier.size(
                                width = with(LocalDensity.current) { dispW.toDp() },
                                height = with(LocalDensity.current) { dispH.toDp() }
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Editing Image",
                                modifier = Modifier.fillMaxSize(),
                                colorFilter = colorFilter,
                                contentScale = ContentScale.Fit
                            )

                            // Drawing Canvas Layer (active during Decorations -> Draw)
                            val isDrawActive = activeTab == EditorTab.DECORATIONS && decorationSubTab == DecorationSubTab.DRAW

                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (isDrawActive) {
                                            Modifier.pointerInput(activePen, penColor, penThickness, penOpacity) {
                                                detectDragGestures(
                                                    onDragStart = { offset ->
                                                        activeStrokePoints.clear()
                                                        activeStrokePoints.add(
                                                            DrawPoint(
                                                                x = offset.x / size.width.toFloat(),
                                                                y = offset.y / size.height.toFloat()
                                                            )
                                                        )
                                                    },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        activeStrokePoints.add(
                                                            DrawPoint(
                                                                x = change.position.x / size.width.toFloat(),
                                                                y = change.position.y / size.height.toFloat()
                                                            )
                                                        )
                                                    },
                                                    onDragEnd = {
                                                        if (activeStrokePoints.size >= 2) {
                                                            val newStroke = DrawStroke(
                                                                points = activeStrokePoints.toList(),
                                                                color = penColor.value.toLong(),
                                                                strokeWidth = penThickness,
                                                                opacity = penOpacity,
                                                                penType = activePen
                                                            )
                                                            pushState(currentState.copy(strokes = currentState.strokes + newStroke))
                                                        }
                                                        activeStrokePoints.clear()
                                                    }
                                                )
                                            }
                                        } else Modifier
                                    )
                            ) {
                                val w = size.width
                                val h = size.height

                                // Draw previously saved strokes
                                for (stroke in strokes) {
                                    renderStroke(stroke, w, h)
                                }
                                // Draw active in-progress stroke
                                if (activeStrokePoints.size >= 2) {
                                    val inProgressStroke = DrawStroke(
                                        points = activeStrokePoints.toList(),
                                        color = penColor.value.toLong(),
                                        strokeWidth = penThickness,
                                        opacity = penOpacity,
                                        penType = activePen
                                    )
                                    renderStroke(inProgressStroke, w, h)
                                }
                            }

                            // Text Items Layer
                            for (textItem in textItems) {
                                var posXNorm by remember(textItem.id) { mutableFloatStateOf(textItem.positionXNormalized) }
                                var posYNorm by remember(textItem.id) { mutableFloatStateOf(textItem.positionYNormalized) }

                                Box(
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    val offsetX = (posXNorm * dispW).roundToInt()
                                    val offsetY = (posYNorm * dispH).roundToInt()

                                    Box(
                                        modifier = Modifier
                                            .offset { IntOffset(offsetX, offsetY) }
                                            .pointerInput(textItem.id) {
                                                detectDragGestures { change, dragAmount ->
                                                    change.consume()
                                                    if (dispW > 0 && dispH > 0) {
                                                        posXNorm = (posXNorm + dragAmount.x / dispW).coerceIn(0f, 1f)
                                                        posYNorm = (posYNorm + dragAmount.y / dispH).coerceIn(0f, 1f)
                                                        val updatedList = textItems.map {
                                                            if (it.id == textItem.id) it.copy(positionXNormalized = posXNorm, positionYNormalized = posYNorm) else it
                                                        }
                                                        pushState(currentState.copy(textItems = updatedList))
                                                    }
                                                }
                                            }
                                            .then(
                                                if (textItem.hasBackground) {
                                                    Modifier
                                                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                                } else {
                                                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                }
                                            )
                                    ) {
                                        Text(
                                            text = textItem.text,
                                            color = Color(textItem.color.toULong()),
                                            fontSize = textItem.fontSizeSp.sp,
                                            fontWeight = if (textItem.isBold) FontWeight.Bold else FontWeight.Normal,
                                            textAlign = when (textItem.textAlign) {
                                                0 -> TextAlign.Start
                                                2 -> TextAlign.End
                                                else -> TextAlign.Center
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(36.dp),
                            color = EditorAccentBlue,
                            strokeWidth = 3.dp
                        )
                    }
                }
            }

            // Controls Deck (Tab Specific Content)
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "ControlDeckTransition"
            ) { tab ->
                when (tab) {
                    EditorTab.TRANSFORM -> {
                        // Transform Mode Controls
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // 1. Aspect Ratio Chips Selector (at the top)
                            val rawW = editorBitmap?.width?.toFloat() ?: uncroppedIntrinsicSize.width.takeIf { it > 0f } ?: 1080f
                            val rawH = editorBitmap?.height?.toFloat() ?: uncroppedIntrinsicSize.height.takeIf { it > 0f } ?: 1920f
                            val rot90 = (((rotationAngle) % 360f) + 360f) % 360f
                            val is90or270 = rot90 == 90f || rot90 == 270f
                            val orientedW = if (is90or270) rawH else rawW
                            val orientedH = if (is90or270) rawW else rawH

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val ratios = listOf("Free", "Original", "1:1", "4:3", "3:4", "16:9", "9:16")
                                ratios.forEach { ratio ->
                                    val isSelected = selectedAspectRatio == ratio
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            val imgRatio = if (orientedH > 0f) orientedW / orientedH else 1f
                                            val targetRatio: Float? = when (ratio) {
                                                "Free" -> null
                                                "Original" -> imgRatio
                                                "1:1" -> 1f
                                                "4:3" -> 4f / 3f
                                                "3:4" -> 3f / 4f
                                                "16:9" -> 16f / 9f
                                                "9:16" -> 9f / 16f
                                                else -> null
                                            }

                                            val newCrop = if (targetRatio == null) {
                                                null
                                            } else {
                                                val rNorm = targetRatio / imgRatio
                                                val (normW, normH) = if (rNorm <= 1f) {
                                                    rNorm to 1f
                                                } else {
                                                    1f to (1f / rNorm)
                                                }
                                                val newLeft = (1f - normW) / 2f
                                                val newTop = (1f - normH) / 2f
                                                RectF(newLeft, newTop, newLeft + normW, newTop + normH)
                                            }
                                            pushState(currentState.copy(cropRectNormalized = newCrop, selectedAspectRatio = ratio))
                                        },
                                        label = { Text(ratio, fontSize = 13.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = EditorAccentBlue,
                                            selectedLabelColor = Color.Black,
                                            containerColor = Color(0xFF1E1E1E),
                                            labelColor = Color.White
                                        )
                                    )
                                }
                            }

                            // 2. Action Capsule (Rotate 90, Flip Horizontal) & Undo/Redo Row (in the middle)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 2-Button Capsule: Rotate 90 & Flip Horizontal (Height 44dp)
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFF1E1E1E),
                                    modifier = Modifier.height(44.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    ) {
                                        // Rotate 90 deg counter-clockwise
                                        IconButton(
                                            onClick = {
                                                pushState(currentState.copy(rotationAngle = rotationAngle - 90f))
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.RotateLeft,
                                                contentDescription = "Rotate 90",
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        // Flip Horizontal
                                        IconButton(
                                            onClick = {
                                                pushState(currentState.copy(isFlippedHorizontally = !isFlippedHorizontally))
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = CustomIcons.FlipHorizontal,
                                                contentDescription = "Flip Horizontal",
                                                tint = if (isFlippedHorizontally) EditorAccentBlue else Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Undo Circle (Size 44dp)
                                Surface(
                                    onClick = { undo() },
                                    enabled = canUndo,
                                    shape = CircleShape,
                                    color = Color(0xFF1E1E1E),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = CustomIcons.Undo,
                                            contentDescription = "Undo",
                                            tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.3f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Redo Circle (Size 44dp)
                                Surface(
                                    onClick = { redo() },
                                    enabled = canRedo,
                                    shape = CircleShape,
                                    color = Color(0xFF1E1E1E),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = CustomIcons.Redo,
                                            contentDescription = "Redo",
                                            tint = if (canRedo) Color.White else Color.White.copy(alpha = 0.3f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            // 3. Horizontal Angle Ruler / Degree Slider (-45° to +45°)
                            AngleRulerSlider(
                                currentAngle = fineRotationAngle,
                                onAngleChange = { newAngle ->
                                    pushState(currentState.copy(fineRotationAngle = newAngle))
                                }
                            )
                        }
                    }

                    EditorTab.FILTERS -> {
                        // Filters Mode: Shown ONLY when Filters Tab is active
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Filter Carousel Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val allFilters = FilterType.values()
                                allFilters.forEachIndexed { index, filter ->
                                    FilterThumbnailItem(
                                        filter = filter,
                                        isSelected = (selectedFilter == filter),
                                        previewBitmap = previewThumbnailBitmap,
                                        imageUri = mediaItem.uri,
                                        onClick = {
                                            pushState(currentState.copy(selectedFilter = filter))
                                        }
                                    )

                                    if (index == 1) {
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 2.dp)
                                                .width(1.dp)
                                                .height(44.dp)
                                                .background(Color.White.copy(alpha = 0.25f))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    EditorTab.ADJUSTMENTS -> {
                        // Sun Adjustments: 8 Tools + Slider
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Active Tool Title & Current Value
                            val currentVal = toneAdjustments.getValue(activeAdjustment)
                            Text(
                                text = "${activeAdjustment.displayName}  ${if (currentVal > 0) "+${currentVal.roundToInt()}" else "${currentVal.roundToInt()}"}",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            // Slider (-100 to +100, center at 0)
                            Slider(
                                value = currentVal,
                                onValueChange = { newVal ->
                                    val updatedTones = toneAdjustments.withValue(activeAdjustment, newVal)
                                    pushState(currentState.copy(toneAdjustments = updatedTones))
                                },
                                valueRange = -100f..100f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                                )
                            )

                            // Horizontal Scrollable Circular Buttons (8 Tools)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val adjustmentList = AdjustmentType.values()
                                adjustmentList.forEach { type ->
                                    val isSelected = activeAdjustment == type
                                    val hasValue = toneAdjustments.getValue(type) != 0f

                                    Surface(
                                        onClick = { activeAdjustment = type },
                                        shape = CircleShape,
                                        color = if (isSelected) Color(0xFF2C2C2C) else Color(0xFF1E1E1E),
                                        border = if (isSelected) BorderStroke(2.dp, Color.White) else if (hasValue) BorderStroke(1.dp, EditorAccentBlue) else null,
                                        modifier = Modifier.size(50.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Icon(
                                                imageVector = getAdjustmentIcon(type),
                                                contentDescription = type.displayName,
                                                tint = if (isSelected || hasValue) Color.White else Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    EditorTab.DECORATIONS -> {
                        // Emoji/Decorations: Sub-tabs (Draw, Stickers, Text) + Tools
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Sub-tabs: Draw, Stickers, Text
                            Row(
                                modifier = Modifier.padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(28.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Draw",
                                    fontSize = 15.sp,
                                    fontWeight = if (decorationSubTab == DecorationSubTab.DRAW) FontWeight.Bold else FontWeight.Medium,
                                    color = if (decorationSubTab == DecorationSubTab.DRAW) EditorAccentBlue else Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.clickable { decorationSubTab = DecorationSubTab.DRAW }
                                )

                                Text(
                                    text = "Stickers",
                                    fontSize = 15.sp,
                                    fontWeight = if (decorationSubTab == DecorationSubTab.STICKERS) FontWeight.Bold else FontWeight.Medium,
                                    color = if (decorationSubTab == DecorationSubTab.STICKERS) EditorAccentBlue else Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.clickable {
                                        Toast.makeText(context, "Stickers coming soon", Toast.LENGTH_SHORT).show()
                                    }
                                )

                                Text(
                                    text = "Text",
                                    fontSize = 15.sp,
                                    fontWeight = if (decorationSubTab == DecorationSubTab.TEXT) FontWeight.Bold else FontWeight.Medium,
                                    color = if (decorationSubTab == DecorationSubTab.TEXT) EditorAccentBlue else Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.clickable {
                                        decorationSubTab = DecorationSubTab.TEXT
                                        showTextInputDialog = true
                                    }
                                )
                            }

                            // Sub-tab Content
                            when (decorationSubTab) {
                                DecorationSubTab.DRAW -> {
                                    // Drawing Tools Capsule: Pencil, Marker, Pattern, Eraser | Undo, Redo
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF1E1E1E),
                                        modifier = Modifier.height(44.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        ) {
                                            // Pencil
                                            IconButton(
                                                onClick = {
                                                    if (activePen == PenType.PENCIL) {
                                                        showPenSettings = !showPenSettings
                                                    } else {
                                                        activePen = PenType.PENCIL
                                                    }
                                                },
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = CustomIcons.PenPencil,
                                                    contentDescription = "Pencil",
                                                    tint = if (activePen == PenType.PENCIL) penColor else Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            // Marker
                                            IconButton(
                                                onClick = {
                                                    if (activePen == PenType.MARKER) {
                                                        showPenSettings = !showPenSettings
                                                    } else {
                                                        activePen = PenType.MARKER
                                                    }
                                                },
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = CustomIcons.PenMarker,
                                                    contentDescription = "Marker",
                                                    tint = if (activePen == PenType.MARKER) penColor else Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            // Pattern Pen
                                            IconButton(
                                                onClick = {
                                                    if (activePen == PenType.MOSAIC) {
                                                        showPenSettings = !showPenSettings
                                                    } else {
                                                        activePen = PenType.MOSAIC
                                                    }
                                                },
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = CustomIcons.PenPattern,
                                                    contentDescription = "Pattern",
                                                    tint = if (activePen == PenType.MOSAIC) penColor else Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            // Eraser
                                            IconButton(
                                                onClick = { activePen = PenType.ERASER },
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = CustomIcons.Eraser,
                                                    contentDescription = "Eraser",
                                                    tint = if (activePen == PenType.ERASER) EditorAccentBlue else Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            // Divider
                                            Box(
                                                modifier = Modifier
                                                    .width(1.dp)
                                                    .height(20.dp)
                                                    .background(Color.White.copy(alpha = 0.3f))
                                            )

                                            // Undo Stroke
                                            IconButton(
                                                onClick = { undo() },
                                                enabled = canUndo,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = CustomIcons.Undo,
                                                    contentDescription = "Undo Stroke",
                                                    tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }

                                            // Redo Stroke
                                            IconButton(
                                                onClick = { redo() },
                                                enabled = canRedo,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = CustomIcons.Redo,
                                                    contentDescription = "Redo Stroke",
                                                    tint = if (canRedo) Color.White else Color.White.copy(alpha = 0.3f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                DecorationSubTab.TEXT -> {
                                    // Text Mode Quick Bar
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = { showTextInputDialog = true },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C2C2C)),
                                            shape = RoundedCornerShape(20.dp),
                                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
                                        ) {
                                            Text("+ Add Text", color = Color.White, fontSize = 14.sp)
                                        }
                                    }
                                }

                                else -> {}
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Floating Navigation Capsule: 5 Icons (Transform, Filters, Sun, Smiley, More) - Height 44dp
            Surface(
                shape = CircleShape,
                color = Color(0xFF1E1E1E),
                contentColor = Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .height(44.dp)
                    .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    // 1. Transform / Crop
                    IconButton(
                        onClick = { activeTab = EditorTab.TRANSFORM },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Crop,
                            contentDescription = "Crop",
                            tint = if (activeTab == EditorTab.TRANSFORM) EditorAccentBlue else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 2. Filters
                    IconButton(
                        onClick = { activeTab = EditorTab.FILTERS },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = CustomIcons.FilterVenn,
                            contentDescription = "Filters",
                            tint = if (activeTab == EditorTab.FILTERS) EditorAccentBlue else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 3. Adjustments (Sun)
                    IconButton(
                        onClick = { activeTab = EditorTab.ADJUSTMENTS },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = CustomIcons.Sun,
                            contentDescription = "Adjustments",
                            tint = if (activeTab == EditorTab.ADJUSTMENTS) EditorAccentBlue else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 4. Decorations (Smiley)
                    IconButton(
                        onClick = { activeTab = EditorTab.DECORATIONS },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = CustomIcons.Smiley,
                            contentDescription = "Decorations",
                            tint = if (activeTab == EditorTab.DECORATIONS) EditorAccentBlue else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 5. More Options (Three dots)
                    IconButton(
                        onClick = {
                            Toast.makeText(context, "More tools coming soon", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }

        // Pen Settings Popup Sheet (Appears when clicking selected pen)
        if (showPenSettings && activeTab == EditorTab.DECORATIONS && decorationSubTab == DecorationSubTab.DRAW) {
            PenSettingsPopup(
                thickness = penThickness,
                onThicknessChange = { penThickness = it },
                opacity = penOpacity,
                onOpacityChange = { penOpacity = it },
                selectedColor = penColor,
                onColorChange = { penColor = it },
                onClose = { showPenSettings = false }
            )
        }

        // Text Input & Customization Dialog
        if (showTextInputDialog) {
            TextInputDialog(
                initialText = editingTextContent,
                initialColor = editingTextColor,
                initialAlign = editingTextAlign,
                initialHasBg = editingTextHasBackground,
                initialIsBold = editingTextIsBold,
                onDismiss = { showTextInputDialog = false },
                onDone = { text, color, align, hasBg, isBold ->
                    showTextInputDialog = false
                    if (text.isNotBlank()) {
                        val newItem = TextItem(
                            text = text,
                            color = color.value.toLong(),
                            textAlign = align,
                            hasBackground = hasBg,
                            isBold = isBold,
                            positionXNormalized = 0.5f,
                            positionYNormalized = 0.5f
                        )
                        pushState(currentState.copy(textItems = currentState.textItems + newItem))
                    }
                }
            )
        }

        // Discard Changes Dialog
        if (showDiscardDialog) {
            DiscardChangesDialog(
                onKeepEditing = { showDiscardDialog = false },
                onDiscard = {
                    showDiscardDialog = false
                    onNavigateBack()
                }
            )
        }
    }
}

// Helper to render stroke on Canvas
private fun androidx.compose.ui.graphics.drawscope.DrawScope.renderStroke(
    stroke: DrawStroke,
    canvasW: Float,
    canvasH: Float
) {
    if (stroke.points.size < 2) return
    val path = Path()
    val p0 = stroke.points[0]
    path.moveTo(p0.x * canvasW, p0.y * canvasH)
    for (i in 1 until stroke.points.size) {
        val p = stroke.points[i]
        path.lineTo(p.x * canvasW, p.y * canvasH)
    }

    val drawColor = if (stroke.penType == PenType.ERASER) Color.Black else Color(stroke.color.toULong()).copy(alpha = stroke.opacity)
    drawPath(
        path = path,
        color = drawColor,
        style = Stroke(
            width = stroke.strokeWidth,
            cap = if (stroke.penType == PenType.MARKER) StrokeCap.Square else StrokeCap.Round,
            join = StrokeJoin.Round
        ),
        blendMode = if (stroke.penType == PenType.ERASER) BlendMode.Clear else BlendMode.SrcOver
    )
}

// Icon mapper for 8 adjustment tools
private fun getAdjustmentIcon(type: AdjustmentType): ImageVector = when (type) {
    AdjustmentType.BRIGHTNESS -> CustomIcons.Sun
    AdjustmentType.EXPOSURE -> CustomIcons.Exposure
    AdjustmentType.CONTRAST -> CustomIcons.Contrast
    AdjustmentType.HIGHLIGHTS -> CustomIcons.Highlights
    AdjustmentType.SHADOWS -> CustomIcons.Shadows
    AdjustmentType.SATURATION -> CustomIcons.Saturation
    AdjustmentType.TINT -> CustomIcons.Tint
    AdjustmentType.TEMPERATURE -> CustomIcons.Temperature
}

// Pen Settings Popup Dialog (Identical to Screenshots)
@Composable
private fun BoxScope.PenSettingsPopup(
    thickness: Float,
    onThicknessChange: (Float) -> Unit,
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    selectedColor: Color,
    onColorChange: (Color) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF212121),
        shadowElevation = 16.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 20.dp, vertical = 72.dp)
            .fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header with Close Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pen settings",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Thickness Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Slider(
                    value = thickness,
                    onValueChange = onThicknessChange,
                    valueRange = 2f..70f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = selectedColor,
                        activeTrackColor = selectedColor,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${thickness.roundToInt()}",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.width(28.dp),
                    textAlign = TextAlign.End
                )
            }

            // Opacity Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Slider(
                    value = opacity,
                    onValueChange = onOpacityChange,
                    valueRange = 0.1f..1f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = selectedColor.copy(alpha = opacity),
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${(opacity * 100).roundToInt()}",
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.width(28.dp),
                    textAlign = TextAlign.End
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Color Palette Selector Row
            val colors = listOf(
                Color(0xFFE53935), // Red
                Color(0xFFFB8C00), // Orange
                Color(0xFFFFEB3B), // Yellow
                Color(0xFF00E676), // Green
                Color(0xFF00E5FF), // Cyan
                Color(0xFF2979FF), // Blue
                Color(0xFF212121), // Black
                Color(0xFFFFFFFF), // White
                Color(0xFFD500F9)  // Magenta
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                colors.forEach { c ->
                    val isChosen = selectedColor == c
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .background(c, CircleShape)
                            .border(
                                width = if (isChosen) 2.dp else 1.dp,
                                color = if (isChosen) Color.White else Color.White.copy(alpha = 0.3f),
                                shape = CircleShape
                            )
                            .clickable { onColorChange(c) }
                    ) {
                        if (isChosen) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = if (c == Color.White) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// Text Input & Customization Dialog
@Composable
private fun TextInputDialog(
    initialText: String,
    initialColor: Color,
    initialAlign: Int,
    initialHasBg: Boolean,
    initialIsBold: Boolean,
    onDismiss: () -> Unit,
    onDone: (String, Color, Int, Boolean, Boolean) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    var color by remember { mutableStateOf(initialColor) }
    var align by remember { mutableIntStateOf(initialAlign) }
    var hasBg by remember { mutableStateOf(initialHasBg) }
    var isBold by remember { mutableStateOf(initialIsBold) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF1E1E1E),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header (Cancel & Done)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                    }
                    TextButton(onClick = { onDone(text, color, align, hasBg, isBold) }) {
                        Text("Done", color = Color(0xFFA8C7FA), fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Text Input Area with Live Styling Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp)
                        .background(
                            if (hasBg) Color.Black.copy(alpha = 0.6f) else Color.Transparent,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = TextStyle(
                            color = color,
                            fontSize = 24.sp,
                            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                            textAlign = when (align) {
                                0 -> TextAlign.Start
                                2 -> TextAlign.End
                                else -> TextAlign.Center
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (text.isEmpty()) {
                        Text(
                            text = "Enter text...",
                            color = Color.White.copy(alpha = 0.4f),
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Toolbar: Alignment, Bold, [T] Background
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Alignment
                    IconButton(
                        onClick = {
                            align = (align + 1) % 3
                        }
                    ) {
                        Icon(
                            imageVector = when (align) {
                                0 -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                2 -> Icons.AutoMirrored.Filled.FormatAlignRight
                                else -> Icons.Default.FormatAlignCenter
                            },
                            contentDescription = "Alignment",
                            tint = Color.White
                        )
                    }

                    // Bold toggle
                    IconButton(onClick = { isBold = !isBold }) {
                        Text(
                            text = "B",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isBold) EditorAccentBlue else Color.White
                        )
                    }

                    // Background toggle [T]
                    IconButton(onClick = { hasBg = !hasBg }) {
                        Icon(
                            imageVector = CustomIcons.TextBackground,
                            contentDescription = "Text Background",
                            tint = if (hasBg) EditorAccentBlue else Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Color choices row
                val textColors = listOf(
                    Color.White, Color.Black, Color(0xFFFFEB3B), Color(0xFFE53935),
                    Color(0xFF2979FF), Color(0xFF00E676), Color(0xFFFB8C00)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    textColors.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(c, CircleShape)
                                .border(
                                    width = if (color == c) 2.dp else 1.dp,
                                    color = if (color == c) EditorAccentBlue else Color.White.copy(alpha = 0.3f),
                                    shape = CircleShape
                                )
                                .clickable { color = c }
                        )
                    }
                }
            }
        }
    }
}

// Horizontal Angle Ruler Slider with center blue indicator
@Composable
private fun AngleRulerSlider(
    currentAngle: Float,
    onAngleChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Slider(
            value = currentAngle,
            onValueChange = onAngleChange,
            valueRange = -45f..45f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = EditorAccentBlue,
                activeTrackColor = EditorAccentBlue,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "${currentAngle.roundToInt()}°",
            color = Color.White,
            fontSize = 13.sp,
            modifier = Modifier.width(32.dp),
            textAlign = TextAlign.End
        )
    }
}

// Filter Thumbnail Item
@Composable
private fun FilterThumbnailItem(
    filter: FilterType,
    isSelected: Boolean,
    previewBitmap: Bitmap?,
    imageUri: Uri,
    onClick: () -> Unit
) {
    val composeMatrix = remember(filter) { filter.getComposeColorMatrix() }
    val colorFilter = remember(composeMatrix) {
        composeMatrix?.let { ColorFilter.colorMatrix(it) }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .border(
                    width = if (isSelected) 2.5.dp else 0.dp,
                    color = if (isSelected) EditorAccentBlue else Color.Transparent,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = filter.displayName,
                    modifier = Modifier.fillMaxSize(),
                    colorFilter = colorFilter,
                    contentScale = ContentScale.Crop
                )
            } else {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imageUri)
                        .crossfade(true)
                        .build(),
                    contentDescription = filter.displayName,
                    modifier = Modifier.fillMaxSize(),
                    colorFilter = colorFilter,
                    contentScale = ContentScale.Crop
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = filter.displayName,
            color = if (isSelected) EditorAccentBlue else Color.White,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

private enum class CropDragHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT,
    TOP,
    RIGHT,
    BOTTOM,
    INSIDE
}

// Interactive Crop & Transform Canvas
@Composable
private fun TransformCropCanvas(
    bitmap: Bitmap?,
    rotationAngle: Float,
    fineRotationAngle: Float,
    isFlippedHorizontally: Boolean,
    cropRectNormalized: RectF?,
    selectedFilter: FilterType,
    toneAdjustments: ToneAdjustments,
    onCropChange: (RectF?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (bitmap == null) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(36.dp),
                color = EditorAccentBlue,
                strokeWidth = 3.dp
            )
        }
        return
    }

    var canvasSize by remember { mutableStateOf(Size.Zero) }

    val rawW = bitmap.width.toFloat()
    val rawH = bitmap.height.toFloat()

    val rot90 = (((rotationAngle) % 360f) + 360f) % 360f
    val is90or270 = rot90 == 90f || rot90 == 270f
    val orientedW = if (is90or270) rawH else rawW
    val orientedH = if (is90or270) rawW else rawH

    val autoScale = ImageFilterUtils.calculateAutoScaleFactor(fineRotationAngle, orientedW, orientedH)
    val totalRotation = (((rotationAngle + fineRotationAngle) % 360f) + 360f) % 360f

    val nativePaint = remember(selectedFilter, toneAdjustments) {
        android.graphics.Paint().apply {
            isFilterBitmap = true
            isAntiAlias = true
            isDither = true
            val aMat = ImageFilterUtils.getCombinedAndroidColorMatrix(selectedFilter, toneAdjustments)
            if (aMat != null) {
                colorFilter = android.graphics.ColorMatrixColorFilter(aMat)
            }
        }
    }

    // Live crop drag state
    var liveLeft by remember(cropRectNormalized) { mutableFloatStateOf(cropRectNormalized?.left ?: 0f) }
    var liveTop by remember(cropRectNormalized) { mutableFloatStateOf(cropRectNormalized?.top ?: 0f) }
    var liveRight by remember(cropRectNormalized) { mutableFloatStateOf(cropRectNormalized?.right ?: 1f) }
    var liveBottom by remember(cropRectNormalized) { mutableFloatStateOf(cropRectNormalized?.bottom ?: 1f) }

    var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }
    var dragStartLeft by remember { mutableFloatStateOf(0f) }
    var dragStartTop by remember { mutableFloatStateOf(0f) }
    var dragStartRight by remember { mutableFloatStateOf(1f) }
    var dragStartBottom by remember { mutableFloatStateOf(1f) }
    var accumulatedDx by remember { mutableFloatStateOf(0f) }
    var accumulatedDy by remember { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val cornerTolerance = with(density) { 48.dp.toPx() }
    val edgeTolerance = with(density) { 36.dp.toPx() }

    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                canvasSize = coordinates.size.toSize()
            },
        contentAlignment = Alignment.Center
    ) {
        if (canvasSize.width > 0f && canvasSize.height > 0f) {
            val cw = canvasSize.width
            val ch = canvasSize.height

            val scaleFit = kotlin.math.min(cw / orientedW, ch / orientedH)
            val contentW = orientedW * scaleFit
            val contentH = orientedH * scaleFit
            val contentLeft = (cw - contentW) / 2f
            val contentTop = (ch - contentH) / 2f

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(contentW, contentH, contentLeft, contentTop) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                dragStartLeft = liveLeft
                                dragStartTop = liveTop
                                dragStartRight = liveRight
                                dragStartBottom = liveBottom
                                accumulatedDx = 0f
                                accumulatedDy = 0f

                                val currentBoxLeft = contentLeft + liveLeft * contentW
                                val currentBoxTop = contentTop + liveTop * contentH
                                val currentBoxRight = contentLeft + liveRight * contentW
                                val currentBoxBottom = contentTop + liveBottom * contentH

                                val touchX = offset.x
                                val touchY = offset.y

                                val nearLeft = kotlin.math.abs(touchX - currentBoxLeft) <= edgeTolerance
                                val nearRight = kotlin.math.abs(touchX - currentBoxRight) <= edgeTolerance
                                val nearTop = kotlin.math.abs(touchY - currentBoxTop) <= edgeTolerance
                                val nearBottom = kotlin.math.abs(touchY - currentBoxBottom) <= edgeTolerance

                                val isCornerTL = kotlin.math.abs(touchX - currentBoxLeft) <= cornerTolerance && kotlin.math.abs(touchY - currentBoxTop) <= cornerTolerance
                                val isCornerTR = kotlin.math.abs(touchX - currentBoxRight) <= cornerTolerance && kotlin.math.abs(touchY - currentBoxTop) <= cornerTolerance
                                val isCornerBL = kotlin.math.abs(touchX - currentBoxLeft) <= cornerTolerance && kotlin.math.abs(touchY - currentBoxBottom) <= cornerTolerance
                                val isCornerBR = kotlin.math.abs(touchX - currentBoxRight) <= cornerTolerance && kotlin.math.abs(touchY - currentBoxBottom) <= cornerTolerance

                                activeHandle = when {
                                    isCornerTL -> CropDragHandle.TOP_LEFT
                                    isCornerTR -> CropDragHandle.TOP_RIGHT
                                    isCornerBL -> CropDragHandle.BOTTOM_LEFT
                                    isCornerBR -> CropDragHandle.BOTTOM_RIGHT
                                    nearLeft && touchY in currentBoxTop..currentBoxBottom -> CropDragHandle.LEFT
                                    nearRight && touchY in currentBoxTop..currentBoxBottom -> CropDragHandle.RIGHT
                                    nearTop && touchX in currentBoxLeft..currentBoxRight -> CropDragHandle.TOP
                                    nearBottom && touchX in currentBoxLeft..currentBoxRight -> CropDragHandle.BOTTOM
                                    touchX in currentBoxLeft..currentBoxRight && touchY in currentBoxTop..currentBoxBottom -> CropDragHandle.INSIDE
                                    else -> CropDragHandle.NONE
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (activeHandle == CropDragHandle.NONE) return@detectDragGestures

                                accumulatedDx += dragAmount.x
                                accumulatedDy += dragAmount.y

                                val normDx = accumulatedDx / contentW
                                val normDy = accumulatedDy / contentH

                                val minSize = 0.05f

                                when (activeHandle) {
                                    CropDragHandle.TOP_LEFT -> {
                                        liveLeft = (dragStartLeft + normDx).coerceIn(0f, dragStartRight - minSize)
                                        liveTop = (dragStartTop + normDy).coerceIn(0f, dragStartBottom - minSize)
                                    }
                                    CropDragHandle.TOP_RIGHT -> {
                                        liveRight = (dragStartRight + normDx).coerceIn(dragStartLeft + minSize, 1f)
                                        liveTop = (dragStartTop + normDy).coerceIn(0f, dragStartBottom - minSize)
                                    }
                                    CropDragHandle.BOTTOM_LEFT -> {
                                        liveLeft = (dragStartLeft + normDx).coerceIn(0f, dragStartRight - minSize)
                                        liveBottom = (dragStartBottom + normDy).coerceIn(dragStartTop + minSize, 1f)
                                    }
                                    CropDragHandle.BOTTOM_RIGHT -> {
                                        liveRight = (dragStartRight + normDx).coerceIn(dragStartLeft + minSize, 1f)
                                        liveBottom = (dragStartBottom + normDy).coerceIn(dragStartTop + minSize, 1f)
                                    }
                                    CropDragHandle.LEFT -> {
                                        liveLeft = (dragStartLeft + normDx).coerceIn(0f, dragStartRight - minSize)
                                    }
                                    CropDragHandle.RIGHT -> {
                                        liveRight = (dragStartRight + normDx).coerceIn(dragStartLeft + minSize, 1f)
                                    }
                                    CropDragHandle.TOP -> {
                                        liveTop = (dragStartTop + normDy).coerceIn(0f, dragStartBottom - minSize)
                                    }
                                    CropDragHandle.BOTTOM -> {
                                        liveBottom = (dragStartBottom + normDy).coerceIn(dragStartTop + minSize, 1f)
                                    }
                                    CropDragHandle.INSIDE -> {
                                        val boxW = dragStartRight - dragStartLeft
                                        val boxH = dragStartBottom - dragStartTop
                                        val maxL = (1f - boxW).coerceAtLeast(0f)
                                        val maxT = (1f - boxH).coerceAtLeast(0f)
                                        val newL = (dragStartLeft + normDx).coerceIn(0f, maxL)
                                        val newT = (dragStartTop + normDy).coerceIn(0f, maxT)

                                        liveLeft = newL
                                        liveTop = newT
                                        liveRight = newL + boxW
                                        liveBottom = newT + boxH
                                    }
                                    CropDragHandle.NONE -> {}
                                }
                            },
                            onDragEnd = {
                                activeHandle = CropDragHandle.NONE
                                val isFull = liveLeft <= 0.001f && liveTop <= 0.001f &&
                                        liveRight >= 0.999f && liveBottom >= 0.999f
                                val updated = if (isFull) null else RectF(liveLeft, liveTop, liveRight, liveBottom)
                                onCropChange(updated)
                            },
                            onDragCancel = {
                                activeHandle = CropDragHandle.NONE
                            }
                        )
                    }
            ) {
                // 1. Draw base transformed bitmap
                val drawMatrix = android.graphics.Matrix().apply {
                    postTranslate(-rawW / 2f, -rawH / 2f)
                    if (autoScale != 1f) {
                        postScale(autoScale, autoScale)
                    }
                    if (totalRotation != 0f) {
                        postRotate(totalRotation)
                    }
                    if (isFlippedHorizontally) {
                        postScale(-1f, 1f)
                    }
                    postScale(scaleFit, scaleFit)
                    postTranslate(cw / 2f, ch / 2f)
                }

                clipRect(
                    left = contentLeft,
                    top = contentTop,
                    right = contentLeft + contentW,
                    bottom = contentTop + contentH
                ) {
                    drawContext.canvas.nativeCanvas.drawBitmap(bitmap, drawMatrix, nativePaint)
                }

                val boxLeft = contentLeft + liveLeft * contentW
                val boxTop = contentTop + liveTop * contentH
                val boxRight = contentLeft + liveRight * contentW
                val boxBottom = contentTop + liveBottom * contentH
                val boxWidth = boxRight - boxLeft
                val boxHeight = boxBottom - boxTop

                // 2. Dim non-crop area
                drawRect(color = Color.Black.copy(alpha = 0.55f), topLeft = Offset.Zero, size = Size(cw, boxTop))
                drawRect(color = Color.Black.copy(alpha = 0.55f), topLeft = Offset(0f, boxBottom), size = Size(cw, ch - boxBottom))
                drawRect(color = Color.Black.copy(alpha = 0.55f), topLeft = Offset(0f, boxTop), size = Size(boxLeft, boxHeight))
                drawRect(color = Color.Black.copy(alpha = 0.55f), topLeft = Offset(boxRight, boxTop), size = Size(cw - boxRight, boxHeight))

                // 2. Crop Window Outline
                drawRect(
                    color = Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(boxLeft, boxTop),
                    size = Size(boxWidth, boxHeight),
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // 3. Rule of thirds grid lines
                val oneThirdW = boxWidth / 3f
                val oneThirdH = boxHeight / 3f
                drawLine(Color.White.copy(alpha = 0.35f), Offset(boxLeft + oneThirdW, boxTop), Offset(boxLeft + oneThirdW, boxBottom), strokeWidth = 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.35f), Offset(boxLeft + 2 * oneThirdW, boxTop), Offset(boxLeft + 2 * oneThirdW, boxBottom), strokeWidth = 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.35f), Offset(boxLeft, boxTop + oneThirdH), Offset(boxRight, boxTop + oneThirdH), strokeWidth = 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.35f), Offset(boxLeft, boxTop + 2 * oneThirdH), Offset(boxRight, boxTop + 2 * oneThirdH), strokeWidth = 1.dp.toPx())

                // 4. Corner L-Brackets
                val cornerLen = 22.dp.toPx()
                val cornerStroke = 3.5.dp.toPx()
                drawLine(Color.White, Offset(boxLeft - 1.dp.toPx(), boxTop), Offset(boxLeft + cornerLen, boxTop), cornerStroke)
                drawLine(Color.White, Offset(boxLeft, boxTop - 1.dp.toPx()), Offset(boxLeft, boxTop + cornerLen), cornerStroke)
                drawLine(Color.White, Offset(boxRight + 1.dp.toPx(), boxTop), Offset(boxRight - cornerLen, boxTop), cornerStroke)
                drawLine(Color.White, Offset(boxRight, boxTop - 1.dp.toPx()), Offset(boxRight, boxTop + cornerLen), cornerStroke)
                drawLine(Color.White, Offset(boxLeft - 1.dp.toPx(), boxBottom), Offset(boxLeft + cornerLen, boxBottom), cornerStroke)
                drawLine(Color.White, Offset(boxLeft, boxBottom + 1.dp.toPx()), Offset(boxLeft, boxBottom - cornerLen), cornerStroke)
                drawLine(Color.White, Offset(boxRight + 1.dp.toPx(), boxBottom), Offset(boxRight - cornerLen, boxBottom), cornerStroke)
                drawLine(Color.White, Offset(boxRight, boxBottom - 1.dp.toPx()), Offset(boxRight, boxBottom - cornerLen), cornerStroke)

                // 5. Edge Midpoint Handles
                val handleLen = 18.dp.toPx()
                val handleStroke = 2.5.dp.toPx()
                val midX = (boxLeft + boxRight) / 2f
                val midY = (boxTop + boxBottom) / 2f
                drawLine(Color.White, Offset(midX - handleLen / 2f, boxTop), Offset(midX + handleLen / 2f, boxTop), handleStroke)
                drawLine(Color.White, Offset(midX - handleLen / 2f, boxBottom), Offset(midX + handleLen / 2f, boxBottom), handleStroke)
                drawLine(Color.White, Offset(boxLeft, midY - handleLen / 2f), Offset(boxLeft, midY + handleLen / 2f), handleStroke)
                drawLine(Color.White, Offset(boxRight, midY - handleLen / 2f), Offset(boxRight, midY + handleLen / 2f), handleStroke)
            }
        }
    }
}

@Composable
private fun DiscardChangesDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = {
            Text(
                text = "Discard edits?",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        },
        text = {
            Text(
                text = "If you go back now, you will lose any changes you've made.",
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.75f)
            )
        },
        containerColor = Color(0xFF1E1E1E),
        confirmButton = {
            Button(
                onClick = onDiscard,
                shape = RoundedCornerShape(20.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE53935),
                    contentColor = Color.White
                )
            ) {
                Text("Discard", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onKeepEditing,
                shape = RoundedCornerShape(20.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
            ) {
                Text("Keep editing")
            }
        }
    )
}
