package cube.run.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.GameActivity
import cube.run.data.Achievements
import cube.run.data.Progress
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.data.Wardrobe
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Buying in the menus: awards pop up there, and consumables can be bought as fast as you tap. */
class MenuShoppingTest {
    private class FixtureContext(base: Context) : ContextWrapper(base) {
        private val prefix = "menu_shopping_test_${UUID.randomUUID()}_"
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            baseContext.getSharedPreferences(prefix + name, mode)
        fun dispose() { for (name in listOf("progress", "scores", "settings")) baseContext.deleteSharedPreferences(prefix + name) }
    }

    private fun field(owner: Any, name: String): java.lang.reflect.Field {
        var type: Class<*>? = owner.javaClass
        while (type != null) {
            try { return type.getDeclaredField(name).apply { isAccessible = true } }
            catch (_: NoSuchFieldException) { type = type.superclass }
        }
        throw NoSuchFieldException(name)
    }
    private fun hud(activity: GameActivity) = field(activity, "hud").get(activity) as Hud
    private fun shop(activity: GameActivity) = field(hud(activity), "page").get(hud(activity)) as ShopView
    private fun toast(activity: GameActivity) = field(hud(activity), "achievementToast").get(hud(activity)) as AchievementToast
    private fun shown(activity: GameActivity) = field(toast(activity), "currentUnlock").get(toast(activity)) as Achievements.Unlock?
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    @Suppress("UNCHECKED_CAST")
    private fun card(page: ShopView, key: String) = (field(page, "cards").get(page) as HashMap<String, View>).getValue(key)
    private fun buyButton(page: ShopView, key: String): View =
        descendants(card(page, key)).first { it is CandyRow || it is CandyButton }
    private fun paying(page: ShopView) = field(page, "paying").getBoolean(page)

    /** Samples on the main thread without waiting for it to idle: the animated menu never does, and a popup lasts 2.8 s. */
    private fun awaitUi(scenario: ActivityScenario<GameActivity>, label: String, predicate: (GameActivity) -> Boolean) =
        awaitUi(activityOf(scenario), label, predicate)

    private fun activityOf(scenario: ActivityScenario<GameActivity>): GameActivity {
        lateinit var activity: GameActivity
        scenario.onActivity { activity = it }
        return activity
    }

    private fun awaitUi(activity: GameActivity, label: String, predicate: (GameActivity) -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 15000
        var ready = false
        while (!ready && SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync { ready = predicate(activity) }
            if (!ready) SystemClock.sleep(40)
        }
        assertTrue(label, ready)
    }

    private fun withFixture(seed: SharedPreferences.Editor.() -> Unit, test: (ActivityScenario<GameActivity>) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val real = instrumentation.targetContext
        val fixture = FixtureContext(real)
        val previousDev = Settings.devMode
        try {
            ActivityScenario.launch(GameActivity::class.java).use { scenario ->
                awaitUi(scenario, "The host HUD is ready") { field(it, "hud").get(it) != null }
                awaitUi(scenario, "The launch shot is over") { !field(hud(it), "opening").getBoolean(hud(it)) }
                scenario.onActivity {
                    Settings.init(fixture); Settings.setDevMode(false); Settings.setSoundEnabled(false); Settings.setHapticsEnabled(false)
                    Scores.init(fixture)
                    assertTrue(fixture.getSharedPreferences("progress", Context.MODE_PRIVATE).edit().apply(seed).commit())
                    Progress.init(fixture)
                }
                test(scenario)
            }
        } finally {
            instrumentation.runOnMainSync {
                Settings.init(real); Settings.setDevMode(previousDev)
                Scores.init(real); Progress.init(real)
            }
            fixture.dispose()
        }
    }

    private fun openShop(scenario: ActivityScenario<GameActivity>) {
        scenario.onActivity { Hud::class.java.getDeclaredMethod("openShop").apply { isAccessible = true }.invoke(hud(it)) }
        awaitUi(scenario, "Shop entrance completes") { field(shop(it), "progress").getFloat(shop(it)) >= 1f }
    }

    @Test fun anAwardEarnedOnTheMenuPopsUpThere() = withFixture({
        putInt("coins", 5_000_000).putBoolean("achievements_unlocked", true).putInt("owned_skins", 1)
    }) { scenario ->
        val activity = activityOf(scenario)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val it = activity
            val cubes = Progress.unowned(Wardrobe.CUBE)
            // Up to one short of Unlocked Cubes' silver; that tier is earned quietly, as a save would hold it.
            for (id in cubes.take(8)) assertTrue(Progress.buy(Wardrobe.CUBE, id))
            Achievements.drainUnlocks(); toast(it).reset()
            assertTrue(Progress.buy(Wardrobe.CUBE, cubes[8]))
            assertEquals(10, Integer.bitCount(Progress.ownedSkins))
        }
        awaitUi(activity, "The tenth cube's badge shows over the menu") {
            shown(it)?.definition?.id == "cubes" && shown(it)?.tier == 1
        }
    }

    @Test fun awardsFromAShopPurchaseShowOverTheShop() = withFixture({
        putInt("coins", 500_000).putBoolean("achievements_unlocked", true).putInt("bubbles", 999)
    }) { scenario ->
        openShop(scenario)
        val activity = activityOf(scenario)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { buyButton(shop(activity), ShopIcon.BUBBLES).performClick() }
        awaitUi(activity, "Big Bubble shows over the open shop") { shown(it)?.definition?.id == "bubbles" && field(hud(it), "page").get(hud(it)) is ShopView }
    }

    @Test fun bubblesAndSecondWindsCanBeBoughtAsFastAsYouTapButBoxesAndUpgradesWait() = withFixture({
        putInt("coins", 500_000).putInt("bubbles", 2).putInt("revives", 0)
    }) { scenario ->
        openShop(scenario)
        val coins = Progress.coins
        scenario.onActivity {
            val page = shop(it)
            val bubbles = buyButton(page, ShopIcon.BUBBLES)
            repeat(4) { bubbles.performClick() }
            repeat(2) { buyButton(page, ShopIcon.REVIVES).performClick() }
            assertEquals("Every tap bought one", 6, Progress.bubbles)
            assertEquals(2, Progress.revives)
            assertEquals(coins - 4 * Progress.BUBBLE_PRICE - 2 * Progress.REVIVE_PRICE, Progress.coins)
            assertTrue(paying(page))
            val level = Progress.level(Progress.MAGNET)
            buyButton(page, Progress.MAGNET.key).performClick()
            assertEquals("An upgrade waits for the payments in flight", level, Progress.level(Progress.MAGNET))
        }
        awaitUi(scenario, "Every payment landed") { !paying(shop(it)) }
        scenario.onActivity {
            val page = shop(it)
            @Suppress("UNCHECKED_CAST")
            val values = (field(field(page, "shopCards").get(page), "values").get(field(page, "shopCards").get(page)) as HashMap<String, View>)
            assertTrue((values.getValue(ShopIcon.BUBBLES) as TextView).text.contains("6"))
            assertTrue((values.getValue(ShopIcon.REVIVES) as TextView).text.contains("2"))
            val level = Progress.level(Progress.MAGNET)
            val upgrade = buyButton(page, Progress.MAGNET.key)
            upgrade.performClick(); upgrade.performClick()
            assertEquals("One upgrade level per payment", level + 1, Progress.level(Progress.MAGNET))
        }
        awaitUi(scenario, "The upgrade landed") { !paying(shop(it)) }
        scenario.onActivity {
            val page = shop(it)
            val opened = Progress.boxesOpened
            val box = buyButton(page, ShopIcon.MYSTERY)
            box.performClick(); box.performClick()
            assertEquals("One box per payment", opened + 1, Progress.boxesOpened)
            assertTrue(paying(page))
            val stock = Progress.bubbles // the box may have held bubbles
            buyButton(page, ShopIcon.BUBBLES).performClick()
            assertEquals("Bubbles wait for a box", stock, Progress.bubbles)
        }
    }
}
