package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Minimalist pure-white broadcast silhouette of a striker kicking a soccer ball
 * into a goal net with net ripple and crisp impact burst lines (Champions League aesthetic).
 *
 * @param progress 0f..1f across the kick-and-score phase.
 */
@Composable
fun GoalKickSilhouetteCanvas(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val unit = h / 36f

        // --- 1. Minimalist Goal Frame & Net on the Right ---
        val goalLeft = w * 0.67f
        val goalRight = w * 0.93f
        val goalTop = h * 0.16f
        val goalBottom = h * 0.88f

        // Net flexes outward right when the ball hits (p >= 0.56f)
        val impactT = ((p - 0.56f) / 0.44f).coerceIn(0f, 1f)
        val netBulge = if (impactT > 0f) sin(impactT * PI).toFloat() * 4.5f * unit else 0f

        // Goal post (front vertical bar + crossbar + slanted back net frame)
        val frameStroke = Stroke(width = 2.0f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val netStroke = Stroke(width = 0.85f * unit, cap = StrokeCap.Round)

        // Back net mesh lines (subtle crisp white)
        val netColor = Color.White.copy(alpha = 0.52f)
        for (i in 1..3) {
            val frac = i / 4f
            val yLine = goalTop + (goalBottom - goalTop) * frac
            val bulge = netBulge * sin(frac * PI).toFloat()
            val backPath = Path().apply {
                moveTo(goalLeft, yLine)
                quadraticTo(
                    (goalLeft + goalRight) * 0.56f + bulge,
                    yLine - 0.6f * unit,
                    goalRight + bulge * 0.7f,
                    yLine + 1.5f * unit,
                )
            }
            drawPath(backPath, color = netColor, style = netStroke)
        }
        for (i in 1..3) {
            val frac = i / 4f
            val xTop = goalLeft + (goalRight - goalLeft) * frac
            val xBot = xTop + 2.0f * unit
            drawLine(
                color = netColor,
                start = Offset(xTop, goalTop),
                end = Offset(xBot + netBulge * 0.35f, goalBottom),
                strokeWidth = 0.8f * unit,
            )
        }

        // Crisp solid white goal posts + angled back support
        val postPath = Path().apply {
            moveTo(goalLeft, goalBottom)
            lineTo(goalLeft, goalTop)
            lineTo(goalRight - 2f * unit, goalTop)
            quadraticTo(goalRight + netBulge * 0.6f, (goalTop + goalBottom) * 0.48f, goalRight + 1.5f * unit, goalBottom)
        }
        drawPath(postPath, color = Color.White, style = frameStroke)

        // --- 2. Minimalist White Striker Silhouette on the Left ---
        val kickT = (p / 0.45f).coerceIn(0f, 1f) // 0 = wind-up, 1 = full follow-through kick
        val playerX = w * (0.14f + 0.05f * kickT)
        val groundY = h * 0.88f

        // Head
        val headCenter = Offset(playerX + 4.5f * unit, h * 0.24f)
        drawCircle(color = Color.White, radius = 3.6f * unit, center = headCenter)

        // Torso (athletic forward lean)
        val neck = Offset(playerX + 3.2f * unit, h * 0.34f)
        val hip = Offset(playerX - 0.5f * unit, h * 0.57f)
        drawLine(
            color = Color.White,
            start = neck,
            end = hip,
            strokeWidth = 4.4f * unit,
            cap = StrokeCap.Round,
        )

        // Balance arms (swept back & forward)
        drawLine(
            color = Color.White,
            start = Offset(neck.x - 0.5f * unit, neck.y + 1.5f * unit),
            end = Offset(playerX - 7.5f * unit, h * 0.48f - kickT * 2f * unit),
            strokeWidth = 2.4f * unit,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color.White,
            start = Offset(neck.x + 0.5f * unit, neck.y + 1.5f * unit),
            end = Offset(playerX + 10.5f * unit, h * 0.43f - kickT * 1.5f * unit),
            strokeWidth = 2.4f * unit,
            cap = StrokeCap.Round,
        )

        // Planted support leg
        val kneePlant = Offset(playerX - 3.5f * unit, h * 0.73f)
        val footPlant = Offset(playerX - 5.5f * unit, groundY)
        drawLine(Color.White, hip, kneePlant, strokeWidth = 3.1f * unit, cap = StrokeCap.Round)
        drawLine(Color.White, kneePlant, footPlant, strokeWidth = 2.7f * unit, cap = StrokeCap.Round)

        // Swinging kicking leg (animates smoothly from back-swing to high follow-through)
        val swingAngle = -0.75f + 1.55f * kickT // radians
        val thighLen = 9.0f * unit
        val shinLen = 9.0f * unit
        val kneeKick = Offset(
            hip.x + sin(swingAngle) * thighLen,
            hip.y + cos(swingAngle) * thighLen,
        )
        val shinAngle = swingAngle - 0.35f * (1f - kickT)
        val footKick = Offset(
            kneeKick.x + sin(shinAngle) * shinLen,
            kneeKick.y + cos(shinAngle) * shinLen,
        )
        drawLine(Color.White, hip, kneeKick, strokeWidth = 3.1f * unit, cap = StrokeCap.Round)
        drawLine(Color.White, kneeKick, footKick, strokeWidth = 2.7f * unit, cap = StrokeCap.Round)

        // --- 3. Soccer Ball Rocket Trajectory into Top Corner ---
        val ballStartX = playerX + 12f * unit
        val ballStartY = h * 0.74f
        val ballEndX = goalLeft + (goalRight - goalLeft) * 0.56f
        val ballEndY = goalTop + (goalBottom - goalTop) * 0.34f

        val flightT = ((p - 0.22f) / 0.38f).coerceIn(0f, 1f)
        val easedFlight = 1f - (1f - flightT) * (1f - flightT)
        val ballX = ballStartX + (ballEndX - ballStartX) * easedFlight
        val arcLift = sin(easedFlight * PI).toFloat() * 5.5f * unit
        val ballY = ballStartY + (ballEndY - ballStartY) * easedFlight - arcLift
        val ballRadius = 3.1f * unit

        // Clean white speed trail behind the ball while flying
        if (flightT > 0.05f && flightT < 0.98f) {
            val trailT = (flightT - 0.22f).coerceAtLeast(0f)
            val easedTrail = 1f - (1f - trailT) * (1f - trailT)
            val tx = ballStartX + (ballEndX - ballStartX) * easedTrail
            val ty = ballStartY + (ballEndY - ballStartY) * easedTrail - sin(easedTrail * PI).toFloat() * 5.5f * unit
            drawLine(
                color = Color.White.copy(alpha = 0.65f),
                start = Offset(tx, ty),
                end = Offset(ballX, ballY),
                strokeWidth = 1.6f * unit,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(tx, ty + 2.4f * unit),
                end = Offset(ballX - 2f * unit, ballY + 2.0f * unit),
                strokeWidth = 1.0f * unit,
                cap = StrokeCap.Round,
            )
        }

        drawCircle(color = Color.White, radius = ballRadius, center = Offset(ballX, ballY))

        // Crisp white impact burst rays when ball hits net
        if (impactT > 0.02f && impactT < 0.85f) {
            val rayAlpha = (1f - impactT / 0.85f).coerceIn(0f, 1f)
            val rayInner = (3.5f + impactT * 3.5f) * unit
            val rayOuter = (6.5f + impactT * 7.0f) * unit
            for (k in 0 until 6) {
                val ang = (k * 60.0 + 15.0) * PI / 180.0
                drawLine(
                    color = Color.White.copy(alpha = rayAlpha * 0.9f),
                    start = Offset(ballEndX + cos(ang).toFloat() * rayInner, ballEndY + sin(ang).toFloat() * rayInner),
                    end = Offset(ballEndX + cos(ang).toFloat() * rayOuter, ballEndY + sin(ang).toFloat() * rayOuter),
                    strokeWidth = 1.25f * unit,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Minimalist pure-white broadcast silhouette of Humberto "Chupete" Suazo's iconic celebration
 * (bald head, broad shoulders, elbows raised out wide, index fingers pointing to both ears,
 * flanked by crisp twin stars matching the Sueños de Niñez emblem).
 *
 * @param progress 0f..1f across the celebration hold phase.
 */
@Composable
fun ChupeteCelebrationSilhouetteCanvas(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.50f
        val unit = h / 36f

        // Punchy entry pop + subtle energetic bounce
        val popScale = when {
            p < 0.20f -> 0.78f + (p / 0.20f) * 0.28f
            p < 0.35f -> 1.06f - ((p - 0.20f) / 0.15f) * 0.06f
            else -> 1.0f + sin((p - 0.35f) * PI * 2.0).toFloat() * 0.025f
        }
        val u = unit * popScale
        val baseY = h * 0.95f

        // --- 1. Iconic Broad Shoulders & Upper Torso Silhouette ---
        val torsoPath = Path().apply {
            moveTo(cx - 12.5f * u, baseY)
            lineTo(cx - 10.5f * u, h * 0.57f)
            quadraticTo(cx - 5.5f * u, h * 0.49f, cx, h * 0.50f)
            quadraticTo(cx + 5.5f * u, h * 0.49f, cx + 10.5f * u, h * 0.57f)
            lineTo(cx + 12.5f * u, baseY)
            close()
        }
        drawPath(torsoPath, color = Color.White)

        // --- 2. Clean Bald Head & Neck Silhouette ---
        val headY = h * 0.34f
        // Neck
        drawLine(
            color = Color.White,
            start = Offset(cx, headY + 4.5f * u),
            end = Offset(cx, h * 0.53f),
            strokeWidth = 5.2f * u,
            cap = StrokeCap.Round,
        )
        // Rounded oval bald head
        val headPath = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = cx - 5.2f * u,
                    top = headY - 6.2f * u,
                    right = cx + 5.2f * u,
                    bottom = headY + 5.6f * u,
                ),
            )
        }
        drawPath(headPath, color = Color.White)

        // Subtle dark cutout smile & eyes accent so the celebration reads unmistakably like the emblem
        val eyeY = headY - 0.8f * u
        drawLine(
            color = Color(0xFF020056),
            start = Offset(cx - 3.0f * u, eyeY),
            end = Offset(cx - 1.1f * u, eyeY),
            strokeWidth = 1.25f * u,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFF020056),
            start = Offset(cx + 1.1f * u, eyeY),
            end = Offset(cx + 3.0f * u, eyeY),
            strokeWidth = 1.25f * u,
            cap = StrokeCap.Round,
        )
        val smilePath = Path().apply {
            moveTo(cx - 2.4f * u, headY + 2.0f * u)
            quadraticTo(cx, headY + 3.8f * u, cx + 2.4f * u, headY + 2.0f * u)
        }
        drawPath(
            smilePath,
            color = Color(0xFF020056),
            style = Stroke(width = 1.25f * u, cap = StrokeCap.Round),
        )

        // --- 3. Both Arms Raised Wide + Index Fingers Pointing to Ears (Signature Chupete Pose!) ---
        val armPulse = sin(p * PI * 3.0).toFloat() * 0.8f * u
        // Left arm: shoulder -> wide raised elbow -> raised fist/hand -> index finger pointing to left ear
        val leftShoulder = Offset(cx - 9.0f * u, h * 0.58f)
        val leftElbow = Offset(cx - 23.0f * u, h * 0.44f - armPulse)
        val leftWrist = Offset(cx - 12.0f * u, h * 0.30f - armPulse * 0.5f)
        val leftFingerTip = Offset(cx - 6.0f * u, headY + 0.6f * u)

        drawLine(Color.White, leftShoulder, leftElbow, strokeWidth = 4.2f * u, cap = StrokeCap.Round)
        drawLine(Color.White, leftElbow, leftWrist, strokeWidth = 3.8f * u, cap = StrokeCap.Round)
        drawCircle(color = Color.White, radius = 2.6f * u, center = leftWrist)
        drawLine(Color.White, leftWrist, leftFingerTip, strokeWidth = 2.0f * u, cap = StrokeCap.Round)

        // Right arm: mirrored
        val rightShoulder = Offset(cx + 9.0f * u, h * 0.58f)
        val rightElbow = Offset(cx + 23.0f * u, h * 0.44f - armPulse)
        val rightWrist = Offset(cx + 12.0f * u, h * 0.30f - armPulse * 0.5f)
        val rightFingerTip = Offset(cx + 6.0f * u, headY + 0.6f * u)

        drawLine(Color.White, rightShoulder, rightElbow, strokeWidth = 4.2f * u, cap = StrokeCap.Round)
        drawLine(Color.White, rightElbow, rightWrist, strokeWidth = 3.8f * u, cap = StrokeCap.Round)
        drawCircle(color = Color.White, radius = 2.6f * u, center = rightWrist)
        drawLine(Color.White, rightWrist, rightFingerTip, strokeWidth = 2.0f * u, cap = StrokeCap.Round)

        // --- 4. Twin Crisp White Accent Stars on Each Side (echoing the Sueños de Niñez emblem) ---
        val starAlpha = (if (p < 0.25f) p / 0.25f else 1f).coerceIn(0f, 1f)
        drawCrispFivePointStar(
            center = Offset(cx - 31f * u, h * 0.56f),
            outerRadius = 3.6f * u,
            color = Color.White.copy(alpha = starAlpha * 0.92f),
        )
        drawCrispFivePointStar(
            center = Offset(cx - 25f * u, h * 0.24f),
            outerRadius = 2.2f * u,
            color = Color.White.copy(alpha = starAlpha * 0.75f),
        )
        drawCrispFivePointStar(
            center = Offset(cx + 31f * u, h * 0.56f),
            outerRadius = 3.6f * u,
            color = Color.White.copy(alpha = starAlpha * 0.92f),
        )
        drawCrispFivePointStar(
            center = Offset(cx + 25f * u, h * 0.24f),
            outerRadius = 2.2f * u,
            color = Color.White.copy(alpha = starAlpha * 0.75f),
        )
    }
}

/**
 * Kinetic white puff / sparkle sweep matching frames f062-f072 of the reference GIF
 * as "¡GOOOL!" bursts onto the bar.
 */
@Composable
fun GoalTextBurstOverlay(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.01f || p >= 0.99f) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val unit = h / 36f
        val frontX = w * (0.10f + 0.85f * p)
        val fade = (1f - p).coerceIn(0f, 1f)

        // Crisp stylized white cloud-puff ring sweeping right
        val puffRadius = (6.5f + p * 5.0f) * unit
        drawCircle(
            color = Color.White.copy(alpha = fade * 0.85f),
            radius = puffRadius,
            center = Offset(frontX, h * 0.50f),
            style = Stroke(width = 1.6f * unit),
        )
        drawCircle(
            color = Color.White.copy(alpha = fade * 0.55f),
            radius = puffRadius * 0.65f,
            center = Offset(frontX - 4.5f * unit, h * 0.36f),
            style = Stroke(width = 1.2f * unit),
        )

        // Crisp micro-sparks scattering outward
        val offsets = listOf(
            Offset(4f, -8f),
            Offset(9f, -3f),
            Offset(6f, 7f),
            Offset(-4f, 8f),
            Offset(12f, 2f),
            Offset(-6f, -6f),
        )
        offsets.forEachIndexed { idx, dir ->
            val sx = frontX + dir.x * unit * (0.4f + p * 1.1f)
            val sy = h * 0.50f + dir.y * unit * (0.4f + p * 1.1f)
            val r = (1.6f - (idx % 2) * 0.5f) * unit * fade
            if (r > 0.3f) {
                drawCircle(color = Color.White.copy(alpha = fade * 0.95f), radius = r, center = Offset(sx, sy))
            }
        }
    }
}

private fun DrawScope.drawCrispFivePointStar(
    center: Offset,
    outerRadius: Float,
    color: Color,
) {
    val innerRadius = outerRadius * 0.42f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = (-90.0 + i * 36.0) * PI / 180.0
        val x = center.x + (cos(angle) * r).toFloat()
        val y = center.y + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = color)
}
