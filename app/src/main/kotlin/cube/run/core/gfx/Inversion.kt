package cube.run.core.gfx

import android.util.Log
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import cube.run.crash.CrashCatcher

/**
 * The Inverted world's colour flip, as one full-screen quad over the finished 3D scene: no
 * shader and no offscreen copy, only fixed-function blending that every GLES 2 phone has.
 * Fading by [amount] a means `a·(1 − dst) + (1 − a)·dst = a + (1 − 2a)·dst`: the quad's colour
 * is a, and the destination is scaled by a blend constant |1 − 2a|, added below the midpoint and
 * subtracted above it. Alpha is left alone (the surface may be composited).
 *
 * A driver that raises an error on the blend equation or constant falls back to the plain
 * `1 − dst` flip, which snaps over at the halfway point instead of fading.
 */
object Inversion {
    private var checked = false
    private var hard = false

    /** Invert the screen by [amount] (0 none, 1 fully). [shapes] must not be drawing, with a 2D projection set. */
    fun draw(shapes: ShapeRenderer, w: Float, h: Float, amount: Float) {
        if (amount <= 0.004f) return
        val a = amount.coerceAtMost(1f)
        if (!checked) {
            checked = true
            drainErrors()
            fade(shapes, w, h, a)
            hard = drainErrors() > 0
            if (hard) {
                Log.w("CubeRun", "inversion: hard flip (the driver refused blend constants)")
                CrashCatcher.note("GPU fallback inversion", "hard flip")
            }
            restore()
            return
        }
        if (hard) { if (a >= 0.5f) flip(shapes, w, h) } else fade(shapes, w, h, a)
        restore()
    }

    private fun fade(shapes: ShapeRenderer, w: Float, h: Float, a: Float) {
        val gl = Gdx.gl
        gl.glEnable(GL20.GL_BLEND)
        val k = kotlin.math.abs(1f - 2f * a)
        gl.glBlendColor(k, k, k, 1f)
        gl.glBlendEquationSeparate(if (a <= 0.5f) GL20.GL_FUNC_ADD else GL20.GL_FUNC_SUBTRACT, GL20.GL_FUNC_ADD)
        gl.glBlendFuncSeparate(GL20.GL_ONE, GL20.GL_CONSTANT_COLOR, GL20.GL_ZERO, GL20.GL_ONE)
        quad(shapes, w, h, a)
    }

    private fun flip(shapes: ShapeRenderer, w: Float, h: Float) {
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFuncSeparate(GL20.GL_ONE_MINUS_DST_COLOR, GL20.GL_ZERO, GL20.GL_ZERO, GL20.GL_ONE)
        quad(shapes, w, h, 1f)
    }

    private fun quad(shapes: ShapeRenderer, w: Float, h: Float, c: Float) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(c, c, c, 1f)
        shapes.rect(0f, 0f, w, h)
        shapes.end()
    }

    private fun restore() {
        val gl = Gdx.gl
        gl.glBlendEquation(GL20.GL_FUNC_ADD)
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** Clear GL's error flags and count them (bounded: a lost context may never report "no error"). */
    private fun drainErrors(): Int {
        var errors = 0
        while (errors < 16 && Gdx.gl.glGetError() != GL20.GL_NO_ERROR) errors++
        return errors
    }

    /** Tests: decide again on the next draw. */
    fun reset() { checked = false; hard = false }
}
