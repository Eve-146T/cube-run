package cube.run.data

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

/** The last portal visits (#77) are the player's own: saved, and back after a restart. */
class PortalHistoryTest {
    @Test fun portalHistorySurvivesARestart() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
        val saved = prefs.getString("portal_history", null)
        try {
            Progress.init(context)
            Progress.setPortalHistory(listOf(Bonus.WIDE, Bonus.SPACE, Bonus.SPACE))
            Progress.init(context)
            assertEquals(listOf(Bonus.WIDE, Bonus.SPACE, Bonus.SPACE), Progress.portalHistory)
            assertEquals("never Outer Space a third time", 0, PortalPick.weight(Bonus.SPACE, Progress.portalHistory))
        } finally {
            prefs.edit().apply { if (saved == null) remove("portal_history") else putString("portal_history", saved) }.commit()
            Progress.init(context)
        }
    }
}
