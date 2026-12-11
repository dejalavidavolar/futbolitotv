package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ReplayTransitionEvent
import com.example.ui.theme.StudioSansFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

// Exact holographic glass palette sampled from the UEFA Champions League replay transition
private val GlassAquaCyan = Color(0xFF43E6F4)
private val GlassSkyBlue = Color(0xFF3E94F7)
private val GlassIndigo = Color(0xFF6653E4)
private val GlassAmethyst = Color(0xFF8348DB)
private val GlassOrchid = Color(0xFFBC46F4)
private val GlassMagenta = Color(0xFFE856FA)
private val GlassEdgeWhite = Color(0xFFDFF6FF)

private data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )
    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)
    fun normalize(): Vec3 {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
        return Vec3(x / len, y / len, z / len)
    }

    fun rotateX(rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(x, y * c - z * s, y * s + z * c)
    }

    fun rotateY(rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(x * c + z * s, y, -x * s + z * c)
    }

    fun rotateZ(rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(x * c - y * s, x * s + y * c, z)
    }
}

private data class SphericalStar(
    val center: Vec3,
    val contour: List<Vec3>,
)

/**
 * Exact 3D icosahedral geometry of the official UEFA Champions League Starball:
 * 12 curved 5-pointed stars mapped onto a unit sphere whose tips meet cleanly tip-to-tip
 * around 20 transparent curved windows.
 */
private object UclStarballGeometry {
    val stars: List<SphericalStar> by lazy { buildStars() }

    private fun buildStars(): List<SphericalStar> {
        val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
        val rawVerts = listOf(
            Vec3(0f, 1f, phi),
            Vec3(0f, -1f, phi),
            Vec3(0f, 1f, -phi),
            Vec3(0f, -1f, -phi),
            Vec3(1f, phi, 0f),
            Vec3(-1f, phi, 0f),
            Vec3(1f, -phi, 0f),
            Vec3(-1f, -phi, 0f),
            Vec3(phi, 0f, 1f),
            Vec3(-phi, 0f, 1f),
            Vec3(phi, 0f, -1f),
            Vec3(-phi, 0f, -1f),
        ).map { it.normalize() }

        // Align vertex 0 directly toward camera (0, 0, +1) with its top point straight UP (-Y)
        val alignX = atan2(1f, phi)
        val verts = rawVerts.map { it.rotateX(alignX) }

        return verts.mapIndexed { idx, center ->
            val neighbors = verts.filterIndexed { j, v -> j != idx && v.dot(center) > 0.40f }
            val ref = if (abs(center.x) < 0.8f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f)
            val u = center.cross(ref).normalize()
            val v = center.cross(u).normalize()
            val ordered = neighbors.sortedBy { n -> atan2(n.dot(v), n.dot(u)) }

            val keyPoints = ArrayList<Vec3>(10)
            for (k in 0 until 5) {
                val nCurr = ordered[k]
                val nNext = ordered[(k + 1) % 5]
                val tip = (center + nCurr).normalize()
                val faceCenter = (center + nCurr + nNext).normalize()
                // Crisp UEFA 5-pointed star proportions (~45% inner valley radius)
                val valley = (center * 0.62f + faceCenter * 0.38f).normalize()
                keyPoints.add(tip)
                keyPoints.add(valley)
            }

            // Subdivide each straight chord onto the spherical surface so rim stars curve naturally
            val subdivPerEdge = 4
            val contour = ArrayList<Vec3>(10 * subdivPerEdge)
            for (k in 0 until 10) {
                val a = keyPoints[k]
                val b = keyPoints[(k + 1) % 10]
                for (step in 0 until subdivPerEdge) {
                    val t = step.toFloat() / subdivPerEdge.toFloat()
                    contour.add((a * (1f - t) + b * t).normalize())
                }
            }
            SphericalStar(center = center, contour = contour)
        }
    }
}

/**
 * Official translucent holographic glass UEFA Champions League Starball Replay Transition:
 * A crisp 3D spherical cyan-indigo-violet-magenta glass Starball sweeps forward from afar,
 * expands right across the pitch with transparent pentagon windows revealing live action through
 * the glass facets, and zooms smoothly past the lens to reveal the HD replay.
 */
@Composable
fun ChampionsReplayTransitionOverlay(
    event: ReplayTransitionEvent,
    modifier: Modifier = Modifier,
) {
    val progress = remember(event.id) { Animatable(0f) }

    LaunchedEffect(event.id) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = event.durationMs.toInt().coerceAtLeast(650),
                easing = FastOutSlowInEasing,
            ),
        )
    }

    val p = progress.value
    if (p <= 0.005f || p >= 0.995f) return

    val stars = remember { UclStarballGeometry.stars }

    // Smooth camera pass-through curve: distant -> iconic full-screen peak (~0.48) -> flies past camera
    val scale = when {
        p < 0.48f -> {
            val t = (p / 0.48f).coerceIn(0f, 1f)
            0.22f + 0.96f * (1f - (1f - t) * (1f - t))
        }
        else -> {
            val t = ((p - 0.48f) / 0.52f).coerceIn(0f, 1f)
            1.18f + 2.15f * (t * t)
        }
    }

    // Translucent glass alpha: fast crisp entrance, sustained glass presence, smooth dissolve past lens
    val starballAlpha = when {
        p < 0.14f -> (p / 0.14f).coerceIn(0f, 1f)
        p <= 0.72f -> 1f
        else -> ((1f - p) / 0.28f).coerceIn(0f, 1f)
    }

    // Brief subtle prismatic lens flash right at the cut window (0.38..0.58)
    val cutBloom = when {
        p < 0.36f || p > 0.62f -> 0f
        else -> sin(((p - 0.36f) / 0.26f) * PI).toFloat().coerceIn(0f, 1f)
    }

    // Authentic subtle 3D spherical rotation matching the reference frame tilt (+4 deg at peak)
    val yawRad = ((-22f + 46f * p) * PI / 180.0).toFloat()
    val pitchRad = ((10f - 18f * p) * PI / 180.0).toFloat()
    val rollRad = ((-16f + 42f * p) * PI / 180.0).toFloat()

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val baseRadius = size.height * 0.54f * scale
            val camDist = 3.15f
            val zHorizon = 1f / camDist
            val apparentRadius = camDist / sqrt(camDist * camDist - 1f)
            val clipRadius = baseRadius * apparentRadius

            // Subtle holographic refraction bloom across the lens right on the live/replay cut
            if (cutBloom > 0.02f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            GlassAquaCyan.copy(alpha = 0.28f * cutBloom),
                            GlassIndigo.copy(alpha = 0.32f * cutBloom),
                            GlassMagenta.copy(alpha = 0.28f * cutBloom),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                )
            }

            // Diagonal translucent cyan -> sky-blue -> amethyst-violet -> neon-magenta glass shader
            val gradStart = Offset(cx - clipRadius * 0.92f, cy - clipRadius * 0.35f)
            val gradEnd = Offset(cx + clipRadius * 0.95f, cy + clipRadius * 0.55f)
            val glassFillBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to GlassAquaCyan.copy(alpha = 0.64f * starballAlpha),
                    0.26f to GlassSkyBlue.copy(alpha = 0.62f * starballAlpha),
                    0.50f to GlassIndigo.copy(alpha = 0.68f * starballAlpha),
                    0.70f to GlassAmethyst.copy(alpha = 0.70f * starballAlpha),
                    0.86f to GlassOrchid.copy(alpha = 0.72f * starballAlpha),
                    1.00f to GlassMagenta.copy(alpha = 0.74f * starballAlpha),
                ),
                start = gradStart,
                end = gradEnd,
            )

            // Luminous beveled glass edge highlight gradient
            val glassEdgeBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFBDF9FF).copy(alpha = 0.85f * starballAlpha),
                    0.50f to GlassEdgeWhite.copy(alpha = 0.78f * starballAlpha),
                    1.00f to Color(0xFFF9B8FF).copy(alpha = 0.88f * starballAlpha),
                ),
                start = gradStart,
                end = gradEnd,
            )

            val sphereClip = Path().apply {
                addOval(
                    Rect(
                        left = cx - clipRadius,
                        top = cy - clipRadius,
                        right = cx + clipRadius,
                        bottom = cy + clipRadius,
                    ),
                )
            }

            // Transform & depth-sort front-hemisphere stars
            val projectedStars = stars.mapNotNull { star ->
                val rc = star.center.rotateY(yawRad).rotateX(pitchRad).rotateZ(rollRad)
                if (rc.z < -0.14f) return@mapNotNull null
                val path = Path()
                star.contour.forEachIndexed { idx, pt ->
                    val rp = pt.rotateY(yawRad).rotateX(pitchRad).rotateZ(rollRad)
                    val sx: Float
                    val sy: Float
                    if (rp.z >= zHorizon) {
                        val factor = (camDist / (camDist - rp.z)) * baseRadius
                        sx = cx + rp.x * factor
                        sy = cy + rp.y * factor
                    } else {
                        // Extend horizon-crossing rim vertices smoothly past clip circle so outer edge stays perfectly circular
                        val xyLen = hypot(rp.x, rp.y).coerceAtLeast(1e-5f)
                        val overR = clipRadius * (1.03f + (zHorizon - rp.z) * 0.42f)
                        sx = cx + (rp.x / xyLen) * overR
                        sy = cy + (rp.y / xyLen) * overR
                    }
                    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                }
                path.close()
                rc.z to path
            }.sortedBy { it.first }

            clipPath(sphereClip) {
                val edgeStrokePx = (2.2.dp.toPx() * (0.75f + 0.35f * scale.coerceAtMost(1.8f)))
                val glowStrokePx = edgeStrokePx * 2.4f

                projectedStars.forEach { (centerZ, starPath) ->
                    // 1. Translucent holographic glass body (pitch & players show clearly through!)
                    drawPath(
                        path = starPath,
                        brush = glassFillBrush,
                    )

                    // 2. Subtle specular frost sheen on front-facing stars
                    if (centerZ > 0.25f) {
                        drawPath(
                            path = starPath,
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.14f * starballAlpha * centerZ),
                                    Color.Transparent,
                                ),
                                center = Offset(cx - clipRadius * 0.22f, cy - clipRadius * 0.28f),
                                radius = clipRadius * 0.85f,
                            ),
                        )
                    }

                    // 3. Soft prismatic outer glass rim aura
                    drawPath(
                        path = starPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                GlassAquaCyan.copy(alpha = 0.32f * starballAlpha),
                                GlassMagenta.copy(alpha = 0.32f * starballAlpha),
                            ),
                            start = gradStart,
                            end = gradEnd,
                        ),
                        style = Stroke(width = glowStrokePx, join = StrokeJoin.Round, cap = StrokeCap.Round),
                    )

                    // 4. Razor-sharp illuminated glass facet border
                    drawPath(
                        path = starPath,
                        brush = glassEdgeBrush,
                        style = Stroke(width = edgeStrokePx, join = StrokeJoin.Round, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

/**
 * Sleek flush-right holographic glass "REPETICIÓN" badge designed to match the exact
 * translucent cyan-indigo-violet-magenta UEFA Champions League Starball transition aesthetic.
 */
@Composable
fun ReplayCornerBadge(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "replay_badge_shimmer")
    val shimmerShift by infiniteTransition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "replay_shimmer_shift",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(34.dp),
    ) {
        // Custom angled holographic frosted-glass trapezoid flush cleanly to the right edge
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val slant = 12.dp.toPx()

            val badgePath = Path().apply {
                moveTo(slant, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }

            // 1. Translucent deep cosmic-glass body with cyan -> violet -> magenta tint
            drawPath(
                path = badgePath,
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xCC112A6E),
                        0.42f to Color(0xD835208A),
                        0.78f to Color(0xD66224AA),
                        1.00f to Color(0xCC8A26B8),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )

            // 2. Subtle animated prismatic light reflection gliding across the glass
            clipPath(badgePath) {
                val beamX = w * shimmerShift
                val beamW = w * 0.36f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            GlassAquaCyan.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.20f),
                            GlassMagenta.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        start = Offset(beamX - beamW, 0f),
                        end = Offset(beamX + beamW, h),
                    ),
                )
            }

            // 3. Top, left-angled, and bottom glowing cyan-violet-magenta crystal border
            val borderPath = Path().apply {
                moveTo(w, 0.75.dp.toPx())
                lineTo(slant, 0.75.dp.toPx())
                lineTo(1.dp.toPx(), h - 0.75.dp.toPx())
                lineTo(w, h - 0.75.dp.toPx())
            }
            drawPath(
                path = borderPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        GlassAquaCyan,
                        GlassSkyBlue,
                        GlassAmethyst,
                        GlassMagenta,
                    ),
                ),
                style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Miter, cap = StrokeCap.Butt),
            )

            // 4. Luminous angled left cyan-white edge accent
            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(GlassEdgeWhite, GlassAquaCyan),
                ),
                start = Offset(slant + 1.5.dp.toPx(), 1.dp.toPx()),
                end = Offset(2.5.dp.toPx(), h - 1.dp.toPx()),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Butt,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 18.dp, end = 16.dp),
        ) {
            // Matching miniature translucent holographic 5-pointed UEFA star emblem
            Canvas(modifier = Modifier.size(16.dp)) {
                val rOuter = size.minDimension * 0.48f
                val rInner = rOuter * 0.45f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val starPath = Path().apply {
                    for (i in 0 until 10) {
                        val r = if (i % 2 == 0) rOuter else rInner
                        val angle = (-90.0 + i * 36.0) * PI / 180.0
                        val px = cx + (cos(angle) * r).toFloat()
                        val py = cy + (sin(angle) * r).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(
                    path = starPath,
                    brush = Brush.linearGradient(
                        colors = listOf(GlassAquaCyan, GlassAmethyst, GlassMagenta),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                )
                drawPath(
                    path = starPath,
                    color = GlassEdgeWhite.copy(alpha = 0.92f),
                    style = Stroke(width = 1.1.dp.toPx(), join = StrokeJoin.Round),
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = stringResource(R.string.badge_replay),
                color = Color.White,
                style = TextStyle(
                    fontFamily = StudioSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 1.8.sp,
                ),
                maxLines = 1,
            )
        }
    }
}
