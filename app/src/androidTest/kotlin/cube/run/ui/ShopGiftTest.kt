package cube.run.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.GameActivity
import cube.run.core.Stage
import cube.run.data.Progress
import cube.run.data.Settings
import org.junit.Assert.*
import org.junit.Test

/**
 * A mystery box bought in the shop opens on the real GL gift stage, on the same page as the
 * boxes after a run: it is kept until it opens, banked once, and the same shop comes back.
 */
class ShopGiftTest {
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
    private fun gift(activity: GameActivity) = field(hud(activity), "shopGift").get(hud(activity)) as RunOverFlow?
    private fun paying(shop: ShopView) = field(shop, "paying").getBoolean(shop)
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun awaitUi(scenario: ActivityScenario<GameActivity>, label: String, timeout: Long = 15000,
                        predicate: (GameActivity) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeout
        var ready = false
        while (!ready && SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { ready = predicate(it) }
            if (!ready) SystemClock.sleep(16)
        }
        assertTrue(label, ready)
    }
    private fun restore(prefs: SharedPreferences, saved: Map<String, *>) {
        val edit = prefs.edit().clear()
        for ((key, value) in saved) when (value) {
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is Float -> edit.putFloat(key, value)
            is Boolean -> edit.putBoolean(key, value)
            is String -> edit.putString(key, value)
            is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
        }
        edit.commit()
    }

    @Test fun purchasedBoxOpensOnTheGiftStageAndComesBackToTheShop() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
        val scores = context.getSharedPreferences("scores", Context.MODE_PRIVATE)
        val saved = prefs.all; val savedScores = scores.all; val savedDev = Settings.devMode
        try {
            prefs.edit().clear().putInt("coins", 100000).commit()
            scores.edit().clear().commit()
            Settings.init(context); Settings.setDevMode(false); Progress.init(context)
            ActivityScenario.launch(GameActivity::class.java).use { scenario ->
                awaitUi(scenario, "HUD ready") { field(it, "hud").get(it) != null }
                scenario.onActivity {
                    Hud::class.java.getDeclaredMethod("openShop").apply { isAccessible = true }.invoke(hud(it))
                }
                awaitUi(scenario, "Shop entrance settles") { field(shop(it), "progress").getFloat(shop(it)) == 1f }
                lateinit var originalShop: ShopView
                val price = Progress.mysteryBoxPrice
                scenario.onActivity {
                    originalShop = shop(it)
                    val card = (field(originalShop, "cards").get(originalShop) as Map<*, *>)["mystery"] as View
                    val purchase = descendants(card).filterIsInstance<CandyButton>().last()
                    purchase.requestRectangleOnScreen(Rect(0, 0, purchase.width, purchase.height), true)
                    assertTrue("Actual mystery purchase", purchase.performClick())
                    assertTrue("The page holds still while the box is on its way", paying(originalShop))
                }
                assertEquals("Paid once", 100000 - price, Progress.coins)
                assertEquals("Kept like a box from the road until it opens", 1, Progress.unopenedBoxes)
                assertEquals(0, Progress.boxesOpened)
                awaitUi(scenario, "The gift stage takes over", 5000) { gift(it) != null && Stage.mode == Stage.BOX }
                // A tap opens it on the GL stage, which banks it.
                scenario.onActivity { gift(it)!!.confirm() }
                awaitUi(scenario, "The engine opens and banks the box", 8000) { Progress.boxesOpened == 1 }
                assertEquals(0, Progress.unopenedBoxes)
                scenario.onActivity { hud(it).navigateBack() }
                scenario.onActivity { assertNotNull("Back never skips a paid-for box", gift(it)) }
                // Taps carry on until the page hands back to the shop.
                awaitUi(scenario, "Back to the shop", 15000) {
                    if (gift(it) != null) gift(it)!!.confirm()
                    gift(it) == null && Stage.mode == Stage.SHOP
                }
                awaitUi(scenario, "Shopping resumes", 3000) { !paying(originalShop) }
                scenario.onActivity {
                    assertSame("The same shop comes back", originalShop, shop(it))
                    assertEquals("The bank shows the banked total", Progress.coins.toString(),
                        UiKit(it).labelOf(menuOf(it).shopBalance).text.toString())
                }
                assertEquals("The show never pays out twice", 1, Progress.boxesOpened)
                scenario.onActivity { hud(it).navigateBack() }
                awaitUi(scenario, "Back still leaves the shop") { field(hud(it), "page").get(hud(it)) == null }
            }
        } finally {
            Settings.setDevMode(false)
            restore(prefs, saved); restore(scores, savedScores); Progress.init(context); Settings.setDevMode(savedDev)
        }
    }

    private fun menuOf(activity: GameActivity) = field(hud(activity), "menu").get(hud(activity)) as MainMenu
}
