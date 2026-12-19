package com.tkno.gallery.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tkno.gallery.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

// Official Gallery Brand Color
val GalleryBlue = Color(0xFF1A73E8)

// 3 pure, unified rounded-triangle paths (viewport 720x381) — zero internal seams
private const val WELCOME_TRI_MID_PATH =
    "M446.267,0.00415813C460.445,0.181352 474.346,6.04657 484.387,16.0061C497.173,28.6877 500.952,43.2238 500.97,60.7395L505.8,297.3C506.4,321.7 505.5,342.0 497.151,357.066C482.034,379.592 449.504,387.564 425.861,374.506C417.389,369.824 407.327,360.662 399.438,354.406L354.59,319.007L291.929,269.24C284.398,263.204 271.886,253.963 265.189,247.809L264.883,247.797C245.025,231.325 222.787,214.091 202.381,198.075L179.631,180.234C170.62,173.255 158.232,165.34 152.015,155.732C145.738,145.111 144.143,130.855 148.913,119.432C153.049,109.529 159.561,103.833 168.177,98.4094L168.471,98.4514C184.403,89.8528 195.02,87.6737 211.569,81.7102L281.005,56.5081L379.452,20.4153L412.798,8.2483C424.248,4.11174 433.741,-0.1519 446.267,0.00415813Z"

private const val WELCOME_TRI_LEFT_PATH =
    "M-28,33.6C17.1076,48.2103 34.4927,54.1114 51.4652,59.9024C90.1375,73.0974 129.662,84.8646 168.177,98.409L168.471,98.4512L225.701,117.267C246.319,123.903 270.746,130.694 289.538,141.32C310.787,153.334 320.348,182.79 312.719,205.533C304.944,228.71 286.557,238.972 265.19,247.809L264.883,247.797C255.347,252.324 245.489,257.828 235.94,262.599L152.663,304.618L125.087,318.902C109.175,327.169 98.9265,333.334 80.0779,330.016C45.6012,323.946 31.817,288.464 13.3638,263.166C8.72536,256.807 4.59316,249.859 -28,202.0V33.6Z"

private const val WELCOME_TRI_RIGHT_PATH =
    "M500.97,60.74C503.947,57.6093 506.943,54.3743 510.223,51.5702C524.742,39.1165 543.139,32.0935 562.264,31.702C586.568,31.0925 606.632,42.2232 626.516,54.7595C637.211,61.5969 647.838,68.5373 658.396,75.5802C678.568,88.8304 700.27,102.461 748,135.4V304.0C713.246,310.976 705.523,312.811 698.734,314.234L655.945,323.271C603.425,334.842 550.786,345.857 498.034,356.314L497.152,357.066C494.891,357.126 491.811,357.663 489.561,358.06C470.022,361.523 450.211,363.888 434.51,348.711C426.199,340.768 421.404,329.837 421.189,318.343C420.989,304.133 430.998,279.498 435.006,265.173C441.081,243.48 447.342,221.702 453.428,199.996L475.031,123.721C480.688,104.096 486.432,76.0702 500.843,61.1206L500.97,60.74Z"

/**
 * Screen 1 Illustration: 3 pure, unified rounded triangles with center-first
 * smooth entrance, organic zero-gravity space-float, and live intersection shading.
 */
@Composable
fun WelcomeIllustration(
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
    isDark: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f
) {
    val midColor = if (isDark) Color(0xFFD2E3FC) else GalleryBlue
    val darkColor = if (isDark) Color(0xFF203248) else Color(0xFFE8F0FE)
    val overlapColor = if (isDark) Color(0xFF152236) else Color(0xFFD2E3FC)

    val midBase = remember { PathParser().parsePathString(WELCOME_TRI_MID_PATH).toPath() }
    val leftBase = remember { PathParser().parsePathString(WELCOME_TRI_LEFT_PATH).toPath() }
    val rightBase = remember { PathParser().parsePathString(WELCOME_TRI_RIGHT_PATH).toPath() }

    val midPath = remember { Path() }
    val leftPath = remember { Path() }
    val rightPath = remember { Path() }
    val leftOverlap = remember { Path() }
    val rightOverlap = remember { Path() }
    val matrix = remember { Matrix() }

    val midAlpha = remember { Animatable(0f) }
    val midScale = remember { Animatable(0f) }
    val leftAlpha = remember { Animatable(0f) }
    val leftSlide = remember { Animatable(-42f) }
    val leftScale = remember { Animatable(0.88f) }
    val rightAlpha = remember { Animatable(0f) }
    val rightSlide = remember { Animatable(42f) }
    val rightScale = remember { Animatable(0.88f) }

    LaunchedEffect(isActive) {
        if (isActive) {
            midAlpha.snapTo(0f)
            midScale.snapTo(0f)
            leftAlpha.snapTo(0f)
            leftSlide.snapTo(-42f)
            leftScale.snapTo(0.88f)
            rightAlpha.snapTo(0f)
            rightSlide.snapTo(42f)
            rightScale.snapTo(0.88f)

            // Beat 1: Center triangle emerges smoothly from nothing (no bounce)
            launch {
                midAlpha.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
            }
            launch {
                midScale.animateTo(
                    1f,
                    tween(durationMillis = 480, easing = FastOutSlowInEasing)
                )
            }

            // Beat 2: Left & right triangles glide in right after the center emerges
            launch {
                delay(240)
                launch {
                    leftAlpha.animateTo(1f, tween(durationMillis = 380, easing = FastOutSlowInEasing))
                }
                launch {
                    leftSlide.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
                }
                launch {
                    leftScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
                }
            }
            launch {
                delay(340)
                launch {
                    rightAlpha.animateTo(1f, tween(durationMillis = 380, easing = FastOutSlowInEasing))
                }
                launch {
                    rightSlide.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
                }
                launch {
                    rightScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
                }
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "welcome_space_float")

    val midFloatY by infiniteTransition.animateFloat(
        initialValue = -9f,
        targetValue = 9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_mid_y"
    )
    val midFloatX by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_mid_x"
    )
    val midTilt by infiniteTransition.animateFloat(
        initialValue = -1.8f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_mid_tilt"
    )

    val leftFloatY by infiniteTransition.animateFloat(
        initialValue = 10f,
        targetValue = -10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_left_y"
    )
    val leftFloatX by infiniteTransition.animateFloat(
        initialValue = -4f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_left_x"
    )
    val leftTilt by infiniteTransition.animateFloat(
        initialValue = 1.6f,
        targetValue = -1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_left_tilt"
    )

    val rightFloatY by infiniteTransition.animateFloat(
        initialValue = -11f,
        targetValue = 9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_right_y"
    )
    val rightFloatX by infiniteTransition.animateFloat(
        initialValue = -6f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_right_x"
    )
    val rightTilt by infiniteTransition.animateFloat(
        initialValue = -1.7f,
        targetValue = 1.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "welcome_right_tilt"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(720f / 381f)
    ) {
        val sx = size.width / 720f
        val sy = size.height / 381f

        fun transformTriangle(
            target: Path,
            source: Path,
            pivotX: Float,
            pivotY: Float,
            tx: Float,
            ty: Float,
            rotDeg: Float,
            scale: Float
        ) {
            target.reset()
            matrix.reset()
            matrix.translate((pivotX + tx) * sx, (pivotY + ty) * sy)
            matrix.scale(sx * scale, sy * scale)
            matrix.rotateZ(rotDeg)
            matrix.translate(-pivotX, -pivotY)
            target.addPath(source)
            target.transform(matrix)
        }

        transformTriangle(midPath, midBase, 360f, 195f, midFloatX, midFloatY, midTilt, midScale.value)
        transformTriangle(leftPath, leftBase, 135f, 185f, leftSlide.value + leftFloatX, leftFloatY, leftTilt, leftScale.value)
        transformTriangle(rightPath, rightBase, 575f, 195f, rightSlide.value + rightFloatX, rightFloatY, rightTilt, rightScale.value)

        // Left triangle keeps its original colors; Right triangle swaps main & overlap colors
        drawPath(path = midPath, color = midColor, alpha = midAlpha.value)
        drawPath(path = leftPath, color = darkColor, alpha = leftAlpha.value)
        drawPath(path = rightPath, color = overlapColor, alpha = rightAlpha.value)

        val leftOverlapAlpha = (midAlpha.value * leftAlpha.value).coerceIn(0f, 1f)
        if (leftOverlapAlpha > 0f) {
            leftOverlap.reset()
            leftOverlap.op(midPath, leftPath, PathOperation.Intersect)
            drawPath(path = leftOverlap, color = overlapColor, alpha = leftOverlapAlpha)
        }

        val rightOverlapAlpha = (midAlpha.value * rightAlpha.value).coerceIn(0f, 1f)
        if (rightOverlapAlpha > 0f) {
            rightOverlap.reset()
            rightOverlap.op(midPath, rightPath, PathOperation.Intersect)
            drawPath(path = rightOverlap, color = darkColor, alpha = rightOverlapAlpha)
        }
    }
}

private data class FloatingFeatureIcon(
    val resId: Int,
    val isLightColor: Boolean,
    val originX: Float,
    val originY: Float,
    val delayMs: Int,
    val floatYDp: Float,
    val floatXDp: Float,
    val tiltDeg: Float,
    val durationY: Int,
    val durationX: Int,
    val durationTilt: Int
)

/**
 * Screen 2 Illustration: 6 independent gallery feature icons keeping their
 * original layout, entering sequentially with a smooth scale-in and then
 * floating weightlessly in space with gentle tilt.
 */
@Composable
fun FeaturesIllustration(
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
    isDark: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f
) {
    val lightIconColor = Color(0xFFD2E3FC)
    val accentIconColor = if (isDark) Color(0xFF203248) else GalleryBlue

    val icons = remember {
        listOf(
            // Albums (top-left)
            FloatingFeatureIcon(R.drawable.ic_onboarding_feat_albums, true, 366.5f / 3619f, 707.5f / 2728f, 120, 6f, 3f, 2.0f, 4900, 6700, 7400),
            // 4K (center) — enters first
            FloatingFeatureIcon(R.drawable.ic_onboarding_feat_4k, false, 1448.5f / 3619f, 1306.5f / 2728f, 0, -7f, 4f, -1.8f, 5300, 7100, 8100),
            // Video (middle-right)
            FloatingFeatureIcon(R.drawable.ic_onboarding_feat_video, true, 2449.5f / 3619f, 840.5f / 2728f, 190, 7f, -4f, 2.2f, 5600, 6300, 7700),
            // Bolt (bottom-left)
            FloatingFeatureIcon(R.drawable.ic_onboarding_feat_bolt, false, 499.5f / 3619f, 1947.5f / 2728f, 260, -6f, -3f, -2.5f, 4600, 6900, 7200),
            // Photo (bottom-center)
            FloatingFeatureIcon(R.drawable.ic_onboarding_feat_photo, true, 1449.5f / 3619f, 2394.5f / 2728f, 330, 5f, 4f, 1.6f, 5900, 7300, 8300),
            // Shield (top-right)
            FloatingFeatureIcon(R.drawable.ic_onboarding_feat_shield, false, 3385.5f / 3619f, 291.5f / 2728f, 400, -6f, -3f, 2.1f, 5100, 6500, 7900),
        )
    }

    val entrances = remember { List(icons.size) { Animatable(0f) } }

    LaunchedEffect(isActive) {
        if (isActive) {
            entrances.forEach { it.snapTo(0f) }
            icons.forEachIndexed { index, spec ->
                launch {
                    delay(spec.delayMs.toLong())
                    entrances[index].animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing)
                    )
                }
            }
        } else {
            entrances.forEach { it.snapTo(0f) }
        }
    }

    val density = LocalDensity.current
    val infiniteTransition = rememberInfiniteTransition(label = "gallery_features_float")

    val floatsY = icons.mapIndexed { idx, spec ->
        infiniteTransition.animateFloat(
            initialValue = -spec.floatYDp,
            targetValue = spec.floatYDp,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = spec.durationY, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "feat_y_$idx"
        )
    }
    val floatsX = icons.mapIndexed { idx, spec ->
        infiniteTransition.animateFloat(
            initialValue = -spec.floatXDp,
            targetValue = spec.floatXDp,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = spec.durationX, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "feat_x_$idx"
        )
    }
    val tilts = icons.mapIndexed { idx, spec ->
        infiniteTransition.animateFloat(
            initialValue = -spec.tiltDeg,
            targetValue = spec.tiltDeg,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = spec.durationTilt, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "feat_tilt_$idx"
        )
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .aspectRatio(3619f / 2728f),
            contentAlignment = Alignment.Center
        ) {
            icons.forEachIndexed { idx, spec ->
                val progress = entrances[idx].value
                val tint = if (spec.isLightColor) lightIconColor else accentIconColor
                Image(
                    painter = painterResource(id = spec.resId),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(tint),
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(spec.originX, spec.originY)
                            alpha = progress
                            val scale = 0.5f + 0.5f * progress
                            scaleX = scale
                            scaleY = scale
                            translationX = with(density) { floatsX[idx].value.dp.toPx() }
                            translationY = with(density) { floatsY[idx].value.dp.toPx() }
                            rotationZ = tilts[idx].value
                        }
                )
            }
        }
    }
}

/**
 * Helper modifier that clips content progressively along a stroke vector
 * from (startX, startY) to (endX, endY) in viewport coordinates (773x565),
 * creating a continuous hand-drawn reveal without moving the artwork.
 */
private fun Modifier.strokeReveal(
    progress: Float,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    viewportWidth: Float = 773f,
    viewportHeight: Float = 565f
): Modifier = this.drawWithContent {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0f) return@drawWithContent
    if (clamped >= 1f) {
        drawContent()
        return@drawWithContent
    }

    val sx = size.width / viewportWidth
    val sy = size.height / viewportHeight
    val start = Offset(startX * sx, startY * sy)
    val end = Offset(endX * sx, endY * sy)
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = hypot(dx, dy)
    val angleDeg = (atan2(dy.toDouble(), dx.toDouble()) * (180.0 / PI)).toFloat()
    val halfThick = size.maxDimension * 0.45f
    val capExtra = size.maxDimension * 0.08f

    rotate(degrees = angleDeg, pivot = start) {
        clipRect(
            left = start.x - capExtra,
            top = start.y - halfThick,
            right = start.x + (length + capExtra * 2f) * clamped,
            bottom = start.y + halfThick
        ) {
            rotate(degrees = -angleDeg, pivot = start) {
                this@drawWithContent.drawContent()
            }
        }
    }
}

/**
 * Screen 3 Illustration: Unified rising arrow kept locked in place and
 * continuously drawn from bottom-left to arrowhead tip in one fluid stroke.
 */
@Composable
fun LevelUpIllustration(
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
    isDark: Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f
) {
    val lightSegColor = Color(0xFFD2E3FC)
    val darkSegColor = if (isDark) Color(0xFF203248) else GalleryBlue

    val drawProgress = remember { Animatable(0f) }

    LaunchedEffect(isActive) {
        if (isActive) {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1050, easing = FastOutSlowInEasing)
            )
        } else {
            drawProgress.snapTo(0f)
        }
    }

    val p = drawProgress.value
    val seg1Progress = (p / 0.28f).coerceIn(0f, 1f)
    val seg2Progress = ((p - 0.24f) / 0.34f).coerceIn(0f, 1f)
    val seg3Progress = ((p - 0.54f) / 0.26f).coerceIn(0f, 1f)
    val seg4Progress = ((p - 0.76f) / 0.24f).coerceIn(0f, 1f)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.83f)
                .aspectRatio(773f / 565f),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_onboarding_arrow_seg1),
                contentDescription = null,
                colorFilter = ColorFilter.tint(lightSegColor),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .strokeReveal(
                        progress = seg1Progress,
                        startX = 40f,
                        startY = 530f,
                        endX = 250f,
                        endY = 305f
                    )
            )
            Image(
                painter = painterResource(id = R.drawable.ic_onboarding_arrow_seg2),
                contentDescription = null,
                colorFilter = ColorFilter.tint(darkSegColor),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .strokeReveal(
                        progress = seg2Progress,
                        startX = 185f,
                        startY = 230f,
                        endX = 535f,
                        endY = 395f
                    )
            )
            Image(
                painter = painterResource(id = R.drawable.ic_onboarding_arrow_seg3),
                contentDescription = null,
                colorFilter = ColorFilter.tint(lightSegColor),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .strokeReveal(
                        progress = seg3Progress,
                        startX = 495f,
                        startY = 310f,
                        endX = 645f,
                        endY = 140f
                    )
            )
            Image(
                painter = painterResource(id = R.drawable.ic_onboarding_arrow_seg4),
                contentDescription = null,
                colorFilter = ColorFilter.tint(darkSegColor),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .strokeReveal(
                        progress = seg4Progress,
                        startX = 615f,
                        startY = 165f,
                        endX = 740f,
                        endY = 15f
                    )
            )
        }
    }
}

/**
 * Gallery Official Brand Badge - Circular app icon
 */
@Composable
fun GalleryBrandBadge(
    modifier: Modifier = Modifier,
    iconSize: Dp = 22.dp
) {
    Image(
        painter = painterResource(id = R.drawable.ic_gallery_logo_round),
        contentDescription = null,
        modifier = modifier
            .size(iconSize)
            .clip(CircleShape)
    )
}
