package eu.kanade.tachiyomi.ui.reader

import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import kotlin.math.ceil

/** Integrate fractions so 60, 90 and 120 Hz displays travel at the same rate. */
internal class ReadingPace(val seconds: Int) {
    init { require(seconds in 3..120) }
    private var remainder = 0.0
    fun pixels(height: Int, deltaNanos: Long): Int {
        if (height <= 0 || deltaNanos <= 0) return 0
        remainder += height.toDouble() * deltaNanos.coerceAtMost(100_000_000L) / (seconds * 1e9)
        return remainder.toInt().also { remainder -= it }
    }
    fun minutes(current: Int, total: Int) =
        ceil((total - current + 1).coerceAtLeast(0) * seconds.toDouble() / 60).toInt()

    companion object {
        val choices = listOf(5, 10, 15, 20, 30, 45, 60)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object PageDetail {
    private const val KERNEL = """
        uniform shader page;
        half4 main(float2 p) {
            half4 c = page.eval(p);
            half3 ring = page.eval(p + float2(1, 0)).rgb + page.eval(p - float2(1, 0)).rgb
                       + page.eval(p + float2(0, 1)).rgb + page.eval(p - float2(0, 1)).rgb;
            return half4(clamp(c.rgb + (c.rgb * 4.0 - ring) * 0.13, half3(0.0), half3(c.a)), c.a);
        }
    """

    fun apply(view: View, enabled: Boolean) {
        if (!enabled) {
            view.setRenderEffect(null)
            return
        }
        val effect = runCatching {
            android.graphics.RenderEffect.createRuntimeShaderEffect(android.graphics.RuntimeShader(KERNEL), "page")
        }.getOrNull()
        view.setRenderEffect(effect)
    }
}
