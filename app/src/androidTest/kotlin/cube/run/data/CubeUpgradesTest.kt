package cube.run.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.data.Skins.Ability
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Levelled cube abilities: values, prices, persistence, the extra ability and the grandfathering. */
class CubeUpgradesTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private lateinit var saved: Map<String, *>

    @Before fun prepare() {
        prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
        saved = prefs.all
        Settings.setDevMode(false)
        fresh()
    }

    @After fun restore() {
        val edit = prefs.edit().clear()
        for ((key, value) in saved) when (value) {
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is Float -> edit.putFloat(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is String -> edit.putString(key, value)
        }
        edit.commit(); Progress.init(context)
    }

    /** A new player with a big bank (the ladders' grant has already run, owning nothing). */
    private fun fresh(owned: Int = 1, granted: Boolean = true) {
        prefs.edit().clear().putInt("coins", 1_000_000).putInt("owned_skins", owned).also {
            if (granted) it.putBoolean("ability_levels_granted", true)
        }.commit()
        Progress.init(context)
    }

    @Test fun laddersClimbInStepsFromTheirBase() {
        val toxic = CubeUpgrades.TOXIC
        assertEquals(.30f, toxic.value(0), 1e-5f)
        assertEquals(.45f, toxic.value(3), 1e-5f)
        assertEquals(.70f, toxic.value(toxic.max), 1e-5f)
        assertEquals("Values stop at the top level", toxic.value(toxic.max), toxic.value(toxic.max + 5), 0f)
        assertEquals(listOf(30, 35, 40, 45, 50, 55, 60, 65, 70), (0..toxic.max).map(toxic::percent))
        for (l in CubeUpgrades.ladders) {
            val prices = (0 until l.max).map(l::price)
            assertTrue("${l.key} prices rise", prices.zipWithNext().all { (a, b) -> b > a })
            assertTrue("${l.key} prices are round", prices.all { it > 0 && it % 50 == 0 })
            assertTrue("${l.key} grandfathers inside the ladder", l.grandfathered in 1..l.max)
            assertTrue("${l.key} belongs to a cube with the ability", l.ability in Skins.get(l.skin).abilities)
        }
        assertEquals(listOf(500, 1400, 2600, 4000), (0..3).map(toxic::price))
    }

    @Test fun grandfatheredLevelsMatchTheValuesOwnersHadBefore() {
        // What each cube gave before abilities had levels.
        val before = mapOf(CubeUpgrades.TOXIC to .6f, CubeUpgrades.MIDAS to .4f, CubeUpgrades.STRETCH to 1f, CubeUpgrades.SAVER to .55f)
        for ((l, value) in before) assertEquals(l.key, value, l.value(l.grandfathered), 1e-5f)
    }

    @Test fun ownersFromBeforeLevelsKeepTheirPowerAndNewBuyersStartAtTheBase() {
        val owned = 1 or (1 shl Skins.TOXIC_ID) or (1 shl Skins.GOLD_ID) or (1 shl Skins.PLASMA_ID) or (1 shl Skins.BUBBLEGUM_ID)
        fresh(owned, granted = false)
        for (l in CubeUpgrades.ladders) assertEquals(l.key, l.grandfathered, Progress.abilityLevel(l))
        assertEquals(1.6f, Skins.get(Skins.TOXIC_ID).coinMultiplier, 1e-5f)
        assertEquals(1.4f, Skins.get(Skins.GOLD_ID).coinMultiplier, 1e-5f)
        assertEquals(2f, Skins.get(Skins.PLASMA_ID).powerupDurationMultiplier, 1e-5f)
        assertEquals(.55f, Skins.get(Skins.BUBBLEGUM_ID).bubbleSaveChance, 1e-5f)
        // The grant runs once: a cube bought afterwards starts at level 0.
        Progress.init(context)
        assertEquals(CubeUpgrades.TOXIC.grandfathered, Progress.abilityLevel(CubeUpgrades.TOXIC))

        fresh(1, granted = false) // owned nothing when levels arrived
        assertTrue(Progress.buy(Wardrobe.CUBE, Skins.TOXIC_ID))
        Progress.init(context)
        assertEquals(0, Progress.abilityLevel(CubeUpgrades.TOXIC))
        assertEquals(1.3f, Skins.get(Skins.TOXIC_ID).coinMultiplier, 1e-5f)
        assertEquals(1.5f, Skins.get(Skins.PLASMA_ID).powerupDurationMultiplier, 1e-5f)
        assertEquals(.35f, Skins.get(Skins.BUBBLEGUM_ID).bubbleSaveChance, 1e-5f)
    }

    @Test fun levelsCostTheirPriceNeedTheCubeAndPersist() {
        val toxic = CubeUpgrades.TOXIC
        assertNull("No upgrades before the cube is yours", Progress.nextAbilityPrice(toxic))
        assertFalse(Progress.buyAbilityLevel(toxic))
        assertTrue(Progress.buy(Wardrobe.CUBE, Skins.TOXIC_ID))
        var bank = Progress.coins
        for (level in 0 until toxic.max) {
            assertEquals(toxic.price(level), Progress.nextAbilityPrice(toxic))
            assertTrue(Progress.buyAbilityLevel(toxic))
            bank -= toxic.price(level)
            assertEquals(bank, Progress.coins)
            assertEquals(level + 1, Progress.abilityLevel(toxic))
        }
        assertNull("Maxed", Progress.nextAbilityPrice(toxic))
        assertFalse(Progress.buyAbilityLevel(toxic)); assertEquals(bank, Progress.coins)
        Progress.init(context)
        assertEquals("Levels survive a restart", toxic.max, Progress.abilityLevel(toxic))
        assertEquals(1.7f, Skins.get(Skins.TOXIC_ID).coinMultiplier, 1e-5f)
        assertEquals("Other ladders are untouched", 0, Progress.abilityLevel(CubeUpgrades.MIDAS))
    }

    @Test fun anUnaffordableLevelCostsNothing() {
        assertTrue(Progress.buy(Wardrobe.CUBE, Skins.GOLD_ID))
        prefs.edit().putInt("coins", CubeUpgrades.MIDAS.price(0) - 1).commit(); Progress.init(context)
        assertFalse(Progress.buyAbilityLevel(CubeUpgrades.MIDAS))
        assertEquals(CubeUpgrades.MIDAS.price(0) - 1, Progress.coins)
        assertEquals(0, Progress.abilityLevel(CubeUpgrades.MIDAS))
    }

    @Test fun theAntidoteGoesOnSaleAfterThreeUpgradesAndStaysBought() {
        val antidote = CubeUpgrades.ANTIDOTE
        assertTrue(Ability.ANTIDOTE in Wardrobe.abilities(Wardrobe.CUBE, Skins.TOXIC_ID))
        assertFalse("Shown, never part of the cube's own list", Ability.ANTIDOTE in Skins.get(Skins.TOXIC_ID).abilities)
        assertFalse(Progress.extraAvailable(antidote)); assertFalse(Progress.buyExtra(antidote))
        assertTrue(Progress.buy(Wardrobe.CUBE, Skins.TOXIC_ID))
        repeat(antidote.after - 1) { assertTrue(Progress.buyAbilityLevel(CubeUpgrades.TOXIC)) }
        assertFalse(Progress.extraAvailable(antidote)); assertFalse(Progress.buyExtra(antidote))
        assertTrue(Progress.buyAbilityLevel(CubeUpgrades.TOXIC))
        assertTrue(Progress.extraAvailable(antidote))
        assertFalse(CubeUpgrades.has(Skins.TOXIC_ID, Ability.ANTIDOTE))
        val bank = Progress.coins
        assertTrue(Progress.buyExtra(antidote))
        assertEquals(bank - antidote.price, Progress.coins)
        assertFalse("Bought once", Progress.buyExtra(antidote)); assertEquals(bank - antidote.price, Progress.coins)
        Progress.init(context)
        assertTrue(CubeUpgrades.has(Skins.TOXIC_ID, Ability.ANTIDOTE))
        assertFalse(CubeUpgrades.has(Skins.GOLD_ID, Ability.ANTIDOTE))
    }

    @Test fun grandfatheredToxicOwnersCanBuyTheAntidoteStraightAway() {
        fresh(1 or (1 shl Skins.TOXIC_ID), granted = false)
        assertTrue(Progress.extraAvailable(CubeUpgrades.ANTIDOTE))
        assertTrue(Progress.buyExtra(CubeUpgrades.ANTIDOTE))
    }
}
