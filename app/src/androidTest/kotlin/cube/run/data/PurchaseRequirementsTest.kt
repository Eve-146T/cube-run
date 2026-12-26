package cube.run.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Wardrobe items that ask for more than coins. */
class PurchaseRequirementsTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private lateinit var scores: SharedPreferences
    private lateinit var saved: Map<String, *>
    private lateinit var savedScores: Map<String, *>

    @Before fun prepare() {
        prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
        scores = context.getSharedPreferences("scores", Context.MODE_PRIVATE)
        saved = prefs.all; savedScores = scores.all
        Settings.setDevMode(false)
        scores.edit().clear().commit()
        prefs.edit().clear().putInt("coins", 1_000_000).commit()
        Progress.init(context)
    }

    @After fun restore() {
        restore(prefs, saved); restore(scores, savedScores)
        Progress.init(context)
    }

    private fun restore(store: SharedPreferences, values: Map<String, *>) {
        val edit = store.edit().clear()
        for ((key, value) in values) when (value) {
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is Float -> edit.putFloat(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is String -> edit.putString(key, value)
        }
        edit.commit()
    }

    @Test fun theGatedItemsAndWhatTheyAskFor() {
        val gambler = Requirements.of(Wardrobe.CUBE, Skins.GAMBLER_ID) as Requirement.Earned
        assertEquals("greed", gambler.id)
        assertEquals("icarus", (Requirements.of(Wardrobe.CUBE, Skins.SUNSET_ID) as Requirement.Earned).id)
        assertEquals(2_000, (Requirements.of(Wardrobe.CUBE, Skins.MINT_ID) as Requirement.BestScore).score)
        assertEquals(3_000, (Requirements.of(Wardrobe.BUBBLE, BubbleSkins.NEON_ID) as Requirement.BestScore).score)
        assertEquals(1_500, (Requirements.of(Wardrobe.TRAIL, Trails.PIXIE_ID) as Requirement.BestScore).score)
        assertNull(Requirements.of(Wardrobe.CUBE, Skins.TOXIC_ID))
        assertNull("Ids are per category", Requirements.of(Wardrobe.BUBBLE, Skins.GAMBLER_ID))
        // Every achievement a requirement names exists, so nothing is gated forever.
        for (cat in Wardrobe.cats) for (id in 0 until Wardrobe.count(cat)) {
            val r = Requirements.of(cat, id) as? Requirement.Earned ?: continue
            assertNotNull(r.id, r.definition)
        }
    }

    @Test fun aBestScoreRequirementBlocksBuyingUntilTheScoreIsReached() {
        assertNotNull(Requirements.blocking(Wardrobe.CUBE, Skins.MINT_ID))
        val bank = Progress.coins
        assertFalse(Progress.buy(Wardrobe.CUBE, Skins.MINT_ID))
        assertFalse(Progress.owns(Wardrobe.CUBE, Skins.MINT_ID)); assertEquals(bank, Progress.coins)
        Progress.recordRunProgress(1_999, 0)
        assertFalse("One point short", Progress.buy(Wardrobe.CUBE, Skins.MINT_ID))
        Progress.recordRunProgress(2_000, 0)
        assertNull(Requirements.blocking(Wardrobe.CUBE, Skins.MINT_ID))
        assertTrue(Progress.buy(Wardrobe.CUBE, Skins.MINT_ID))
        assertEquals(bank - Skins.get(Skins.MINT_ID).price, Progress.coins)
    }

    @Test fun theSavedHighScoreCountsToo() {
        scores.edit().putInt("best_cuberun", 3_000).commit(); Progress.init(context)
        assertTrue(Progress.buy(Wardrobe.BUBBLE, BubbleSkins.NEON_ID))
    }

    @Test fun anAchievementRequirementOpensWhenItIsEarnedEvenBeforeTheTrophyRoomIsBought() {
        assertFalse(Progress.achievementsUnlocked)
        assertFalse(Progress.buy(Wardrobe.CUBE, Skins.GAMBLER_ID))
        Progress.bestMetric("greed", 1)
        assertNull(Requirements.blocking(Wardrobe.CUBE, Skins.GAMBLER_ID))
        assertTrue(Progress.buy(Wardrobe.CUBE, Skins.GAMBLER_ID))
        assertNotNull("Icarus is still to do", Requirements.blocking(Wardrobe.CUBE, Skins.SUNSET_ID))
    }

    @Test fun itemsAlreadyOwnedAreNeverBlocked() {
        prefs.edit().putInt("owned_skins", 1 or (1 shl Skins.MINT_ID) or (1 shl Skins.SUNSET_ID))
            .putInt("owned_trails", 1 or (1 shl Trails.PIXIE_ID)).commit()
        Progress.init(context)
        assertNull(Requirements.blocking(Wardrobe.CUBE, Skins.MINT_ID))
        assertNull(Requirements.blocking(Wardrobe.TRAIL, Trails.PIXIE_ID))
        Progress.equip(Wardrobe.CUBE, Skins.SUNSET_ID)
        assertEquals("Owned and equippable", Skins.SUNSET_ID, Progress.skin)
        assertTrue("Buying something owned stays a no-op success", Progress.buy(Wardrobe.CUBE, Skins.MINT_ID))
    }
}
