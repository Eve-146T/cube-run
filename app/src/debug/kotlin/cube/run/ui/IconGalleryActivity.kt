package cube.run.ui

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import cube.run.core.Haptics

/**
 * Debug only: every icon under review beside its candidates, at the size and on the tile it
 * ships on. Tap a candidate to make this debug build draw it everywhere (kept across launches);
 * "Shipped" is what release builds draw. Opened from the debug card in Settings.
 */
class IconGalleryActivity : Activity() {
    private lateinit var kit: UiKit
    private val cells = ArrayList<Triple<String, Int, View>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = UiKit(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(kit.dp(12f), kit.dp(44f), kit.dp(12f), kit.dp(24f))
        }
        column.addView(kit.text("Icon variants", 24f, Theme.INK, 700, Gravity.START))
        column.addView(kit.text("Tap one to use it everywhere in this debug build. Shipped is what release draws.", 13f, Theme.INK_SOFT, 500, Gravity.START),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = kit.dp(4f); bottomMargin = kit.dp(6f) })
        for (entry in IconLab.entries) {
            column.addView(kit.text(entry.title, 15f, Theme.INK, 700, Gravity.START), LinearLayout.LayoutParams(-1, -2).apply { topMargin = kit.dp(10f) })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
            if (entry.variants.size == 1) { // a check: the one picture at several sizes
                for (size in listOf(24f, 40f, 64f, 96f, 160f)) row.addView(tile(entry, 0, size), LinearLayout.LayoutParams(kit.dp(size), kit.dp(size)).apply { marginEnd = kit.dp(6f) })
            } else entry.variants.indices.forEach { i ->
                row.addView(cell(entry, i), LinearLayout.LayoutParams(0, -2, 1f))
            }
            column.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = kit.dp(4f) })
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Theme.PAGE_TOP)
            addView(column)
        })
        mark()
    }

    private fun picture(entry: IconLab.Entry, index: Int) = entry.variants[index].second().let { if (index == 0) Shipped(it) else it }

    private fun tile(entry: IconLab.Entry, index: Int, size: Float = 64f): View = when (entry.kind) {
        IconLab.Kind.ABILITY -> CandyChip(this, entry.tile, kit.dpf(4f), kit.dpf(16f)).apply {
            setImageDrawable(picture(entry, index)); setPadding(kit.dp(10f), kit.dp(10f), kit.dp(10f), kit.dp(10f))
            isClickable = false; setOnTouchListener(null)
            layoutParams = LinearLayout.LayoutParams(kit.dp(48f), kit.dp(52f))
        }
        IconLab.Kind.TILE -> ImageView(this).apply {
            setImageDrawable(AchievementTile(picture(entry, index), entry.tile))
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(kit.dp(size), kit.dp(size))
        }
    }

    private fun cell(entry: IconLab.Entry, index: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(kit.dp(2f), kit.dp(6f), kit.dp(2f), kit.dp(6f))
        addView(tile(entry, index))
        addView(kit.text(entry.variants[index].first, 11f, Theme.INK, 600), LinearLayout.LayoutParams(-2, -2).apply { topMargin = kit.dp(3f) })
        setOnClickListener {
            IconLab.choose(this@IconGalleryActivity, entry.key, index)
            Haptics.click()
            mark()
        }
        cells.add(Triple(entry.key, index, this))
    }

    private fun mark() {
        for ((key, index, view) in cells) view.background = if (IconLab.choice(key) == index) kit.cardDrawable(Theme.LAVENDER, null, 14f) else null
    }
}

/** Debug only: puts the gallery's choices in place before anything draws (content providers start before the app). */
class IconVariantsInstaller : ContentProvider() {
    override fun onCreate(): Boolean { IconLab.install(context!!); return true }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
