package cube.run.game.stage

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import cube.run.core.Gdx3DGame
import cube.run.core.Haptics
import cube.run.ui.ScreenShake
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.core.hsvInto
import cube.run.data.Wardrobe
import cube.run.game.Bubble
import cube.run.game.Player
import cube.run.game.RunCamera
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The stage the wardrobe, the shop and the results use: the cube floating
 * in a deep, world-tinted sky with a ring of sparkles, and — on the results
 * and in the shop — a sunburst spinning behind it, centred on it. Nothing
 * snaps: the wardrobe's categories morph into each other (the bubble
 * inflates around the cube, the cube glides out onto its trail loop and
 * back), every item switch is a spin-flip with a pop, and purchases play
 * their [Demos] on the cube. A mystery box bought in the shop opens beside
 * the cube ([ShopGift]).
 */
class Showcase(private val game: Gdx3DGame, private val player: Player, private val bubble: Bubble) {

    var active = false
        private set
    var shop = false
        private set
    private var shopMix = 0f
    val menuVisibility: Float get() = 1f - shopMix
    private var shopSpin = 0f
    private var rayAngle = 0f
    private var playYaw = 0f
    private var playVelocity = 0f
    private var playLift = 0f
    private var playLiftVelocity = 0f
    /** Tapped clean off the top of the screen: when it comes back down, it lands with a boom. */
    private var launched = false
    /** How high the cube got since it last stood on the strip: the slam's size. */
    private var peak = 0f
    private var whistled = false
    /** 1 → 0 after the slam: the field of view punches out and settles. */
    private var slam = 0f
    private val slamCol = Color()
    private val menuCameraPosition = Vector3()
    private val menuCameraDirection = Vector3()
    private val menuCameraUp = Vector3()
    private var menuFov = 60f

    private val skyTopSave = Color()
    private val skyBottomSave = Color()
    /** The stage's own sky (the game blends back out of it after [exit]). */
    val stageTop = Color()
    val stageBottom = Color()
    private val gold = Color()
    private val spark = Color()
    private val rayCol = Color()
    private val tmp = Vector3()
    private val tmpCol = Color()
    private val demos = Demos(game, player, bubble)
    private val void = VoidShow(game, player)
    private val gift = ShopGift(game)
    private val rayAt = Vector3()
    private var enterT = 0f
    private var trailMix = 0f      // eased 0..1: the cube is out on its trail loop
    private var bubbleMix = 0f     // eased 0..1: the wardrobe bubble is inflated
    private var kickV = 0f         // spin-flip velocity on an item switch (deg/s)
    private var kickA = 0f         // accumulated extra yaw
    private var turn = 0f          // the wardrobe's slow turn, integrated so easing its speed never whips it round
    private var pop = 0f           // 1 → 0: the switch pop (scale + a burst of rays)
    private var wide = 0f          // eased camera pull-back for the loop

    private fun cat(): Int = if (Stage.mode == Stage.SKINS) Stage.previewCat else Wardrobe.CUBE

    /** [tint] is the world's hue: the backdrop stays a deep version of where you were. */
    fun enter(bgTop: Color, bgBottom: Color, tint: Float) {
        active = true
        shop = Stage.mode == Stage.SHOP
        if (shop) {
            menuCameraPosition.set(game.cam.position)
            menuCameraDirection.set(game.cam.direction)
            menuCameraUp.set(game.cam.up)
            menuFov = game.cam.fieldOfView
            player.saveMenuPose()
        }
        enterT = 0f
        shopSpin = 0f
        rayAngle = game.time * 14f
        playYaw = 0f; playVelocity = 0f; playLift = 0f; playLiftVelocity = 0f
        launched = false; whistled = false; slam = 0f; peak = 0f
        trailMix = 0f; bubbleMix = 0f; kickV = 0f; kickA = 0f; turn = 0f; pop = 0f; wide = 0f
        demos.reset()
        gift.reset()
        skyTopSave.set(bgTop); skyBottomSave.set(bgBottom)
        if (shop) {
            // The shop's own candy sky, whatever world you came from: grape, the opposite of the
            // butter sheet under it, deepening downwards, with butter rays and sparkles.
            hsvInto(stageTop, SHOP_HUE, 0.62f, 0.80f)
            hsvInto(stageBottom, SHOP_HUE + 6f, 0.80f, 0.46f)
            hsvInto(spark, 46f, 0.45f, 1f)
        } else {
            hsvInto(stageTop, tint - 20f, 0.65f, 0.42f)
            hsvInto(stageBottom, tint + 20f, 0.75f, 0.10f)
            hsvInto(spark, tint + 180f, 0.5f, 1f)
        }
        hsvInto(gold, 46f, 0.8f, 1f)
    }

    /** Ease the sky from where the run was into the stage's deep tint. */
    fun tintSky(bgTop: Color, bgBottom: Color) {
        val k = if (shop) shopMix else min(1f, enterT * 2.8f)
        bgTop.set(skyTopSave).lerp(stageTop, k)
        bgBottom.set(skyBottomSave).lerp(stageBottom, k)
        void.tintSky(bgTop, bgBottom)
    }

    fun exit(bgTop: Color, bgBottom: Color) {
        active = false
        void.cancel()
        gift.reset()
        if (shop) player.restoreMenuPose(game.time)
        bgTop.set(skyTopSave); bgBottom.set(skyBottomSave)
    }

    fun update(dt: Float, time: Float, baseHue: Float) {
        if (shop) {
            // Integrate a positive velocity analytically: a brisk turn easing to 45 degrees/second.
            val before = kotlin.math.exp(-enterT / 0.14f)
            val after = kotlin.math.exp(-(enterT + dt) / 0.14f)
            shopSpin += 45f * dt + 600f * 0.14f * (before - after)
        }
        enterT += dt
        shopMix = Stage.shopProgress
        if (shop) {
            val gesture = Stage.shopPlayRequests.getAndSet(0)
            if (gesture != 0 && shopMix == 1f && !demos.running && !gift.active) {
                when (gesture) {
                    Stage.SHOP_LEFT -> playVelocity = -1000f
                    Stage.SHOP_RIGHT -> playVelocity = 1000f
                    else -> {
                        playLiftVelocity = when (gesture) { Stage.SHOP_UP -> 3.8f; Stage.SHOP_DOWN -> 1.8f; else -> 2.8f }
                        playVelocity = 240f
                    }
                }
                SoundFx.play("pop", rate = if (gesture == Stage.SHOP_TAP) 1.4f else 1.7f, vol = 0.35f)
                Haptics.tick()
                game.burst3d(tmp.set(player.px, player.py, 0f), player.trailCol(), n = 8, speed = 2.6f, size = 0.07f, life = 0.4f)
            }
            val drag = if (shopMix < 1f) 14f else 4.5f
            val keep = kotlin.math.exp(-drag * dt)
            playYaw += playVelocity * (1f - keep) / drag
            playVelocity *= keep
            val wasUp = playLift > 0f
            playLift = max(0f, playLift + playLiftVelocity * dt - 7f * dt * dt)
            // A launched cube comes back like a shell, not a feather: it falls hard once it has turned.
            val pull = if (launched && playLiftVelocity < 0f) 46f else 14f
            playLiftVelocity = if (playLift > 0f) playLiftVelocity - pull * dt else 0f
            // Each tap restarts the hop, so only quick, steady tapping climbs this far: the whole cube above the top edge.
            if (!launched && playLift > LAUNCH_MIN && offScreen()) launched = true
            peak = if (playLift > 0f) max(peak, playLift) else 0f
            if (launched && !whistled && playLiftVelocity < 0f) { whistled = true; SoundFx.play("fall", rate = 1.7f, vol = 0.8f) } // here it comes
            if (wasUp && playLift == 0f && launched) {
                launched = false; whistled = false
                if (shopMix == 1f) slamDown(peak)
                peak = 0f
            }
        }
        slam = max(0f, slam - dt * 3f)
        val c = cat()
        trailMix += ((if (c == Wardrobe.TRAIL) 1f else 0f) - trailMix) * min(1f, dt * 3.2f)
        bubbleMix += ((if (c == Wardrobe.BUBBLE) 1f else 0f) - bubbleMix) * min(1f, dt * 4.5f)
        wide += ((if (c == Wardrobe.TRAIL) 1f else 0f) - wide) * min(1f, dt * 3f)
        if (Stage.previewKicks.getAndSet(0) > 0) { // a new item: spin-flip, pop, shards in its colour
            kickV = 1100f; pop = 1f
            SoundFx.play("pop", rate = 1.25f, vol = 0.8f); Haptics.click()
            game.burst3d(tmp.set(player.px, player.py, 0.3f), player.trailCol(), n = 18, speed = 4.5f, size = 0.11f, life = 0.55f)
        }
        if (Stage.previewBuys.getAndSet(0) > 0) { // bought: a double flip, gold rays, a shower of gold and its own colour
            kickV = 2000f; pop = 1.6f
            SoundFx.play("success", rate = 1.2f); SoundFx.play("boom", rate = 1.8f, vol = 0.3f); Haptics.success()
            game.flash(gold, 0.25f)
            game.burst3d(tmp.set(player.px, player.py, 0.3f), gold, n = 30, speed = 7f, size = 0.13f, life = 0.9f)
            game.burst3d(tmp, player.trailCol(), n = 20, speed = 5f, size = 0.12f, life = 0.7f)
            game.burst3d(tmp, Color.WHITE, n = 12, speed = 10f, size = 0.08f, life = 0.45f)
        }
        val kickStep = min(dt, kickV / 2400f)
        kickA += kickV * kickStep - 1200f * kickStep * kickStep
        kickV = max(0f, kickV - 2400f * dt)
        pop = max(0f, pop - dt * 2.6f)
        // where the cube is: the centre, or out on the loop (eased between)
        val lx = 0.9f * sin(time * 1.4f)
        val ly = 1.0f + 0.35f * sin(time * 2.8f)
        if (shop) {
            if (Stage.demoRequests.get() > 0) gift.finish() // the next purchase plays on a cube back in the middle
            gift.update(dt, time)
            if (gift.landed) playLiftVelocity = 2.2f // the box thumps down beside it: a little hop
            if (gift.burst) { playLiftVelocity = 3.4f; playVelocity = -900f } // it bursts: a jump and a spin round to see
            if (gift.caught) { // the prize lands in the cube: it flips to catch it
                kickV = 1100f; pop = 1f
                game.burst3d(tmp.set(player.px, player.py, 0.3f), gift.rayColor, n = 14, speed = 3.5f, size = 0.09f, life = 0.5f)
            }
        }
        val x = lx * trailMix + (if (shop) gift.cubeShift else 0f)
        val y = 1.0f + (ly - 1.0f) * trailMix + demos.lift + playLift
        val spin = 45f + 115f * trailMix
        turn = (turn + spin * dt) % 360f
        kickA %= 360f
        val scale = 1f + 0.22f * sin(min(1f, pop) * 3.14159f)
        player.showcase(time, baseHue, x, y, if (shop) 0f else turn, extraYaw = if (shop) 0f else kickA, scale = scale)
        if (shop) player.blendFromMenu(shopMix, shopSpin + kickA + playYaw, time)
        if (trailMix > 0.08f) player.emitTrail(dt, time, x - 0.3f * cos(time * 1.4f), y, 0.3f, boost = 1.6f * trailMix, scale = 2.4f)
        demos.update(dt, time, player.px, player.py)
        if (demos.cheer) { playLiftVelocity = 3.2f; playVelocity = 800f } // the cube cheers: a hop and a spin
        if (shop && shopMix == 1f && cube.run.data.Progress.voidAvailable) void.prewarm()
        // The void takes its offering on the shop stage (see VoidShow).
        if (Stage.voidRequests.getAndSet(0) > 0 && shop && !void.active) {
            demos.reset()
            gift.finish()
            void.start(player.px, player.py)
        }
        void.update(dt)
        // The shop's rays turn at their own pace; the void only whips them round as it sucks them in.
        rayAngle += dt * (14f + (if (void.active) void.raySpin else 0f))
        if (void.active) void.posePlayer(time, baseHue)
    }

    /** Whether the cube is above the top edge of the screen (last frame's camera). */
    private fun offScreen(): Boolean {
        game.cam.project(tmp.set(player.px, player.py - 0.6f, 0f))
        return tmp.y > game.sh
    }

    /**
     * What goes up: the cube comes back from above the screen and slams into the showroom.
     * A boom, a flash, its colour and gold blown out in chunks, a field-of-view punch and a
     * moment of slow motion, then it bounces up dazed, spinning, and carries on.
     */
    private fun slamDown(height: Float) {
        // Just over the top edge is a thump; the higher it was thrown, the bigger the blast.
        val k = ((height - LAUNCH_LIFT) / (BIG_SLAM_LIFT - LAUNCH_LIFT)).coerceIn(0f, 1f)
        SoundFx.play("boom", rate = 0.95f - 0.2f * k, vol = 0.55f + 0.45f * k); SoundFx.play("boom", rate = 1.3f, vol = 0.3f + 0.4f * k)
        SoundFx.play("pop", rate = 0.5f, vol = 0.8f)
        Haptics.blast(k)
        ScreenShake.kick((3f + 11f * k) * com.badlogic.gdx.Gdx.graphics.density, (260 + 280 * k).toLong())
        game.flash(hsvInto(slamCol, 36f, 0.55f, 1f), 0.25f + 0.45f * k)
        game.shake(0.12f + 0.33f * k)
        if (k > 0.3f) game.slowMo(0.04f, 0.02f + 0.05f * k) // a big one freezes a split second, then everything flies
        tmp.set(player.px, player.py - 0.3f, 0f)
        val n = 0.3f + 0.7f * k
        game.burst3d(tmp, player.trailCol(), n = (36 * n).toInt(), speed = 6f + 5f * k, size = 0.22f, life = 1.2f)
        game.burst3d(tmp, gold, n = (26 * n).toInt(), speed = 5f + 4f * k, size = 0.14f, life = 1f)
        game.burst3d(tmp, hsvInto(slamCol, 18f, 0.9f, 1f), n = (20 * n).toInt(), speed = 4f + 3f * k, size = 0.17f, life = 0.8f)
        game.burst3d(tmp, Color.WHITE, n = (18 * n).toInt(), speed = 8f + 6f * k, size = 0.09f, life = 0.5f)
        for (i in 0 until 10) { // a ring of dust rolling out along the floor
            val a = i * 0.628f
            game.burst3d(tmp.set(player.px + 0.7f * cos(a), player.py - 0.5f, 0.7f * sin(a)), spark, n = 1 + (2 * k).toInt(), speed = 3f + 2f * k, size = 0.12f, life = 0.6f, gravity = 2f)
        }
        slam = 0.35f + 0.65f * k; pop = 0.8f + 0.8f * k
        playLiftVelocity = 2.4f + 1.8f * k; playVelocity = 700f + 800f * k // up it bounces, spinning, dazed
        cube.run.data.Progress.bestMetric("what_goes_up", 1)
    }

    fun dispose() = void.dispose()

    fun aim(rig: RunCamera) {
        when (Stage.mode) {
            Stage.RESULT -> rig.results(Stage.focusFraction.takeUnless { it.isNaN() }
                ?: game.fractionForDp(36f + 120f))                               // the results column starts below this
            Stage.SHOP -> rig.shop(game.fractionForDp(36f + 60f + 75f))         // the middle of the showroom strip
            else -> {
                // A short pane's gap is shallow: pull back for the bubble as the loop does for trails,
                // and further when the gap is too shallow for the cube (a third of a phone).
                val focus = Stage.focusFraction
                val span = Stage.focusSpan
                val fit = if (span > 0f) max(0f, (2.1f / span - 7f) / 2.8f) else 0f
                if (focus.isNaN()) rig.wardrobe(wide) else rig.wardrobe(wide + 0.8f * bubbleMix + fit, focus)
            }
        }
        if (shop) {
            // Interpolate from the captured menu shot, never from last frame's already-blended camera.
            game.cam.position.lerp(menuCameraPosition, 1f - shopMix)
            game.cam.direction.lerp(menuCameraDirection, 1f - shopMix).nor()
            game.cam.up.lerp(menuCameraUp, 1f - shopMix).nor()
            game.cam.fieldOfView += (menuFov - game.cam.fieldOfView) * (1f - shopMix)
            game.cam.fieldOfView += slam * slam * 14f // the slam punches the shot wide
            void.aimCamera(game.cam)
        }
    }

    /** The ring of sparkles around the cube, plus whatever demo is running. */
    fun render(time: Float) {
        val t = if (shop) shopMix else min(1f, enterT * 1.5f)
        for (i in 0 until 8) {
            val a = time * 0.9f + i * 0.785f
            val r = (2.1f + 0.25f * sin(time * 2f + i)) * t
            val y = player.py + 0.5f * sin(time * 1.6f + i * 1.3f)
            val s = (0.07f + 0.05f * (0.5f + 0.5f * sin(time * 5f + i * 2f))) * (if (shop) shopMix else 1f) *
                (if (void.active) 1f - void.depth else 1f) // the void's stars take their place
            game.worldBoxSpin(player.px + cos(a) * r, y, sin(a) * r, s, s, s, time * 120f + i * 45f, spark)
        }
        demos.render(time)
        if (shop) gift.render(time, player.px, player.py)
        if (void.active) void.render(time)
    }

    /** The sunburst behind the cube: the results' hype pattern, a soft one in the shop, a flash on a wardrobe switch. */
    fun renderShapes(shapes: ShapeRenderer, time: Float) {
        val grow = min(1f, enterT * 1.4f)
        val g = if (shop) shopMix else 1f - (1f - grow) * (1f - grow)
        when (Stage.mode) {
            Stage.RESULT -> { // one sunburst, centred on the cube as seen on screen
                hsvInto(rayCol, Stage.resultHue, 0.85f, 1f) // saturated and bright: washed out, warm hues went brown
                game.sunburstBehind(shapes, player.px, player.py, 0f, 3f, 12f * g, 14, time * 18f, rayCol, (if (Stage.resultRecord) 0.5f else 0.36f) * g, 0.5f)
            }
            Stage.SHOP -> {
                // While the void plays, the shop's rays are the first thing it swallows.
                val kept = if (void.active) void.raysKept else 1f
                hsvInto(tmpCol, 46f, 0.38f, 1f)
                gift.rays(player.px, player.py, tmpCol, rayAt, rayCol) // a gift's prize takes the rays for a moment
                if (kept > 0.01f) game.sunburstBehind(shapes, rayAt.x, rayAt.y, 0f, 3f, 10f * g * kept, 10, rayAngle, rayCol, 0.4f * g * kept, 0.5f)
                if (void.active) void.renderShapes(shapes, time)
            }
            else -> if (pop > 0.01f) {
                val p = min(1f, pop)
                game.sunburst(shapes, player.px, player.py, -2.5f, 3f + 8f * (1f - p), 12, time * 60f, if (pop > 1f) gold else Color.WHITE, p * p * 0.55f, 0.4f)
            }
        }
    }

    fun renderBlended(cam: PerspectiveCamera, time: Float) {
        if (bubbleMix > 0.01f) bubble.showcase(cam, time, player.px, player.py, inflate = bubbleMix)
        demos.renderBlended(cam, time)
        if (shop) gift.renderBlended(cam, time, player.px, player.py)
        if (void.active) void.renderBlended(cam, time)
    }

    private companion object {
        /** The shop showroom's grape. */
        const val SHOP_HUE = 262f
        /** Never launched below this lift, whatever the screen. */
        const val LAUNCH_MIN = 1.5f
        /** About where a 20:9 phone loses the cube over its top edge: the smallest slam. */
        const val LAUNCH_LIFT = 2.3f
        /** A throw this high or higher gets the full blast. */
        const val BIG_SLAM_LIFT = 8f
    }
}
