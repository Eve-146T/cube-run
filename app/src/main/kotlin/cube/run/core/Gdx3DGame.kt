package cube.run.core

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.GL30
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.Material
import com.badlogic.gdx.graphics.g3d.Model
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder
import com.badlogic.gdx.graphics.glutils.ImmediateModeRenderer20
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.BufferUtils
import cube.run.core.gfx.MatrixWireBatch
import cube.run.core.gfx.CapsuleBatch
import cube.run.core.gfx.BoxMeshKit
import cube.run.core.gfx.BubbleRenderer
import cube.run.core.gfx.PrismBatch
import cube.run.core.gfx.PerfMonitor
import cube.run.core.gfx.ShardSystem
import cube.run.core.gfx.TouchInput
import cube.run.core.gfx.TerrainHeight
import cube.run.core.gfx.TouchListener
import cube.run.core.gfx.WorldBend
import cube.run.core.gfx.WorldBoxBatch
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Base class for every 3D game (libGDX). Owns the frame: camera, lit
 * environment, gradient sky, the render order, and the "juice" ([shake],
 * [flash], [burst3d]). The heavy lifting lives in `core.gfx`:
 *  - [WorldBoxBatch] — every static box in ONE draw call, with baked lighting
 *    and distance fog ([renderWorldBatched] / [worldBox] / [worldBoxSpin])
 *  - [ShardSystem] — pooled cube-shard particles, one draw call
 *  - [TouchInput] — tap / drag / swipe → the open callbacks below (GL thread)
 *  - [PerfMonitor] — optional FPS readout + frame-time log
 *
 * Subclasses implement [init] / [tick] / [renderWorld] (ModelBatch, for the
 * rotating or blended pieces only). After session.gameOver() the loop keeps
 * running for death animation — guard gameplay logic with session.isOver.
 */
abstract class Gdx3DGame(val session: GameSession) : ApplicationAdapter(), TouchListener {

    /** Consumed on the next GL frame, after the first frame's buffer swap. */
    var onFirstFrame: (() -> Unit)? = null
    var onSceneFrame: (() -> Unit)? = null
    private var sceneFrameDrawn = false
    @Volatile private var sceneFramesDrawn = 0L
    /** Waiting scene-frame callbacks, each with the frame count it waits for. Several may wait at
     * once (a menu return and a caller waiting for the scene); one never replaces another. */
    private val sceneWaits = ArrayList<Pair<Long, () -> Unit>>(4)
    @Volatile private var sceneWaiting = false

    /** The caller may change the shared opening pose while a GL frame is in flight.
     * Wait past that frame and a newly rendered complete scene, including its swap. */
    fun afterFreshSceneFrame(action: () -> Unit) = waitForScene(2, action)

    /** GL-thread resets happen before drawing, so the next complete scene swap is sufficient. */
    internal fun afterNextSceneFrame(action: () -> Unit) = waitForScene(1, action)

    private fun waitForScene(frames: Int, action: () -> Unit) {
        synchronized(sceneWaits) { sceneWaits.add((sceneFramesDrawn + frames) to action); sceneWaiting = true }
    }

    /** Runs the callbacks whose frame has been drawn. GL thread; allocates nothing when none wait. */
    private fun runSceneWaits() {
        if (!sceneWaiting) return
        var due: (() -> Unit)? = null
        do {
            due = null
            synchronized(sceneWaits) {
                val i = sceneWaits.indexOfFirst { sceneFramesDrawn >= it.first }
                if (i >= 0) due = sceneWaits.removeAt(i).second
                sceneWaiting = sceneWaits.isNotEmpty()
            }
            due?.invoke()
        } while (due != null)
    }
    private var firstFrameDrawn = false
    private var firstFrameReported = false
    private var startupStep = -1
    private var terrain: TerrainHeight? = null
    // Depth is rebuilt after every swap. Let tile GPUs discard it instead of storing it to memory.
    private val discardDepth = BufferUtils.newIntBuffer(1).apply { put(GL30.GL_DEPTH); flip() }

    /** The intro only needs the player; prepare scenery batches while its native animation continues. */
    protected open val hasLaunchOpening = false
    /** Scene assets needed during a run; called once after both scene and batches exist. */
    protected open fun prepareSceneResources() {}
    /** Scene frames drawn behind the launch's native cube are not reported through [onSceneFrame]. */
    protected open fun sceneHidden() = false
    /** CPU time the last scene frame took to simulate and issue its drawing (GL thread). */
    protected var lastFrameWorkNanos = 0L
        private set
    internal var renderProbe: ((String) -> Unit)? = null

    lateinit var cam: PerspectiveCamera
    lateinit var env: Environment
    private lateinit var batch: ModelBatch
    private lateinit var modelShaders: cube.run.core.gfx.FixedLightShaderProvider
    private lateinit var shapes: ShapeRenderer
    private lateinit var kit: BoxMeshKit
    private lateinit var world: WorldBoxBatch
    /** See-through floor pieces (Outer Space's glass road): blended over everything opaque, so what is below shows. */
    private lateinit var glass: WorldBoxBatch
    /** Boxes fading in out of the distance ([worldBox] with alpha < 1): drawn after everything opaque they may stand in front of. */
    private lateinit var fading: WorldBoxBatch
    private lateinit var coins: PrismBatch
    private lateinit var matrixWires: MatrixWireBatch
    private lateinit var crystals: cube.run.core.gfx.CrystalBatch
    private lateinit var facetBatch: cube.run.core.gfx.FacetBatch
    /** Faceted shapes (planets, asteroids, stars), drawn in one pass with the world. */
    val facets: cube.run.core.gfx.FacetBatch get() = facetBatch
    private lateinit var capsules: CapsuleBatch
    /** The soap-bubble shader (blended pass; use from [renderBlended]). */
    private var bubbleRenderer: BubbleRenderer? = null
    private var disposed = false
    val bubbles: BubbleRenderer get() = bubbleRenderer ?: BubbleRenderer(mb).also { bubbleRenderer = it }
    private lateinit var shards: ShardSystem
    private lateinit var perf: PerfMonitor
    val mb = ModelBuilder()

    var bgTop: Color = Color.valueOf("3A2A7E")
    var bgBottom: Color = Color.valueOf("120E2C")

    /** Total elapsed seconds. */
    var time = 0f
        private set
    private var preciseTime = 0.0
    /** Before gameplay begins, continue the visible intro time across renderers. */
    protected fun alignOpeningTime(seconds: Float) {
        preciseTime = seconds.toDouble(); time = seconds
    }
    private val frameStepper = FrameStepper()
    private var resumed = true

    val sw: Int get() = Gdx.graphics.width
    val sh: Int get() = Gdx.graphics.height

    private val owned = ArrayList<Model>()
    private val rnd = Random(System.nanoTime())
    private var shakeMag = 0f
    private var slowLeft = 0f
    private var slowScale = 1f
    /** Current simulation speed (1 = real time); eased toward [slowMo]'s target. */
    var timeScale = 1f
        private set
    private var flashColor = Color(1f, 1f, 1f, 0f)
    /** 0..1: the Calm filter, a soft haze over the 3D scene (heavier towards the sky) that mutes its colours. */
    var calmWash = 0f
    /** 0..1: the Inverted world's colour flip, over the whole 3D scene (see [cube.run.core.gfx.Inversion]). */
    var invert = 0f
    /**
     * The 3D picture's horizontal scale: 1 normally, −1 reflected (the Inverted world's looking
     * glass), passing through 0 as it folds over. Faces wind the other way while it is negative.
     */
    var mirrorX = 1f
    private val mirrorM = Matrix4()
    private val mistLow = Color(.95f, .94f, .92f, 0f)
    private val mistHigh = Color(.97f, .96f, .95f, 0f)
    private val camSave = Vector3()
    private val uiMatrix = Matrix4()

    /** Draw the on-screen FPS counter (top-left). Cheap; flip true to show it. */
    var showFps = false
    /** Emit frame-time / draw-call stats to logcat once per second (tag PERF). Flip true to benchmark. */
    var perfLog = false

    abstract fun init()
    abstract fun tick(dt: Float)
    protected open fun tickOpening() {}

    /** While true the frame is drawn but nothing advances: [tick] gets dt = 0 and [time] holds. */
    open fun paused(): Boolean = false

    /** Reset transient presentation; retain all shaders, batches, meshes and the SurfaceView. */
    protected fun resetPresentation() {
        shakeMag = 0f; slowLeft = 0f; slowScale = 1f; timeScale = 1f
        flashColor.a = 0f
        shards.clear()
        (Gdx.input.inputProcessor as? TouchInput)?.reset()
        frameStepper.reset()
    }
    abstract fun renderWorld(batch: ModelBatch, env: Environment)

    /** Blended extras drawn after the ModelBatch pass (the bubble): depth-tested, not written. */
    open fun renderBlended() {}

    /** True on frames with a model below the glass road: [renderBeneathGlass] then draws it before the glass. */
    open fun beneathGlass(): Boolean = false

    /** Models that must show through the glass road (a cube falling beneath it). Drawn before the glass pass. */
    open fun renderBeneathGlass(batch: ModelBatch, env: Environment) {}

    /**
     * Fill the world-box batch: called once per frame, before the ModelBatch pass.
     * Queue boxes with [worldBox] / [worldBoxSpin]; anything needing rotation,
     * blending or custom materials stays in [renderWorld].
     */
    open fun renderWorldBatched() {}

    /** Background shapes behind all geometry, including translucent scenery during navigation. */
    open fun renderWorldBackdrop(shapes: ShapeRenderer) {}

    /**
     * Blended, unlit shapes in world space, drawn after the opaque world and
     * before the ModelBatch pass (depth-tested, not written): the sunbursts
     * behind showpieces. Use [sunburst] from here.
     */
    open fun renderWorldShapes(shapes: ShapeRenderer) {}

    /**
     * Optional screen-space overlay drawn after the world (filled shapes).
     * Coordinates are pixels with origin bottom-left, y up. The [ShapeRenderer]
     * is already in [ShapeRenderer.ShapeType.Filled] begin/end with blending on.
     */
    open fun renderHud(shapes: ShapeRenderer, w: Float, h: Float) {}

    // touch callbacks (see TouchListener); override what you need
    override fun onDown(x: Float, y: Float) {}
    override fun onDrag(x: Float, y: Float, dx: Float, dy: Float) {}
    override fun onUp(x: Float, y: Float) {}
    override fun onTap(x: Float, y: Float) {}
    override fun onSwipe(dir: Int) {}

    companion object {
        const val LEFT = TouchInput.LEFT
        const val RIGHT = TouchInput.RIGHT
        const val UP = TouchInput.UP
        const val DOWN = TouchInput.DOWN
        /** Fading boxes at least this opaque are drawn solid; at most [CLEAR], not at all. */
        private const val OPAQUE = 0.996f
        private const val CLEAR = 0.004f
    }

    // ----------------------------------------------------------------- setup

    override fun create() {
        LaunchTrace.mark("gl create")
        cube.run.crash.CrashCatcher.note("GPU", "${Gdx.gl.glGetString(com.badlogic.gdx.graphics.GL20.GL_RENDERER)} · ${Gdx.gl.glGetString(com.badlogic.gdx.graphics.GL20.GL_VERSION)}")
        cam = PerspectiveCamera(60f, sw.toFloat(), sh.toFloat()).apply {
            position.set(7f, 7f, 7f)
            lookAt(0f, 0f, 0f)
            near = 0.1f
            far = 400f
            update()
        }
        kit = BoxMeshKit(mb)
        LaunchTrace.mark("box kit")
        env = kit.environment()
        modelShaders = cube.run.core.gfx.FixedLightShaderProvider(env)
        batch = ModelBatch(modelShaders)
        perf = PerfMonitor(showFps, perfLog)
        Gdx.input.inputProcessor = TouchInput(this, { sw }, { session.isOver || paused() || Stage.mode != Stage.NONE })
        if (hasLaunchOpening) startupStep = 0 else for (step in 0..6) prepareRenderer(step)
        init()
        if (!hasLaunchOpening) prepareSceneResources()
        LaunchTrace.mark(if (hasLaunchOpening) "cube ready" else "game ready")
    }

    private var shapeShader: ShaderProgram? = null

    /** The shape renderer, with libGDX's own shader taught the [WorldBend] (flat screen-space drawing sits at z = 0, unbent). */
    private fun bentShapes(): ShapeRenderer {
        val stock = ImmediateModeRenderer20.createDefaultShader(false, true, 0)
        val plain = stock.vertexShaderSource
        val fragment = stock.fragmentShaderSource
        stock.dispose()
        val vertex = plain.replace("void main() {", WorldBend.GLSL + "\nvoid main() {")
            .replace("gl_Position = u_projModelView * a_position;", "gl_Position = u_projModelView * a_position + u_projModelView * vec4(bendOffset(a_position.xyz), 0.0);")
        val shader = ShaderProgram(vertex, fragment)
        if (!shader.isCompiled || vertex == plain) { shader.dispose(); return ShapeRenderer() }
        shapeShader = shader
        return ShapeRenderer(5000, shader)
    }

    /** World shapes follow the bend (road cues) or not (the sky): flushes what is queued under the old setting. */
    fun bendShapes(shapes: ShapeRenderer, on: Boolean) {
        val shader = shapeShader ?: return
        shapes.flush()
        shader.bind(); WorldBend.apply(shader, on)
    }

    private fun prepareRenderer(step: Int) {
        when (step) {
            0 -> shapes = bentShapes()
            1 -> matrixWires = MatrixWireBatch(kit)
            2 -> {
                world = WorldBoxBatch(kit, wires = matrixWires).also { it.terrain = terrain }
                glass = WorldBoxBatch(kit, maxBoxes = 360).also { it.terrain = terrain }
                fading = WorldBoxBatch(kit, maxBoxes = 400, layered = true).also { it.terrain = terrain }
            }
            3 -> coins = PrismBatch(kit, wires = matrixWires).also { it.terrain = terrain }
            4 -> capsules = CapsuleBatch(kit).also { it.terrain = terrain }
            5 -> {
                crystals = cube.run.core.gfx.CrystalBatch(kit).also { it.terrain = terrain }
                facetBatch = cube.run.core.gfx.FacetBatch(kit)
            }
            6 -> shards = ShardSystem(kit)
            7 -> { bubbles; LaunchTrace.mark("batches ready") }
        }
    }

    /** A direct run-start request can finish preparation at any point. GL thread only. */
    protected fun finishRendererStartup() {
        if (startupStep < 0) return
        while (startupStep <= 7) prepareRenderer(startupStep++)
        startupStep = -1
        prepareSceneResources()
        resumed = true
        LaunchTrace.mark("game ready")
    }

    // ----------------------------------------------------------------- frame

    override fun render() {
        runSceneWaits()
        if (sceneFrameDrawn && !sceneHidden()) {
            onSceneFrame?.invoke(); onSceneFrame = null
        }
        if (firstFrameDrawn && !firstFrameReported) {
            firstFrameReported = true
            LaunchTrace.mark("first frame swapped")
            onFirstFrame?.invoke(); onFirstFrame = null
            if (!hasLaunchOpening) Gdx.app.postRunnable { if (!disposed) bubbles }
        }
        if (startupStep >= 0) {
            // Native Canvas now owns the visible intro. Finish GL preparation
            // together instead of inserting extra frames between small batches.
            if (firstFrameDrawn) finishRendererStartup()
            tickOpening()
            Gdx.gl.glViewport(0, 0, sw, sh)
            Gdx.gl.glClearColor(bgBottom.r, bgBottom.g, bgBottom.b, 1f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
            cam.viewportWidth = sw.toFloat(); cam.viewportHeight = sh.toFloat(); cam.update()
            batch.begin(cam)
            renderWorld(batch, env)
            batch.end()
            markFirstFrame()
            return
        }
        perf.beginFrame()
        renderProbe?.invoke("sim")
        val raw = if (resumed) 0f else Gdx.graphics.rawDeltaTime
        resumed = false
        var dt = 0f
        val sim0 = System.nanoTime()
        frameStepper.advance(raw, paused()) { slice ->
            // Intentional effect slow motion is separate from renderer stalls.
            if (slowLeft > 0f) slowLeft = max(0f, slowLeft - slice)
            val target = if (slowLeft > 0f) slowScale else 1f
            timeScale += (target - timeScale) * min(1f, slice * (if (target < timeScale) 30f else 7f))
            val simDt = slice * timeScale
            // Keep long runs from accumulating Float rounding error. The public
            // float remains compatible with the renderers and test clock setup.
            if (time != preciseTime.toFloat()) preciseTime = time.toDouble()
            preciseTime += simDt.toDouble(); time = preciseTime.toFloat()
            tick(simDt)
            shards.update(simDt)
            dt += simDt
        }
        val simNanos = System.nanoTime() - sim0
        perf.addSim(simNanos)
        renderProbe?.invoke("clear")

        Gdx.gl.glViewport(0, 0, sw, sh)
        Gdx.gl.glClearColor(bgBottom.r, bgBottom.g, bgBottom.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)

        // Gradient sky.
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)
        shapes.projectionMatrix = uiMatrix.setToOrtho2D(0f, 0f, sw.toFloat(), sh.toFloat())
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.rect(0f, 0f, sw.toFloat(), sh.toFloat(), bgBottom, bgBottom, bgTop, bgTop)
        shapes.end()
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST)

        val shaken = shakeMag > 0.005f
        if (shaken) {
            camSave.set(cam.position)
            cam.position.add(
                (rnd.nextFloat() * 2f - 1f) * shakeMag,
                (rnd.nextFloat() * 2f - 1f) * shakeMag,
                (rnd.nextFloat() * 2f - 1f) * shakeMag,
            )
            shakeMag *= (1f - 6.5f * dt).coerceAtLeast(0f)
        }
        cam.viewportWidth = sw.toFloat()
        cam.viewportHeight = sh.toFloat()
        cam.update()
        val mirrored = mirrorX < 0.999f
        if (mirrored) {
            cam.combined.mulLeft(mirrorM.setToScaling(mirrorX, 1f, 1f))
            if (mirrorX < 0f) Gdx.gl.glFrontFace(GL20.GL_CW)
        }

        val draw0 = System.nanoTime()
        renderProbe?.invoke("backdrop")
        // Draw backdrop effects before the fading road can write depth. Otherwise almost-invisible
        // floor tiles cut holes in the shop rays until the last tile disappears at progress = 1.
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)
        Gdx.gl.glDepthMask(false)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        shapes.projectionMatrix = cam.combined
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        renderWorldBackdrop(shapes)
        shapes.end()
        Gdx.gl.glDepthMask(true)
        Gdx.gl.glDisable(GL20.GL_BLEND)
        matrixWires.begin()
        capsules.begin()
        crystals.begin()
        facetBatch.begin(cam)
        world.begin(cam)
        glass.begin(cam)
        fading.begin(cam)
        coins.begin(cam)
        renderProbe?.invoke("queue")
        renderWorldBatched()
        renderProbe?.invoke("boxes")
        world.render(cam)           // opaque pass: 1 draw call for every world box
        coins.render(cam)           // + 1 for every coin
        matrixWires.render(cam)
        capsules.render(cam)
        crystals.render(cam)
        renderProbe?.invoke("facets")
        facetBatch.render(cam)
        renderProbe?.invoke("fade")
        fading.render(cam)          // the far end of the world, coming into view over what lies behind it
        if (beneathGlass()) { batch.begin(cam); renderBeneathGlass(batch, env); batch.end() }
        glass.render(cam)           // after everything it may show through
        renderProbe?.invoke("shapes")
        // unlit blended shapes in the world (sunbursts): behind whatever the ModelBatch draws next
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST)
        Gdx.gl.glDepthMask(false)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        shapes.projectionMatrix = cam.combined
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        renderWorldShapes(shapes)
        shapes.end()
        Gdx.gl.glDepthMask(true)
        Gdx.gl.glDisable(GL20.GL_BLEND)
        renderProbe?.invoke("model")
        batch.begin(cam)
        renderWorld(batch, env)
        batch.end()
        renderBlended()
        shards.render(cam)          // own pass: 1 draw call for all live shards
        val drawNanos = System.nanoTime() - draw0
        perf.addDraw(drawNanos)
        lastFrameWorkNanos = simNanos + drawNanos
        renderProbe?.invoke("hud")

        if (shaken) cam.position.set(camSave)
        if (mirrored && mirrorX < 0f) Gdx.gl.glFrontFace(GL20.GL_CCW)

        if (invert > 0.004f) {
            Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)
            shapes.projectionMatrix = uiMatrix.setToOrtho2D(0f, 0f, sw.toFloat(), sh.toFloat())
            cube.run.core.gfx.Inversion.draw(shapes, sw.toFloat(), sh.toFloat(), invert)
        }
        // Flash overlay + screen-space HUD.
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)
        shapes.projectionMatrix = uiMatrix.setToOrtho2D(0f, 0f, sw.toFloat(), sh.toFloat())
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        if (calmWash > 0.004f) {
            mistLow.a = .2f * calmWash; mistHigh.a = .36f * calmWash
            shapes.rect(0f, 0f, sw.toFloat(), sh.toFloat(), mistLow, mistLow, mistHigh, mistHigh)
        }
        if (flashColor.a > 0.004f) {
            shapes.setColor(flashColor)
            shapes.rect(0f, 0f, sw.toFloat(), sh.toFloat())
            flashColor.a = (flashColor.a - 2.6f * dt).coerceAtLeast(0f)
        }
        renderHud(shapes, sw.toFloat(), sh.toFloat())
        perf.drawFps(shapes, sw.toFloat(), sh.toFloat())
        shapes.end()
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST)

        Gdx.gl30?.glInvalidateFramebuffer(GL20.GL_FRAMEBUFFER, 1, discardDepth)

        perf.endFrame(shards.count)
        renderProbe?.invoke("swap")
        sceneFrameDrawn = true
        if (!sceneHidden()) sceneFramesDrawn++ // waits count only frames that can be seen
        markFirstFrame()
    }

    private fun markFirstFrame() {
        if (!firstFrameDrawn) {
            firstFrameDrawn = true
            LaunchTrace.mark("first frame")
        }
    }

    override fun resume() {
        resumed = true; frameStepper.reset()
        if (::kit.isInitialized) kit.resetLightUniforms()
        if (::modelShaders.isInitialized) modelShaders.resetLightUniforms()
    }
    override fun resize(width: Int, height: Int) {
        if (::kit.isInitialized) kit.resetLightUniforms()
        if (::modelShaders.isInitialized) modelShaders.resetLightUniforms()
    }
    override fun pause() { resumed = true; frameStepper.reset() }

    // ----------------------------------------------------------------- juice

    fun shake(mag: Float = 0.4f) {
        shakeMag = max(shakeMag, mag)
    }

    fun flash(color: Color = Color.WHITE, alpha: Float = 0.3f) {
        flashColor.set(color.r, color.g, color.b, max(flashColor.a, alpha))
    }

    /** Hit-stop: run the simulation at [scale] for [seconds], then ease back to real time. */
    fun slowMo(scale: Float, seconds: Float) {
        slowScale = scale
        slowLeft = max(slowLeft, seconds)
    }

    /** Drop any hit-stop at once: a show that owns the clock must not play in slow motion. */
    fun releaseSlowMo() { slowLeft = 0f; timeScale = 1f }

    /** Cube-shard explosion at a world position. Allocation-free in steady state (pooled). */
    fun burst3d(at: Vector3, color: Color, n: Int = 14, speed: Float = 6f, size: Float = 0.16f, life: Float = 0.8f, gravity: Float = 14f, biasZ: Float = 0f) =
        shards.burst(at, color, n, speed, size, life, gravity * burstGravity, biasZ)

    /** Scales the pull on new bursts: in low gravity, sparks drift instead of falling. */
    var burstGravity = 1f

    private val rayM = Matrix4()
    private val rayC0 = Color()
    private val rayC1 = Color()

    /**
     * A fan of [n] rays in the plane facing the camera (z = [z]), centred on
     * ([x],[y]), turned [angleDeg], reaching [r] out and fading to nothing:
     * the hype pattern behind a showpiece. Call from [renderWorldShapes].
     */
    fun sunburst(shapes: ShapeRenderer, x: Float, y: Float, z: Float, r: Float, n: Int, angleDeg: Float, col: Color, alpha: Float, width: Float = 0.5f) {
        if (alpha <= 0.004f) return
        rayM.setToTranslation(x, y, z).rotate(Vector3.Z, angleDeg)
        shapes.transformMatrix = rayM
        rayC0.set(col.r, col.g, col.b, alpha)
        rayC1.set(col.r, col.g, col.b, 0f)
        val step = 6.2832f / n
        for (i in 0 until n) {
            val a0 = i * step
            val a1 = a0 + step * width
            shapes.triangle(0f, 0f, r * kotlin.math.cos(a0), r * kotlin.math.sin(a0), r * kotlin.math.cos(a1), r * kotlin.math.sin(a1), rayC0, rayC1, rayC1)
        }
        shapes.identity()
    }

    private val rayV = Vector3()

    /**
     * A [sunburst] centred exactly behind the world point ([tx],[ty],[tz])
     * as the camera sees it: the disc sits [depth] further along the
     * camera's line of sight through that point, so on screen its origin
     * and the point coincide whatever the phone's aspect.
     */
    fun sunburstBehind(shapes: ShapeRenderer, tx: Float, ty: Float, tz: Float, depth: Float, r: Float, n: Int, angleDeg: Float, col: Color, alpha: Float, width: Float = 0.5f) {
        rayV.set(tx, ty, tz).sub(cam.position)
        val d = rayV.len()
        rayV.scl((d + depth) / d).add(cam.position)
        sunburst(shapes, rayV.x, rayV.y, rayV.z, r, n, angleDeg, col, alpha, width)
    }

    /** Screen height in dp-independent terms: how far down the screen (0 = top, 1 = bottom) a height of [dp] from the top lands. */
    fun fractionForDp(dp: Float): Float = dp * Gdx.graphics.density / sh

    // ----------------------------------------------------------- world boxes

    /** Distance-haze target colour for [worldBox] fog (set per frame to match the sky). */
    val fogColor: Color get() = world.fogColor

    /** Keep the coin pass hazed like the boxes (call after setting [fogColor]). */
    fun syncFog() {
        coins.fogColor.set(world.fogColor)
        if (::glass.isInitialized) glass.fogColor.set(world.fogColor)
        if (::fading.isInitialized) fading.fogColor.set(world.fogColor)
    }

    /** Opacity of subsequently queued scenery; reset before drawing showcase effects. */
    fun setWorldOpacity(amount: Float) { world.opacity = amount; coins.opacity = amount }

    /** The opacity [setWorldOpacity] last set (faceted scenery fades with the boxes). */
    val worldOpacity: Float get() = world.opacity

    /** Ground height by z added to everything in the batched passes (null = flat). */
    fun setTerrain(f: TerrainHeight?) {
        terrain = f
        if (::world.isInitialized) world.terrain = f
        if (::fading.isInitialized) fading.terrain = f
        if (::coins.isInitialized) coins.terrain = f
        if (::capsules.isInitialized) capsules.terrain = f
        if (::crystals.isInitialized) crystals.terrain = f
    }

    fun setMatrixAmount(amount: Float) { matrixWires.amount = amount }

    fun worldCrystal(x: Float, y: Float, z: Float, scale: Float, yaw: Float, color: Color, fog: Float = 0f) =
        crystals.crystal(x, y, z, scale, yaw, color, fog, fogColor)

    fun worldGem(x: Float, y: Float, z: Float, scale: Float, yaw: Float, color: Color, fog: Float = 0f) =
        crystals.gem(x, y, z, scale, yaw, color, fog, fogColor)

    fun worldCoal(x: Float, y: Float, z: Float, scale: Float, yaw: Float, variant: Int, color: Color, fog: Float = 0f) =
        crystals.coal(x, y, z, scale, yaw, variant, color, fog, fogColor)

    fun worldPill(x: Float, y: Float, z: Float, scale: Float, yaw: Float, fog: Float) {
        capsules.pill(x, y, z, scale, yaw, fog, fogColor)
    }

    /** Queue one coin (an octagonal prism) for the batched coin pass. */
    fun worldCoin(x: Float, y: Float, z: Float, r: Float, t: Float, yawDeg: Float, col: Color, fog: Float = 0f) =
        coins.coin(x, y, z, r, t, yawDeg, col, fog)

    /**
     * Queue one axis-aligned box (centre position, full sizes) for the batched world pass.
     * [alpha] < 1 fades it in (see [cube.run.game.world.Fog.appear]): it goes to the layered pass.
     */
    fun worldBox(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, col: Color, fog: Float = 0f, alpha: Float = 1f) {
        if (alpha >= OPAQUE) world.box(x, y, z, sx, sy, sz, col, fog)
        else if (alpha > CLEAR) { fading.opacity = alpha * world.opacity; fading.box(x, y, z, sx, sy, sz, col, fog) }
    }

    /** Continuous road/land pieces: both ends follow the terrain, joining adjacent tiles. */
    fun worldGround(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, col: Color, fog: Float = 0f, alpha: Float = 1f) {
        if (alpha >= OPAQUE) world.box(x, y, z, sx, sy, sz, col, fog, followTerrain = true)
        else if (alpha > CLEAR) { fading.opacity = alpha * world.opacity; fading.box(x, y, z, sx, sy, sz, col, fog, followTerrain = true) }
    }

    /** A see-through road piece: like [worldGround], [alpha] opaque, drawn over whatever lies beneath it. */
    fun glassGround(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, col: Color, fog: Float, alpha: Float) {
        glass.opacity = alpha * world.opacity
        glass.box(x, y, z, sx, sy, sz, col, fog, followTerrain = true)
    }

    /** Like [worldBox] but spun [yawDeg] about its vertical axis (coins, pickups). */
    fun worldBoxSpin(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, yawDeg: Float, col: Color, fog: Float = 0f, alpha: Float = 1f) {
        if (alpha >= OPAQUE) world.boxSpin(x, y, z, sx, sy, sz, yawDeg, col, fog)
        else if (alpha > CLEAR) { fading.opacity = alpha * world.opacity; fading.boxSpin(x, y, z, sx, sy, sz, yawDeg, col, fog) }
    }

    // ----------------------------------------------------------- model utils

    private val attrs = (Usage.Position or Usage.Normal).toLong()

    fun mat(color: Color): Material = Material(ColorAttribute.createDiffuse(color))

    fun box(w: Float, h: Float, d: Float, color: Color): Model =
        mb.createBox(w, h, d, mat(color), attrs).also { owned.add(it) }

    fun sphere(diameter: Float, color: Color, div: Int = 20): Model =
        mb.createSphere(diameter, diameter, diameter, div, div, mat(color), attrs).also { owned.add(it) }

    fun cylinder(diameter: Float, height: Float, color: Color, div: Int = 24): Model =
        mb.createCylinder(diameter, height, diameter, div, mat(color), attrs).also { owned.add(it) }

    fun cone(diameter: Float, height: Float, color: Color, div: Int = 16): Model =
        mb.createCone(diameter, height, diameter, div, mat(color), attrs).also { owned.add(it) }

    /** Bright HSV color helper; hue in degrees. Allocates — use [hsvInto] on hot paths. */
    fun gdxHsv(h: Float, s: Float = 0.75f, v: Float = 1f): Color = hsvInto(Color(), h, s, v)

    override fun dispose() {
        disposed = true
        onFirstFrame = null
        onSceneFrame = null
        synchronized(sceneWaits) { sceneWaits.clear(); sceneWaiting = false }
        if (::batch.isInitialized) batch.dispose()
        if (::shapes.isInitialized) shapes.dispose()
        shapeShader?.dispose() // a shader handed to ShapeRenderer stays ours to dispose
        if (::shards.isInitialized) shards.dispose()
        if (::world.isInitialized) world.dispose()
        if (::glass.isInitialized) glass.dispose()
        if (::fading.isInitialized) fading.dispose()
        if (::coins.isInitialized) coins.dispose()
        if (::matrixWires.isInitialized) matrixWires.dispose()
        if (::capsules.isInitialized) capsules.dispose()
        if (::crystals.isInitialized) crystals.dispose()
        if (::facetBatch.isInitialized) facetBatch.dispose()
        bubbleRenderer?.dispose()
        if (::kit.isInitialized) kit.dispose()
        owned.forEach { it.dispose() }
        owned.clear()
    }
}

/** Allocation-free HSV write into an existing [Color]; returns it for chaining. Hue in degrees. */
fun hsvInto(c: Color, h: Float, s: Float, v: Float): Color {
    val hh = (((h % 360f) + 360f) % 360f) / 60f
    val i = hh.toInt()
    val f = hh - i
    val p = v * (1f - s); val q = v * (1f - f * s); val t = v * (1f - (1f - f) * s)
    when (i % 6) {
        0 -> c.set(v, t, p, 1f); 1 -> c.set(q, v, p, 1f); 2 -> c.set(p, v, t, 1f)
        3 -> c.set(p, q, v, 1f); 4 -> c.set(t, p, v, 1f); else -> c.set(v, p, q, 1f)
    }
    return c
}
