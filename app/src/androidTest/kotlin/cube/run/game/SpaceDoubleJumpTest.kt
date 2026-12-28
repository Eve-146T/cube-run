package cube.run.game

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.badlogic.gdx.Gdx
import cube.run.GameActivity
import cube.run.bot.value
import cube.run.core.Stage
import cube.run.data.*
import cube.run.ui.Hud
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

/** Outer Space lends an air jump only down in a rift: above the road a second swipe does nothing. */
class SpaceDoubleJumpTest {
    @Test fun spaceGrantsTheAirJumpOnlyInARift() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<GameActivity>(Intent(context, GameActivity::class.java)
            .putExtra(Hud.EXTRA_AUTOSTART, false)).use { scenario ->
            scenario.onActivity { it.setShowWhenLocked(true); it.setTurnScreenOn(true) }
            val done = CountDownLatch(1); var failure: Throwable? = null
            Gdx.app.postRunnable {
                val oldCube = Progress.skin; val oldBubble = Progress.bubbleSkin
                val sound = Settings.soundEnabled; val haptics = Settings.hapticsEnabled
                val game = Gdx.app.applicationListener as CubeRun
                val p: Player = value(game, "player")
                try {
                    Settings.setSoundEnabled(false); Settings.setHapticsEnabled(false)
                    Progress.equip(Wardrobe.CUBE, 0); Progress.equip(Wardrobe.BUBBLE, 0)
                    game.finishOpening(); Stage.paused = false; game.onTap(.5f, .5f)
                    game.javaClass.getDeclaredField("runSkin").apply { isAccessible = true }.set(game, Skins.get(0))
                    game.javaClass.getDeclaredField("runBubble").apply { isAccessible = true }.set(game, BubbleSkins.get(0))
                    val b: Bubble = value(game, "bubble"); b.reset()
                    game.javaClass.getDeclaredField("bonus").apply { isAccessible = true }.setInt(game, Bonus.SPACE)
                    val refresh = CubeRun::class.java.getDeclaredMethod("refreshJumpAbility").apply { isAccessible = true }
                    p.lowGravity = true
                    fun step(n: Int) = repeat(n) { refresh.invoke(game); p.update(1 / 60f, 0f, 1f, 200f, false, 0f) }

                    // On the road: jump, rise a little, swipe up again. Nothing grants a second jump.
                    p.forceGround(0f); refresh.invoke(game); p.jump(); step(12)
                    assertTrue(p.air); assertTrue(p.py > p.ground)
                    val rising = p.verticalVelocity
                    assertFalse("No air jump above the road in space", p.canAirJump)
                    p.jump(); step(1)
                    assertTrue("A second swipe above the road must not relaunch", p.verticalVelocity < rising)

                    // Down in a rift the same unspent jump climbs back out.
                    p.forceGround(0f); p.jump(); step(1)
                    Player::class.java.getDeclaredField("py").apply { isAccessible = true }.setFloat(p, p.ground - .3f)
                    refresh.invoke(game)
                    assertTrue("Space lends an air jump in a rift", p.canAirJump)
                    p.jump()
                    assertTrue(p.verticalVelocity > 0f)
                    assertFalse("Only one", p.canAirJump)
                } catch (t: Throwable) { failure = t }
                finally {
                    p.lowGravity = false
                    Progress.equip(Wardrobe.CUBE, oldCube); Progress.equip(Wardrobe.BUBBLE, oldBubble)
                    Settings.setSoundEnabled(sound); Settings.setHapticsEnabled(haptics)
                    done.countDown()
                }
            }
            assertTrue(done.await(25, TimeUnit.SECONDS)); failure?.let { throw it }
        }
    }
}
