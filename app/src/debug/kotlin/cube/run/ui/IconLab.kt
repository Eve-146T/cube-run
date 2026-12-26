package cube.run.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Debug only: the icons under review and their candidates, for the Icon variants gallery
 * ([IconGalleryActivity]). Candidate 0 is always the shipped picture; picking another one makes
 * every screen of this debug build draw it instead (through [IconVariants.source]), so it can be
 * judged in place. Port the winner into the shipped icon and drop the rest from here.
 */
internal object IconLab {
    enum class Kind { ABILITY, TILE }

    class Entry(val key: String, val title: String, val kind: Kind, val tile: Int, val variants: List<Pair<String, () -> Drawable>>)

    private fun ink(id: String) = { InkLab(id) as Drawable }
    private fun candy(id: String) = { CandyLab(id) as Drawable }

    val entries: List<Entry> = listOf(
        Entry("SMOL", "Smol (Smol cube)", Kind.ABILITY, Theme.WHITE, listOf(
            "Shipped" to { ExtraAbilityIcon(cube.run.data.Skins.Ability.SMOL) }, "Bar" to ink("smol_bar"), "Big+smol" to ink("smol_pair"), "Old" to ink("smol_old"))),
        Entry("ZEN", "Zen (Zen cube)", Kind.ABILITY, Theme.WHITE, listOf(
            "Shipped" to { AbilityIcon(cube.run.data.Skins.Ability.ZEN) }, "Lotus" to ink("zen_lotus"), "Cairn" to ink("zen_cairn"), "Old" to ink("zen_old"))),
        Entry("ZAPPY", "Zappy (Eclipse cube)", Kind.ABILITY, Theme.WHITE, listOf(
            "Shipped" to { AbilityIcon(cube.run.data.Skins.Ability.ZAPPY) }, "Hop" to ink("zappy_hop"), "Eclipse" to ink("zappy_eclipse"), "Old" to ink("zappy_old"))),
        Entry("FLOATY", "Floaty (Cloud cube)", Kind.ABILITY, Theme.WHITE, listOf(
            "Shipped" to { AbilityIcon(cube.run.data.Skins.Ability.FLOATY) }, "No line" to ink("cloud_plain"), "Hover" to ink("cloud_hover"), "Old" to ink("cloud_old"))),
        Entry("CLOSE_SHAVE", "Close Shave (Strobe cube)", Kind.ABILITY, Theme.WHITE, listOf(
            "Shipped" to { AbilityIcon(cube.run.data.Skins.Ability.CLOSE_SHAVE) }, "Graze" to ink("shave_graze"), "Squeeze" to ink("shave_squeeze"), "Old" to ink("shave_old"))),
        Entry("GOLD_COINS", "Midas Little Toe (Gold cube)", Kind.ABILITY, Theme.WHITE, listOf(
            "Shipped" to { AbilityIcon(cube.run.data.Skins.Ability.GOLD_COINS) }, "Coin+" to ink("midas_plus"), "Stack" to ink("midas_stack"), "Old" to ink("midas_old"))),
        Entry("shop_revives", "Second wind (shop)", Kind.TILE, ShopIcon.tile(ShopIcon.REVIVES), listOf(
            "Shipped" to { ShopIcon(ShopIcon.REVIVES) }, "Wings" to candy("wind_wings"), "Gust" to candy("wind_gust"), "Old" to candy("wind_old"))),
        Entry("coal_miner", "Coal Miner", Kind.TILE, AchievementCards.accent("coal_miner"), listOf(
            "Shipped" to { ChallengeIcon("coal_miner") }, "Lump" to candy("coal_lump"), "Helmet" to candy("coal_helmet"), "Old" to candy("coal_old"))),
        Entry("bounces", "Bouncer", Kind.TILE, AchievementCards.accent("bounces"), listOf(
            "Shipped" to { achievementIcon("bounces") }, "Spring" to candy("bounce_spring"), "Zigzag" to candy("bounce_zigzag"), "Old" to candy("bounce_old"))),
        Entry("secret", "Secret lock (check only)", Kind.TILE, AchievementCards.accent("secret"), listOf(
            "Shipped" to { ChallengeIcon("secret") })),
    )

    private const val PREFS = "icon_variants"
    private val chosen = HashMap<String, Int>()
    private val cache = HashMap<String, Drawable>()
    /** True while the gallery draws a shipped picture, which must never be swapped for the choice. */
    var drawingShipped = false

    fun install(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        for (e in entries) chosen[e.key] = prefs.getInt(e.key, 0)
        IconVariants.source = source@{ key ->
            if (drawingShipped) return@source null
            val index = chosen[key] ?: return@source null
            if (index <= 0) return@source null
            val entry = entries.firstOrNull { it.key == key } ?: return@source null
            cache.getOrPut("$key#$index") { entry.variants[index].second() }
        }
    }

    fun choice(key: String): Int = chosen[key] ?: 0

    fun choose(context: Context, key: String, index: Int) {
        chosen[key] = index
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(key, index).apply()
    }
}

/** A shipped picture drawn as itself, even when a candidate is chosen for its key. */
internal class Shipped(private val inner: Drawable) : Icon() {
    override fun draw(canvas: Canvas) {
        IconLab.drawingShipped = true
        inner.bounds = bounds
        inner.draw(canvas)
        IconLab.drawingShipped = false
    }
}

/** Candidates in the wardrobe's ability language: flat fills under a 3-unit ink outline, on a 48 grid. */
internal class InkLab(private val id: String) : Icon() {
    private val path = Path()
    private val path2 = Path()

    override fun draw(canvas: Canvas) {
        val s = minOf(bounds.width(), bounds.height()) / 48f
        canvas.save(); canvas.translate(bounds.exactCenterX() - 24f * s, bounds.exactCenterY() - 24f * s); canvas.scale(s, s)
        paint.strokeWidth = 3f; paint.strokeJoin = Paint.Join.ROUND; paint.strokeCap = Paint.Cap.ROUND
        val c = canvas
        current = canvas
        when (id) {
            // ---- Smol
            "smol_bar" -> {
                // The low bar overhead, a tiny happy cube scooting under it.
                fill(Theme.BERRY); c.drawRoundRect(5f, 6f, 43f, 13f, 3.5f, 3.5f, paint)
                ink(); c.drawRoundRect(5f, 6f, 43f, 13f, 3.5f, 3.5f, paint)
                line(6f, 30f, 12f, 30f); line(8f, 37f, 13f, 37f)
                smolCube(18f, 23f, 18f)
            }
            "smol_pair" -> {
                // A big cube and a smol one: the smol one is the star.
                fill(Theme.LAVENDER); c.drawRoundRect(5f, 6f, 29f, 30f, 5f, 5f, paint)
                ink(); c.drawRoundRect(5f, 6f, 29f, 30f, 5f, 5f, paint)
                smolCube(26f, 26f, 16f)
            }
            "smol_old" -> {
                ink(); paint.strokeWidth = 6f; c.drawLine(6f, 11f, 42f, 11f, paint)
                paint.color = Theme.BERRY; paint.strokeWidth = 3f; c.drawLine(6f, 11f, 42f, 11f, paint)
                fill(Theme.MINT); c.drawRoundRect(15f, 21f, 33f, 39f, 4f, 4f, paint)
                ink(); c.drawRoundRect(15f, 21f, 33f, 39f, 4f, 4f, paint)
                c.drawLine(7f, 44f, 41f, 44f, paint)
            }
            // ---- Zen
            "zen_lotus" -> {
                // A lotus: five petals opening from one point.
                for ((angle, color) in listOf(-64f to LOTUS_BACK, 64f to LOTUS_BACK, -32f to Theme.PINK, 32f to Theme.PINK, 0f to Theme.PINK)) {
                    c.save(); c.rotate(angle, 24f, 40f)
                    petal(); fill(color); c.drawPath(path, paint); ink(); c.drawPath(path, paint)
                    c.restore()
                }
            }
            "zen_cairn" -> {
                // Three still pebbles, balanced.
                for ((r, color) in listOf(RectF(7f, 31f, 41f, 43f) to 0xFFB9B3D9.toInt(), RectF(11f, 20f, 37f, 31.5f) to Theme.LAVENDER, RectF(16f, 9f, 32f, 20.5f) to 0xFFE3DAFF.toInt())) {
                    fill(color); c.drawOval(r, paint); ink(); c.drawOval(r, paint)
                }
            }
            "zen_old" -> {
                paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 7f
                c.drawArc(8f, 8f, 40f, 40f, 300f, 300f, false, paint)
                paint.strokeWidth = 3f; c.drawArc(8f, 8f, 40f, 40f, 240f, 40f, false, paint)
            }
            // ---- Zappy
            "zappy_hop" -> {
                // Gone from one lane, there in the next: a ghost of the cube, a bolt, the cube.
                fill(Theme.alpha(Theme.LAVENDER, 120)); c.drawRoundRect(3f, 17f, 17f, 31f, 4f, 4f, paint)
                paint.style = Paint.Style.STROKE; paint.color = Theme.alpha(Theme.INK, 90); c.drawRoundRect(3f, 17f, 17f, 31f, 4f, 4f, paint)
                fill(ECLIPSE); c.drawRoundRect(31f, 17f, 45f, 31f, 4f, 4f, paint)
                ink(); c.drawRoundRect(31f, 17f, 45f, 31f, 4f, 4f, paint)
                shape(25f, 9f, 18f, 25f, 24f, 25f, 21f, 39f, 30f, 22f, 24.5f, 22f, 28f, 9f)
                fill(Theme.YELLOW); c.drawPath(path, paint); ink(); c.drawPath(path, paint)
            }
            "zappy_eclipse" -> {
                // An eclipse: the dark moon over a blazing ring, a bolt across it.
                fill(Theme.YELLOW); c.drawCircle(24f, 24f, 19f, paint)
                ink(); c.drawCircle(24f, 24f, 19f, paint)
                fill(0xFF3A2470.toInt()); c.drawCircle(24f, 24f, 13f, paint)
                ink(); c.drawCircle(24f, 24f, 13f, paint)
                shape(27f, 13f, 19f, 26f, 24f, 26f, 21f, 36f, 30f, 22f, 25f, 22f, 29f, 13f)
                fill(ECLIPSE); c.drawPath(path, paint); ink(); paint.strokeWidth = 2.4f; c.drawPath(path, paint)
            }
            "zappy_old" -> {
                ink(); c.drawLine(7f, 7f, 7f, 41f, paint); c.drawLine(41f, 7f, 41f, 41f, paint)
                shape(19f, 8f, 31f, 8f, 22f, 23f, 33f, 23f, 17f, 42f, 23f, 28f, 14f, 28f)
                fill(Theme.LAVENDER); c.drawPath(path, paint); ink(); c.drawPath(path, paint)
            }
            // ---- Floaty
            "cloud_plain" -> {
                // The old cloud, just without the line under it.
                path.reset(); path.moveTo(13f, 38f)
                path.cubicTo(0f, 38f, 3f, 21f, 15f, 23f)
                path.cubicTo(13f, 8f, 35f, 8f, 35f, 24f)
                path.cubicTo(48f, 22f, 47f, 39f, 35f, 39f); path.close()
                fill(Theme.LAVENDER); c.drawPath(path, paint); ink(); c.drawPath(path, paint)
            }
            "cloud_hover" -> {
                // A little cloud, and the cube floating up off it.
                puff(4f, 24f, 0.8f)
                c.save(); c.rotate(12f, 33f, 11f)
                fill(Theme.SKY); c.drawRoundRect(26f, 4f, 40f, 18f, 3.5f, 3.5f, paint)
                ink(); c.drawRoundRect(26f, 4f, 40f, 18f, 3.5f, 3.5f, paint)
                c.restore()
            }
            "cloud_old" -> {
                path.reset(); path.moveTo(13f, 34f)
                path.cubicTo(0f, 34f, 3f, 17f, 15f, 19f)
                path.cubicTo(13f, 4f, 35f, 4f, 35f, 20f)
                path.cubicTo(48f, 18f, 47f, 35f, 35f, 35f); path.close()
                fill(Theme.LAVENDER); c.drawPath(path, paint); ink(); c.drawPath(path, paint)
                c.drawLine(16f, 41f, 30f, 41f, paint)
            }
            // ---- Close shave
            "shave_graze" -> {
                // Brushing past a block: a spark where the cube grazes it.
                fill(Theme.BERRY); c.drawRoundRect(31f, 4f, 43f, 44f, 4f, 4f, paint)
                ink(); c.drawRoundRect(31f, 4f, 43f, 44f, 4f, 4f, paint)
                line(3f, 22f, 8f, 22f); line(5f, 30f, 9f, 30f)
                fill(Theme.YELLOW); c.drawRoundRect(11f, 18f, 27f, 34f, 4f, 4f, paint)
                ink(); c.drawRoundRect(11f, 18f, 27f, 34f, 4f, 4f, paint)
                twinkle(29f, 13f, 7f, Theme.WHITE)
            }
            "shave_squeeze" -> {
                // A spark squeezing through the gap between two blocks.
                for (x in listOf(3f, 35f)) {
                    fill(Theme.BERRY); c.drawRoundRect(x, 5f, x + 10f, 43f, 4f, 4f, paint)
                    ink(); c.drawRoundRect(x, 5f, x + 10f, 43f, 4f, 4f, paint)
                }
                twinkle(24f, 24f, 12.5f, Theme.YELLOW)
            }
            "shave_old" -> {
                ink(); c.drawLine(5f, 7f, 5f, 41f, paint); c.drawLine(43f, 7f, 43f, 41f, paint)
                paint.style = Paint.Style.FILL; paint.textAlign = Paint.Align.CENTER
                paint.isFakeBoldText = true; paint.textSize = 23f
                c.drawText("×3", 24f, 32f, paint)
                paint.isFakeBoldText = false; paint.textAlign = Paint.Align.LEFT
            }
            // ---- Midas
            "midas_plus" -> {
                // A fat coin, and a plus: coins are worth more.
                coin(21f, 27f, 17f)
                fill(Theme.MINT); c.drawCircle(37f, 11f, 8.5f, paint)
                ink(); c.drawCircle(37f, 11f, 8.5f, paint)
                paint.color = Theme.WHITE; paint.strokeWidth = 3.2f
                c.drawLine(37f, 7f, 37f, 15f, paint); c.drawLine(33f, 11f, 41f, 11f, paint)
            }
            "midas_stack" -> {
                // A little stack of gold, one coin on top catching the light.
                for (i in 0 until 3) {
                    val y = 38f - i * 7f
                    fill(Theme.darken(Theme.GOLD, .15f)); c.drawRoundRect(8f, y - 5f, 34f, y + 4f, 6f, 6f, paint)
                    ink(); c.drawRoundRect(8f, y - 5f, 34f, y + 4f, 6f, 6f, paint)
                }
                fill(Theme.GOLD); c.drawOval(8f, 13f, 34f, 23f, paint); ink(); c.drawOval(8f, 13f, 34f, 23f, paint)
                twinkle(39f, 10f, 6.5f, Theme.YELLOW)
            }
            "midas_old" -> {
                fill(Theme.GOLD); c.drawCircle(21f, 27f, 15f, paint)
                ink(); c.drawCircle(21f, 27f, 15f, paint); c.drawCircle(21f, 27f, 9f, paint)
                c.drawLine(21f, 22f, 21f, 32f, paint)
                c.drawLine(36f, 5f, 36f, 17f, paint); c.drawLine(30f, 11f, 42f, 11f, paint)
            }
        }
        paint.style = Paint.Style.FILL; canvas.restore()
    }

    private fun fill(color: Int) { paint.style = Paint.Style.FILL; paint.color = color }
    private fun ink() { paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 3f }
    private fun line(x: Float, y: Float, xx: Float, yy: Float) { ink(); canvasNow.drawLine(x, y, xx, yy, paint) }

    private fun shape(vararg p: Float) {
        path.reset(); path.moveTo(p[0], p[1]); for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1]); path.close()
    }

    /** A tiny rounded cube with a happy face, [size] square at ([x], [y]). */
    private fun smolCube(x: Float, y: Float, size: Float) {
        val c = canvasNow
        fill(Theme.MINT); c.drawRoundRect(x, y, x + size, y + size, size * .26f, size * .26f, paint)
        ink(); c.drawRoundRect(x, y, x + size, y + size, size * .26f, size * .26f, paint)
        fill(Theme.INK)
        c.drawCircle(x + size * .33f, y + size * .45f, size * .085f, paint); c.drawCircle(x + size * .67f, y + size * .45f, size * .085f, paint)
        fill(Theme.alpha(Theme.PINK, 170))
        c.drawCircle(x + size * .2f, y + size * .66f, size * .08f, paint); c.drawCircle(x + size * .8f, y + size * .66f, size * .08f, paint)
        paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 2f
        c.drawArc(x + size * .4f, y + size * .5f, x + size * .6f, y + size * .7f, 20f, 140f, false, paint)
    }

    private fun petal() {
        path.reset(); path.moveTo(24f, 40f)
        path.cubicTo(15f, 32f, 18f, 16f, 24f, 9f)
        path.cubicTo(30f, 16f, 33f, 32f, 24f, 40f); path.close()
    }

    /** A puffy cloud at ([x], [y]) (its bottom-left), [k] its scale. */
    private fun puff(x: Float, y: Float, k: Float) {
        val c = canvasNow
        path.reset()
        path.addCircle(x + 11f * k, y + 12f * k, 8f * k, Path.Direction.CW)
        path.addCircle(x + 21f * k, y + 7f * k, 10.5f * k, Path.Direction.CW)
        path.addCircle(x + 32f * k, y + 12f * k, 8.5f * k, Path.Direction.CW)
        path2.reset(); path2.addRoundRect(x + 3f * k, y + 10f * k, x + 40f * k, y + 20f * k, 6f * k, 6f * k, Path.Direction.CW)
        path.op(path2, Path.Op.UNION)
        fill(Theme.WHITE); c.drawPath(path, paint)
        c.save(); c.clipPath(path); fill(Theme.lighten(Theme.SKY, .6f)); c.drawRect(x, y + 15f * k, x + 44f * k, y + 22f * k, paint); c.restore()
        ink(); c.drawPath(path, paint)
    }

    /** A four-point twinkle, ink-outlined. */
    private fun twinkle(x: Float, y: Float, r: Float, color: Int) {
        val c = canvasNow
        val k = .3f
        path.reset(); path.moveTo(x, y - r)
        path.quadTo(x + r * k, y - r * k, x + r, y); path.quadTo(x + r * k, y + r * k, x, y + r)
        path.quadTo(x - r * k, y + r * k, x - r, y); path.quadTo(x - r * k, y - r * k, x, y - r); path.close()
        fill(color); c.drawPath(path, paint); ink(); paint.strokeWidth = if (r < 8f) 2.4f else 3f; c.drawPath(path, paint)
    }

    private fun coin(x: Float, y: Float, r: Float) {
        val c = canvasNow
        fill(Theme.GOLD); c.drawCircle(x, y, r, paint)
        fill(Theme.lighten(Theme.GOLD, .35f)); c.drawCircle(x, y, r * .6f, paint)
        ink(); c.drawCircle(x, y, r, paint); c.drawCircle(x, y, r * .6f, paint)
    }

    /** The canvas being drawn on, for the shape helpers. */
    private val canvasNow: Canvas get() = current!!
    private var current: Canvas? = null

    private companion object {
        val ECLIPSE = Theme.hsv(300f, .55f, 1f)
        val LOTUS_BACK = Theme.lighten(Theme.PINK, .45f)
    }
}

/** Candidates in the tiles' candy language (see docs/icons.md): lipped flat shapes, a white gloss, on a 48 grid. */
internal class CandyLab(private val id: String) : CandyArt("lab_$id") {
    override fun picture(canvas: Canvas) {
        val c = lastCanvas!!
        paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        when (id) {
            // ---- Second wind
            "wind_wings" -> {
                // A heart on two chunky wings: one smooth swoop each, no feathers to turn to mush.
                for (side in listOf(-1f, 1f)) wing2(24f + side * 9f, 24f, side)
                lipped(Theme.WHITE) { heart(24f, 28f, 14f) }
                fill(Theme.PINK); heart(24f, 28.5f, 8.5f)
                shine(24f, 28f, 14f, Theme.alpha(Theme.PINK, 110))
            }
            "wind_gust" -> {
                // A second wind, literally: three white gusts curling off.
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f; paint.strokeCap = Paint.Cap.ROUND
                for (pass in 0..1) {
                    paint.color = if (pass == 0) Theme.darken(Theme.WHITE, .3f) else Theme.WHITE
                    c.save(); if (pass == 0) c.translate(0f, 2.5f)
                    path.reset(); path.moveTo(4f, 17f); path.lineTo(28f, 17f); rect.set(22f, 5f, 34f, 17f); path.arcTo(rect, 90f, -270f)
                    c.drawPath(path, paint)
                    path.reset(); path.moveTo(4f, 28f); path.lineTo(36f, 28f); rect.set(30f, 28f, 42f, 40f); path.arcTo(rect, -90f, 270f)
                    c.drawPath(path, paint)
                    c.drawLine(10f, 39f, 24f, 39f, paint)
                    c.restore()
                }
                sparkle(42f, 8f, 4.5f)
            }
            "wind_old" -> {
                for (side in listOf(-1f, 1f)) wing(24f + side * 8f, 21f, side)
                lipped(Theme.WHITE) { heart(24f, 28f, 15f) }
                fill(Theme.PINK); heart(24f, 28f, 10f)
                shine(24f, 28f, 10f, Theme.alpha(Theme.WHITE, 220))
            }
            // ---- Coal miner
            "coal_lump" -> {
                // One big glossy lump of coal, catching the light.
                coal(Path(), 9f, 30f, 15f, 13f, 29f, 7f, 40f, 16f, 42f, 33f, 30f, 42f, 13f, 41f)
                fill(COAL_MID); shape(9.5f, 29.5f, 15f, 13.5f, 27f, 21f, 21f, 33f)
                fill(COAL_TOP); shape(15f, 13f, 29f, 7.5f, 39.5f, 16f, 27f, 21f)
                line(19f, 13.5f, 27f, 10f, Theme.alpha(Theme.WHITE, 200), 2.6f)
                sparkle(41f, 6f, 5f); sparkle(6f, 41f, 3.6f)
            }
            "coal_helmet" -> {
                // The miner's helmet, its lamp lit.
                lipped(Theme.WHITE) { rect.set(8f, 9f, 40f, 45f); c.drawArc(rect, 180f, 180f, true, paint) }
                lipped(Theme.WHITE) { round(4f, 26f, 44f, 33f, 3.5f) }
                fill(Theme.ORANGE); c.save(); rect.set(8f, 9f, 40f, 45f); path.reset(); path.addArc(rect, 180f, 180f); path.close(); c.clipPath(path)
                c.drawRect(21f, 8f, 27f, 28f, paint); c.restore()
                disc(24f, 21f, 7f, Theme.INK)
                fill(Theme.YELLOW); c.drawCircle(24f, 21f, 4.6f, paint)
                fill(Theme.alpha(Theme.WHITE, 230)); c.drawCircle(22.5f, 19.5f, 1.6f, paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.6f; paint.color = Theme.alpha(Theme.WHITE, 200)
                rect.set(12f, 13f, 36f, 41f); c.drawArc(rect, 200f, 40f, false, paint)
            }
            "coal_old" -> {
                lipped(0xFF3C4258.toInt()) { shape(8f, 32f, 16f, 22f, 29f, 20f, 40f, 30f, 36f, 42f, 13f, 43f) }
                fill(0xFF5B6380.toInt()); shape(16f, 22f, 29f, 20f, 26f, 30f, 14f, 31f)
                line(13f, 6f, 30f, 25f, 0xFFB07A4A.toInt(), 4.5f)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f; paint.color = 0xFFD5DCEC.toInt()
                path.reset(); path.moveTo(5f, 14f); path.quadTo(13f, 3f, 24f, 4f); c.drawPath(path, paint)
            }
            // ---- Bouncer
            "bounce_spring" -> {
                // A fat spring, squashed and ready.
                lipped(Theme.PINK) { round(9f, 38f, 39f, 44f, 3f) }
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f
                for (pass in 0..1) {
                    paint.color = if (pass == 0) Theme.darken(Theme.WHITE, .3f) else Theme.WHITE
                    val dy = if (pass == 0) 2.5f else 0f
                    path.reset(); path.moveTo(15f, 36f + dy)
                    for ((k, y) in listOf(31f, 26f, 21f, 16f).withIndex()) path.lineTo(if (k % 2 == 0) 33f else 15f, y + dy)
                    c.drawPath(path, paint)
                }
                lipped(Theme.PINK) { round(9f, 9f, 39f, 15f, 3f) }
                sparkle(41f, 4f, 4f); sparkle(7f, 4f, 3f)
            }
            "bounce_zigzag" -> {
                // Wall to wall and back again.
                lipped(Theme.PINK) { round(2f, 3f, 9f, 44f, 3f) }
                lipped(Theme.PINK) { round(39f, 3f, 46f, 44f, 3f) }
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 4.5f
                for (pass in 0..1) {
                    paint.color = if (pass == 0) Theme.alpha(Theme.INK, 60) else Theme.WHITE
                    val dy = if (pass == 0) 2f else 0f
                    path.reset(); path.moveTo(14f, 44f + dy); path.lineTo(34f, 34f + dy); path.lineTo(14f, 24f + dy); path.lineTo(26f, 17f + dy)
                    c.drawPath(path, paint)
                }
                disc(30f, 13f, 6.5f, Theme.BERRY)
            }
            "bounce_old" -> {
                fill(Theme.darken(Theme.PINK, .3f)); round(36f, 5.5f, 45f, 46f, 3f)
                fill(Theme.PINK); round(36f, 3f, 45f, 43.5f, 3f)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 5.5f
                for (pass in 0..1) {
                    paint.color = if (pass == 0) Theme.alpha(Theme.INK, 70) else Theme.WHITE
                    val dy = if (pass == 0) 2f else 0f
                    path.reset(); path.moveTo(5f, 8f + dy); path.lineTo(31f, 23f + dy); path.lineTo(7f, 38f + dy)
                    path.moveTo(6f, 29f + dy); path.lineTo(7f, 38f + dy); path.lineTo(16f, 39f + dy)
                    c.drawPath(path, paint)
                }
            }
        }
    }

    /** A lump of coal: a rounded polygon on its lip. */
    private fun coal(out: Path, vararg p: Float) {
        rounded(out, 3f, *p)
        lipped(COAL) { lastCanvas!!.drawPath(out, paint) }
    }

    /** A chunky candy heart [r] wide each side of [x]: two round lobes on a rounded point. */
    private fun heart(x: Float, y: Float, r: Float) {
        val side = 2f * r / 1.7071f
        val bottom = y + .914f * r
        val q = side / 1.4142f
        path.reset()
        path.moveTo(x, bottom); path.lineTo(x - q, bottom - q); path.lineTo(x, bottom - 2f * q); path.lineTo(x + q, bottom - q); path.close()
        val lobes = Path().apply {
            addCircle(x - q / 2f, bottom - 1.5f * q, side / 2f, Path.Direction.CW)
            addCircle(x + q / 2f, bottom - 1.5f * q, side / 2f, Path.Direction.CW)
        }
        path.op(lobes, Path.Op.UNION)
        lastCanvas!!.drawPath(path, paint)
    }

    private fun shine(x: Float, y: Float, r: Float, color: Int) {
        val side = 2f * r / 1.7071f; val q = side / 1.4142f
        val cx = x - q / 2f; val cy = y + .914f * r - 1.5f * q; val rr = side / 2f * .62f
        paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(2.6f, r * .16f); paint.color = color
        rect.set(cx - rr, cy - rr, cx + rr, cy + rr); lastCanvas!!.drawArc(rect, 190f, 75f, false, paint)
    }

    /** The old three-feather wing. */
    private fun wing(x: Float, y: Float, side: Float) {
        val c = lastCanvas!!
        val shape = Path().apply { addOval(RectF(x + (if (side < 0) -12f else 0f), y - 6f, x + (if (side < 0) 0f else 12f), y + 5f), Path.Direction.CW) }
        val m = Matrix()
        for ((k, len) in listOf(19f, 16f, 12f).withIndex()) {
            val h = 4.2f
            val f = Path().apply { addRoundRect(RectF(if (side < 0) x - len else x, y - h, if (side < 0) x else x + len, y + h), h, h, Path.Direction.CW) }
            m.setRotate(side * (-62f + k * 24f), x, y); f.transform(m)
            shape.op(f, Path.Op.UNION)
        }
        fill(Theme.darken(Theme.WHITE, .3f)); c.save(); c.translate(0f, 2.5f); c.drawPath(shape, paint); c.restore()
        fill(Theme.WHITE); c.drawPath(shape, paint)
    }

    /** A chunky wing: two fat capsules fused into one swoop, raised on the [side] of ([x], [y]). */
    private fun wing2(x: Float, y: Float, side: Float) {
        val c = lastCanvas!!
        val shape = Path()
        val m = Matrix()
        for ((angle, len, h) in listOf(Triple(-48f, 18f, 5.5f), Triple(-14f, 14f, 5f))) {
            val f = Path().apply { addRoundRect(RectF(if (side < 0) x - len else x, y - h, if (side < 0) x else x + len, y + h), h, h, Path.Direction.CW) }
            m.setRotate(side * angle, x, y); f.transform(m)
            shape.op(f, Path.Op.UNION)
        }
        fill(Theme.darken(Theme.WHITE, .3f)); c.save(); c.translate(0f, 2.5f); c.drawPath(shape, paint); c.restore()
        fill(Theme.WHITE); c.drawPath(shape, paint)
    }

    private companion object {
        const val COAL = 0xFF3C4258.toInt()
        const val COAL_MID = 0xFF4A5170.toInt()
        const val COAL_TOP = 0xFF5B6380.toInt()
    }
}
