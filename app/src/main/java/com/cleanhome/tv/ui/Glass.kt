package com.cleanhome.tv.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cleanhome.tv.backdrop.Backdrop
import com.cleanhome.tv.core.safely
import kotlin.math.max
import kotlin.math.roundToInt

/** The current backdrop and the root's pixel size, so every glass pane can line its blur up with the photo. */
val LocalBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalRootSize = compositionLocalOf { IntSize.Zero }

private val SATURATE = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.4f) })
private val GLASS_TINT = Color(0xFF0C1018)
/** How see-through the glass is: lower blur alpha and tint = clearer glass. */
private const val GLASS_BLUR_ALPHA = 0.8f
private const val GLASS_TINT_SCALE = 0.6f

/** Full-screen photo with a slow crossfade when it changes; a dark gradient when there are no photos. */
@Composable
fun BackdropLayer(backdrop: Backdrop?) {
    Crossfade(targetState = backdrop, animationSpec = tween(1200), label = "backdrop") { b ->
        if (b != null) {
            Image(b.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B2333), Palette.background))))
        }
    }
}

/** Legibility vignette: darker behind the clock (top-left) and the rows (bottom), strength set per photo. */
@Composable
fun ScrimLayer(clock: Float, rows: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width * 0.08f; val cy = size.height * 0.06f; val r = size.width * 0.70f
        withTransform({ scale(1f, (0.55f * size.height) / r, pivot = Offset(cx, cy)) }) {
            drawCircle(
                Brush.radialGradient(0f to Color.Black.copy(alpha = (clock * 1.2f).coerceAtMost(0.85f)), 0.72f to Color.Transparent,
                    center = Offset(cx, cy), radius = r),
                radius = r, center = Offset(cx, cy),
            )
        }
        drawRect(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = rows * 0.2f), 0.3f to Color.Transparent,
            0.7f to Color.Black.copy(alpha = rows * 0.6f), 1f to Color.Black.copy(alpha = rows),
        ))
    }
}

/**
 * A liquid-glass pane: the blurred photo behind it (aligned to the real backdrop), a dark tint that adapts to
 * the photo's brightness, a white sheen, a bright rim on the lit edge and, on Android 13+, a refraction
 * shader that bends the image near the edges. Content draws on top, unaffected.
 */
@Composable
fun GlassPane(modifier: Modifier = Modifier, cornerRadius: Dp, content: @Composable BoxScope.() -> Unit) {
    val backdrop = LocalBackdrop.current
    val root = LocalRootSize.current
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }
    val rimPx = with(density) { 1.dp.toPx() }
    val shape = RoundedCornerShape(cornerRadius)
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .shadow(if (backdrop != null) 12.dp else 0.dp, shape, clip = false,
                ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.4f))
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        Box(
            Modifier.matchParentSize().refraction(radiusPx).clip(shape)
                .drawBehind { drawGlassFill(backdrop, origin, root) },
        )
        Box(Modifier.matchParentSize().drawBehind { drawGlassRim(radiusPx, rimPx) })
        content()
    }
}

private fun DrawScope.drawGlassFill(b: Backdrop?, origin: Offset, root: IntSize) {
    if (b == null || root.width == 0 || root.height == 0) {
        drawRect(Color.White.copy(alpha = 0.10f)); return
    }
    val img = b.blurred
    // Same "crop" mapping the full backdrop uses, shifted so this pane shows exactly what's behind it.
    val scale = max(root.width / img.width.toFloat(), root.height / img.height.toFloat())
    val left = (root.width - img.width * scale) / 2f - origin.x
    val top = (root.height - img.height * scale) / 2f - origin.y
    // Blur at 80%: a little of the sharp photo behind shows through, so the pane reads clearer, less frosted.
    drawImage(
        img,
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize((img.width * scale).roundToInt(), (img.height * scale).roundToInt()),
        alpha = GLASS_BLUR_ALPHA,
        filterQuality = FilterQuality.Medium,
        colorFilter = SATURATE,
    )
    drawRect(GLASS_TINT.copy(alpha = b.glassTint * GLASS_TINT_SCALE))
    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.08f), 0.6f to Color.White.copy(alpha = 0.02f), 1f to Color.White.copy(alpha = 0.03f)))
}

private fun DrawScope.drawGlassRim(radius: Float, stroke: Float) {
    drawRoundRect(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent),
            center = Offset(size.width * 0.3f, 0f), radius = max(size.width * 0.6f, 1f)),
        cornerRadius = CornerRadius(radius),
    )
    inset(stroke / 2) {
        drawRoundRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.75f), 0.35f to Color.White.copy(alpha = 0.10f),
                0.55f to Color.Transparent, 1f to Color.White.copy(alpha = 0.35f),
                start = Offset.Zero, end = Offset(size.width, size.height),
            ),
            cornerRadius = CornerRadius(radius - stroke / 2),
            style = Stroke(stroke * 1.5f),
        )
    }
}

// ---------- refraction (Android 13+) ----------

private const val REFRACTION_AGSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float band;
uniform float strength;

float sd(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 c = size * 0.5;
    float2 p = coord - c;
    float d = sd(p, c, radius);
    float inside = -d;
    float t = clamp(1.0 - inside / band, 0.0, 1.0);
    // Edge normal from the distance field's gradient.
    float2 e = float2(1.0, 0.0);
    float2 n = float2(sd(p + e.xy, c, radius) - sd(p - e.xy, c, radius), sd(p + e.yx, c, radius) - sd(p - e.yx, c, radius));
    n = n / max(length(n), 0.0001);
    // Pull samples inward near the rim: the image looks magnified and bent at the edges, like thick glass.
    float2 q = coord - n * strength * t * t;
    half4 col = content.eval(clamp(q, float2(0.5), size - float2(0.5)));
    col.rgb += half3(0.08 * t * t * t);
    return col;
}
"""

private fun Modifier.refraction(radiusPx: Float): Modifier =
    if (Build.VERSION.SDK_INT >= 33) refraction33(radiusPx) else this

@RequiresApi(33)
private fun Modifier.refraction33(radiusPx: Float): Modifier = composed {
    val shader = remember { safely("refraction shader", null) { RuntimeShader(REFRACTION_AGSL) } }
    val density = LocalDensity.current
    if (shader == null) return@composed this
    val band = with(density) { 14.dp.toPx() }
    val strength = with(density) { 6.dp.toPx() }
    val layerShape = RoundedCornerShape(with(density) { radiusPx.toDp() })
    this.graphicsLayer {
        // A shader effect paints everywhere it's evaluated: clip the layer so it stays inside the pane.
        clip = true
        shape = layerShape
        if (size.width > 0 && size.height > 0) {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("radius", radiusPx.coerceAtMost(minOf(size.width, size.height) / 2f))
            shader.setFloatUniform("band", band)
            shader.setFloatUniform("strength", strength)
            renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
    }
}
