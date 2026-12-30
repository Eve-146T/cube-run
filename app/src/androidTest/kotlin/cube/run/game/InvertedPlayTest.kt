package cube.run.game

import androidx.test.ext.junit.runners.AndroidJUnit4
import cube.run.bot.field
import cube.run.core.gfx.TouchInput
import cube.run.data.Bonus
import cube.run.data.Progress
import cube.run.game.inverted.InvertedSections
import cube.run.game.inverted.InvertedWorld
import cube.run.game.track.Coin
import cube.run.game.track.Row
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** The Inverted world in a live run: a headstand turns the view and the swipes, counts its coins, and the exit sets it right. */
@RunWith(AndroidJUnit4::class)
class InvertedPlayTest {

    private fun RunControls.enterInverted(): InvertedWorld {
        field(CubeRun::class.java, "bonus").setInt(game, Bonus.INVERTED)
        return read<InvertedWorld>("inverted").also { it.enter(instant = true) }
    }

    @Test fun headstandCoinsCountAndTheExitRights() = playingRun { run ->
        val inv = run.enterInverted()
        val coins = (0 until 5).map { Row(-8f - it * 2f, ArrayList()).apply { this.coins = arrayListOf(Coin(0f, 0.5f, 0f)) } }
        run.rows(listOf(Row(-2f, ArrayList()).apply { twist = InvertedSections.FLIP }) + coins +
            Row(-90f, ArrayList()).apply { portal = Bonus.INVERTED; portalExit = true })
        run.frames(40)
        assertTrue("upside down", inv.flipped)
        run.frames(40)
        assertTrue("coins counted upside down: ${inv.coinsFlipped}", inv.coinsFlipped >= 4)
        assertEquals(inv.coinsFlipped, Progress.metric("head_over_heels"))
        assertTrue("the camera has rolled over", inv.roll > 170f)
        run.frames(200)
        assertFalse("the exit sets it right", inv.flipped || inv.inside)
        run.frames(120)
        assertTrue("the roll eases back", inv.roll < 1f)
        assertTrue("the colours come back", inv.screenInvert < 0.01f)
    }

    /** Upside down, a swipe to the right on screen moves the cube to the road's left, and a swipe down jumps. */
    @Test fun swipesFollowTheTurnedScreen() = playingRun { run ->
        val inv = run.enterInverted()
        run.rows(listOf(Row(-2f, ArrayList()).apply { twist = InvertedSections.FLIP }))
        run.frames(90)
        val player: Player = run.read("player")
        val lane = player.lane
        run.game.onSwipe(TouchInput.RIGHT); run.frames(20)
        assertEquals("right on screen is left on the road", lane - 1, player.lane)
        run.game.onSwipe(TouchInput.DOWN); run.frames(4)
        assertTrue("down on screen jumps away from the road", player.air)
        assertTrue(inv.flipped)
    }

    /** The looking glass folds the picture over: −1 once it has turned, 1 again after its closing gate. */
    @Test fun lookingGlassFoldsAndUnfolds() = playingRun { run ->
        val inv = run.enterInverted()
        run.rows(listOf(Row(-2f, ArrayList()).apply { twist = InvertedSections.MIRROR },
            Row(-60f, ArrayList()).apply { twist = InvertedSections.UNMIRROR }))
        run.frames(90)
        assertTrue(inv.mirrored)
        assertEquals(-1f, inv.mirrorX, 0.01f)
        assertEquals(-1f, run.game.mirrorX, 0.01f)
        run.frames(200)
        assertFalse(inv.mirrored)
        assertEquals(1f, run.game.mirrorX, 0.01f)
    }
}
