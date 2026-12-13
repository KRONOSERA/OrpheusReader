package eu.kanade.presentation.theme

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.*
import kotlin.random.Random

@Composable
internal fun Modifier.activeArt(header: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    return themeArt(LocalThemeSpec.current, header, if (header) colors.surface else colors.background, colors.primary)
}

@Composable
internal fun Modifier.themeArt(spec: ThemeSpec, header: Boolean, base: Color, accent: Color): Modifier {
    val fx = spec.effects ?: return this
    if (fx.intensity == 0f) return this
    val strength = LocalStrength.current
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val live = resumed && MotionClock.policy.allowed && strength != Strength.Off && fx.type != EffectType.GRADIENT &&
        (header || fx.type == EffectType.NEON_DRIFT || fx.type == EffectType.SLOW_BLOOM)
    val amount = if (!live) 0 else strength.count(when (fx.type) {
        EffectType.GOLD_SHIMMER -> MotionConfig.DUST
        EffectType.PETAL_FALL -> MotionConfig.PETALS
        EffectType.STARFIELD -> MotionConfig.STARS
        else -> 0
    })
    val foreground = MaterialTheme.colorScheme.onBackground
    val cap = remember(base, foreground, header) {
        if (header) 1f else maxOverlayAlpha(base, foreground)
    }
    val ticket = remember(amount) { MotionClock.Ticket(amount) }
    if (live) DisposableEffect(ticket) {
        MotionClock.attach(ticket, true)
        onDispose { MotionClock.attach(ticket, false) }
    }
    return drawWithCache {
        val art = Artwork(fx, size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f), density,
            base.toArgb(), accent.toArgb(), live, strength, amount, header, cap)
        onDrawBehind {
            val seconds = if (live) (MotionClock.nanos / 1e9 * strength.speed * fx.speed).toFloat() else 0f
            art.draw(drawContext.canvas.nativeCanvas, seconds, ticket.count)
        }
    }
}

// Every channel of any opaque stop is bounded by the black and white endpoints.
// A title on a header uses its own opaque surface. Background gradients use this stricter cap.
internal fun maxOverlayAlpha(base: Color, text: Color): Float {
    var safe = 0f
    var high = .5f
    repeat(10) {
        val mid = (safe + high) / 2
        val light = mix(base, Color.White, mid)
        val dark = mix(base, Color.Black, mid)
        if (min(contrast(light, text), contrast(dark, text)) >= 4.55f) safe = mid else high = mid
    }
    return safe
}

private const val TAU = 6.2831855f

private class Artwork(
    private val fx: ThemeEffects,
    private val width: Float,
    private val height: Float,
    private val dp: Float,
    private val base: Int,
    private val primary: Int,
    private val live: Boolean,
    strength: Strength,
    amount: Int,
    header: Boolean,
    private val cap: Float,
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val path = Path()
    private val petal = Path().apply {
        moveTo(0f, .5f)
        cubicTo(-.7f, 0f, -.26f, -.7f, 0f, -.31f)
        cubicTo(.28f, -.72f, .66f, .06f, 0f, .5f)
        close()
    }
    private val stops = if (live) fx.stops else fx.fallback
    private val colors = stops.map { it.color.toArgb() }.toIntArray()
    private val positions = stops.map { it.position }.toFloatArray()
    private val alpha = fx.intensity * (if (strength == Strength.Off) 1f else strength.alpha)
    private val cx = width / 2
    private val cy = height / 2
    private val band = MotionConfig.BAND * width
    private val gradient = when {
        !live -> LinearGradient(0f, 0f, width, height, colors, positions, Shader.TileMode.CLAMP)
        fx.type == EffectType.SLOW_BLOOM -> RadialGradient(cx, cy, width * .84f, colors, positions, Shader.TileMode.CLAMP)
        fx.type == EffectType.GOLD_SHIMMER -> LinearGradient(
            0f, 0f, band, -band * .3f, intArrayOf(colors[0] and 0xffffff, colors[0], colors[0] and 0xffffff),
            null, Shader.TileMode.CLAMP,
        )
        fx.type == EffectType.NEON_DRIFT -> LinearGradient(0f, cy, width, cy, colors, positions, Shader.TileMode.CLAMP)
        else -> null
    }
    private val glow = if (live && header && fx.type == EffectType.NEON_DRIFT) {
        RadialGradient(14f * dp, cy, 18f * dp, primary, primary and 0xffffff, Shader.TileMode.CLAMP)
    } else null
    private val random = Random(width.toBits() xor height.toBits() xor fx.type.ordinal)
    private fun pick(range: ClosedFloatingPointRange<Float>) = range.start + random.nextFloat() * (range.endInclusive - range.start)
    private inner class Particle {
        var x = random.nextFloat() * width
        val y = random.nextFloat()
        val phase = random.nextFloat() * TAU
        val size = pick(when (fx.type) {
            EffectType.PETAL_FALL -> MotionConfig.petalSize
            EffectType.STARFIELD -> MotionConfig.starSize
            else -> MotionConfig.dustSize
        }) * dp
        val period = pick(when (fx.type) {
            EffectType.PETAL_FALL -> MotionConfig.swayPeriod
            EffectType.STARFIELD -> MotionConfig.starPeriod
            else -> MotionConfig.dustPeriod
        })
        val speed = pick(MotionConfig.petalFall) * dp
        val sway = pick(MotionConfig.swaySize) * dp
        val spin = pick(MotionConfig.rotation)
        val opacity = pick(MotionConfig.petalAlpha)
        var cycle = -1
    }
    private val particles = Array(amount) { Particle() }
    private var nextShot = -1f
    private var shotX = 0f

    private fun opacity(value: Float) {
        paint.alpha = (min(value * alpha, cap) * 255).toInt().coerceIn(0, 255)
    }

    private fun fill(canvas: Canvas, shader: Shader?, strength: Float) {
        paint.shader = shader
        opacity(strength)
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.shader = null
    }

    fun draw(canvas: Canvas, time: Float, count: Int) {
        canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        canvas.drawColor(base)
        if (!live) {
            fill(canvas, gradient, MotionConfig.FALLBACK)
        } else when (fx.type) {
            EffectType.NEON_DRIFT -> {
                matrix.setRotate(360f * (time % MotionConfig.DRIFT) / MotionConfig.DRIFT, cx, cy)
                gradient?.setLocalMatrix(matrix)
                fill(canvas, gradient, MotionConfig.NEON_ALPHA)
                val pulse = (sin(TAU * time / MotionConfig.PULSE) + 1f) / 2
                if (glow != null) fill(canvas, glow, MotionConfig.PULSE_MIN + (1f - MotionConfig.PULSE_MIN) * pulse)
            }
            EffectType.SLOW_BLOOM -> {
                val phase = TAU * time / MotionConfig.BLOOM
                matrix.setTranslate(cx * cos(phase), cy * sin(phase))
                gradient?.setLocalMatrix(matrix)
                fill(canvas, gradient, MotionConfig.BLOOM_ALPHA)
            }
            EffectType.SLOW_TIDE -> {
                paint.color = primary
                for (wave in MotionConfig.waves) {
                    opacity(wave.alpha)
                    path.rewind()
                    path.moveTo(0f, height)
                    var x = 0f
                    while (x < width + 5f * dp) {
                        val y = sin(TAU * (x / dp - time * wave.speed) / wave.length)
                        path.lineTo(x, height - (1.08f + y) * wave.amplitude * dp)
                        x += 5f * dp
                    }
                    path.lineTo(width, height)
                    path.close()
                    canvas.drawPath(path, paint)
                }
            }
            EffectType.GOLD_SHIMMER -> {
                val clock = time % (MotionConfig.SWEEP + MotionConfig.REST)
                if (clock < MotionConfig.SWEEP) {
                    val progress = (1f - cos(clock / MotionConfig.SWEEP * PI.toFloat())) * .5f
                    matrix.setTranslate(-band * 1.2f - height * .3f + (width + band * 1.4f + height * .3f) * progress, 0f)
                    gradient?.setLocalMatrix(matrix)
                    fill(canvas, gradient, MotionConfig.GOLD_ALPHA)
                }
                dots(canvas, time, count, false)
            }
            EffectType.STARFIELD -> dots(canvas, time, count, true)
            EffectType.PETAL_FALL -> {
                paint.color = colors[0]
                for (index in 0 until count) {
                    val part = particles[index]
                    val span = height + part.size * 2
                    val position = part.y + time * part.speed / span
                    val turn = position.toInt()
                    if (turn != part.cycle) {
                        part.cycle = turn
                        part.x = random.nextFloat() * width
                    }
                    opacity(part.opacity)
                    canvas.save()
                    canvas.translate(part.x + part.sway * sin(time * TAU / part.period + part.phase), (position - turn) * span - part.size)
                    canvas.rotate((time * part.spin + part.phase * 57f) % 360f)
                    canvas.scale(part.size, part.size)
                    canvas.drawPath(petal, paint)
                    canvas.restore()
                }
            }
            EffectType.GRADIENT -> fill(canvas, gradient, MotionConfig.FALLBACK)
        }
        canvas.restore()
    }

    private fun dots(canvas: Canvas, time: Float, count: Int, stars: Boolean) {
        val range = if (stars) MotionConfig.starAlpha else MotionConfig.dustAlpha
        paint.color = colors[0]
        if (stars && (nextShot < 0 || time > nextShot + MotionConfig.SHOOT)) {
            nextShot = time + pick(MotionConfig.shootingPeriod)
            shotX = random.nextFloat() * width * .6f
        }
        val shooting = stars && time >= nextShot && count > 0
        val limit = if (shooting) count - 1 else count
        for (index in 0 until limit) {
            val dot = particles[index]
            val f = .5f + .5f * sin(TAU * time / dot.period + dot.phase)
            opacity(range.start + f * (range.endInclusive - range.start))
            canvas.drawCircle(dot.x, dot.y * height, dot.size * .5f, paint)
        }
        if (shooting) {
            val progress = (time - nextShot) / MotionConfig.SHOOT
            opacity(sin(PI.toFloat() * progress))
            val x = shotX + progress * width * .35f
            val y = height * (.12f + progress * .65f)
            paint.strokeWidth = dp
            canvas.drawLine(x - 24 * dp, y - 7 * dp, x, y, paint)
        }
    }
}
