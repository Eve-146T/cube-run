package cube.run.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import cube.run.GameActivity
import cube.run.R
import cube.run.core.Haptics
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.core.VoidBeats
import cube.run.core.PhysicalAction
import cube.run.data.Settings
import cube.run.data.Progress
import cube.run.data.Achievements
import cube.run.data.UpdateNotes
import cube.run.ui.Anim.move

/**
 * Everything drawn over the 3D surface: the [MainMenu] before a run; the
 * in-run HUD (score, this run's coin haul, boxes, bubble stock, the pause
 * chip, the BOOST button); and the pages it hosts — [ShopView],
 * [WardrobeView], [SectionsView], the [PauseSheet] and the [RunOverFlow].
 * Must only be touched from the UI thread (GameHostSession marshals for you).
 */
@SuppressLint("SetTextI18n", "ViewConstructor")
class Hud(private val activity: Activity, openingEntrance: Boolean = false, returningToMenu: Boolean = false,
          thawing: Boolean = false /* the app opened on a run kept for later: no menu (see showResumePrompt) */) : FrameLayout(activity) {

    /** Animated overlays can grow into any part of the game window between layouts. */
    override fun gatherTransparentRegion(region: android.graphics.Region?): Boolean {
        // SurfaceView's transparent-region optimization otherwise punches holes
        // using the pill's small entrance bounds and clips it as it grows. Keep
        // the HUD in normal alpha composition for the entire animation.
        if (region != null) {
            val location = IntArray(2)
            getLocationInWindow(location)
            region.op(location[0], location[1], location[0] + width, location[1] + height, android.graphics.Region.Op.DIFFERENCE)
        }
        return false
    }

    companion object {
        private val WARM_PAGES = listOf("settings", "achievements", "wardrobe")
        private val WARM_WITH_SECTIONS = listOf("settings", "sections", "achievements", "wardrobe")
        /** Intent extra: begin the run on the first frame (RESTART). */
        const val EXTRA_AUTOSTART = "autostart"
        const val EXTRA_IDLE_BOT = "idle_bot"
    }

    private val kit = UiKit(activity)
    private fun dp(v: Float) = kit.dp(v)
    private fun dpf(v: Float) = kit.dpf(v)

    // ---- in-run HUD
    private val scoreText = kit.stageText("0", 60f, stroke = 7f)
    private val haul = kit.iconPill(CoinIcon(), "0", Theme.INK, 18f, Theme.WHITE)
    private val boxes = kit.iconPill(GiftIcon(), "", Theme.INK, 18f, Theme.LAVENDER).apply { visibility = GONE }
    private val bubbles = kit.iconPill(BubbleIcon(), "", Theme.INK, 18f, Theme.lighten(Theme.CYAN, 0.55f)).apply { visibility = GONE }
    private val pauseChip = kit.chip(R.drawable.ic_pause, Theme.WHITE, Theme.INK, activity.getString(R.string.cd_pause)) { pause() }.apply { visibility = GONE }
    private var boost: BoostArrows? = null
    private var safeTop = 0
    private var safeBottom = 0
    private val uncovered = Uncovered(this)
    private val bonusVisited = ArrayList<Int>()
    private val topBox = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false; clipToPadding = false
        visibility = GONE
        addView(scoreText)
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipChildren = false; clipToPadding = false
            addView(haul)
            addView(boxes, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8f) })
            addView(bubbles, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8f) })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = -dp(4f) })
    }

    private var runCoins = 0
    private var score = 0
    private var best = 0
    private var world = ""
    private var runStarted = false
    private var runPauseResumes = 0
    private var page: Page? = null
    private var preparedShop: ShopView? = null
    private var closedShop: ShopView? = null
    private data class CachedPage(val view: Page, val key: List<Any>, var painted: Boolean = false)
    private val cachedPages = LinkedHashMap<String, CachedPage>()
    private val cachePreferences = listOf("progress", "settings", "scores").map {
        activity.getSharedPreferences(it, Context.MODE_PRIVATE)
    }
    private val cacheChanges = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> scheduleShopPreparation() }
    private val preparePages = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || (page != null && page !is SettingsView) || languageSheet != null || updateNotes != null || runStarted || runOver != null) return
            if (afterUpdateNotesEntrance(this)) return
            if (width == 0 || height == 0) { postOnAnimation(this); return }
            // One warm-up step per frame in all: the shop goes first, the pages wait for it.
            if (shopPreparing()) { postOnAnimation(this); return }
            for (name in if (warmSections) WARM_WITH_SECTIONS else WARM_PAGES) {
                val key = pageCacheKey(name)
                val old = cachedPages[name]
                if (old != null && old.view === page) continue
                if (old == null || old.key != key) {
                    old?.let { removeView(it.view) }
                    val fresh = newCachedPage(name).apply { prepareInstantNavigation() }
                    cachedPages[name] = CachedPage(fresh, key)
                    addView(fresh, 0, LayoutParams(-1, -1))
                    rootWindowInsets?.let { fresh.dispatchApplyWindowInsets(it) }
                    postOnAnimation(this)
                    return // One page per frame; never construct them all in a tap handler.
                }
                (old.view as? AchievementsView)?.prepareContent()
                if (!old.painted && !old.view.isLayoutRequested && old.view.width > 0 && old.view.height > 0 &&
                    (old.view !is AchievementsView || old.view.contentReady) &&
                    (old.view !is SectionsView || old.view.contentReady)) {
                    if (old.view is AchievementsView && !old.view.preparePainting()) {
                        postOnAnimation(this)
                        return
                    }
                    if (old.view is SectionsView && !old.view.preparePainting()) { postOnAnimation(this); return }
                    // Interactive settings redraw small controls, not a full-screen texture.
                    if (old.view is SettingsView) { if (!old.view.warmControls()) { postOnAnimation(this); return } }
                    else {
                        old.view.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        old.view.buildLayer()
                        // Warm the explorer's drawing once; scrolling and folding reuse it.
                        if (old.view is SectionsView) old.view.setLayerType(View.LAYER_TYPE_NONE, null)
                    }
                    old.painted = true
                    postOnAnimation(this)
                    return
                }
            }
            if (cachedPages.values.any { !it.painted && it.view !== page }) postOnAnimation(this)
        }
    }
    private var opening = openingEntrance
    private val prepareShop = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || page != null || languageSheet != null || updateNotes != null || runStarted || runOver != null) return
            if (afterUpdateNotesEntrance(this)) return
            if (width == 0 || height == 0) { postOnAnimation(this); return }
            if (preparedShop?.isCurrent() != true) {
                preparedShop?.let { removeView(it) }
                // Reuse the card tree a short visit just closed instead of rebuilding it.
                val reused = closedShop?.takeIf { it.isCurrent() }
                closedShop = null
                preparedShop = (reused ?: newShop()).also(::attachPrepared)
                postOnAnimation(this)
            } else if (preparedShop?.warmNavigation() == false) postOnAnimation(this)
        }
    }
    private fun shopPreparing() = page == null && preparedShop?.let { !it.isCurrent() || !it.warm } ?: true

    /** Park a shop hidden behind the menu, laid out for an animated entrance ([prepareShop] paints it a card per frame). */
    private fun attachPrepared(shop: ShopView) {
        shop.prepareAnimatedNavigation()
        addView(shop, 0, LayoutParams(-1, -1))
        rootWindowInsets?.let { shop.dispatchApplyWindowInsets(it) }
        shop.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        shop.layout(0, 0, width, height)
    }
    private var languageSheet: LanguageSheet? = null
    private var updateNotes: UpdateNotesSheet? = null
    private var preparedLanguages: LanguageSheet? = null
    private val prepareSettingsMenus = Runnable {
        if (isAttachedToWindow && !runStarted && preparedLanguages == null) {
            preparedLanguages = newLanguageSheet().apply { prepareNavigation() }
            addView(preparedLanguages, 0, LayoutParams(-1, -1))
            preparedLanguages?.requestApplyInsets()
        }
    }
    private var pauseSheet: PauseSheet? = null
    private var runOver: RunOverFlow? = null
    private val hardwareNavigation = HardwareNavigation()
    private var voidPurchase: VoidShowOverlay? = null
    /** A mystery box bought in the shop, opening on the gift stage exactly as the boxes after a run do. */
    private var shopGift: RunOverFlow? = null
    private val achievementToast = AchievementToast(activity, kit)
    private val jackpotCounter = JackpotCounter(activity, kit, { haulCentre() }) { showing ->
        // the BOOST chevrons stand aside while the jackpot plays
        boost?.move()?.alpha(if (showing) 0f else 1f)?.setDuration(220)?.start()
    }
    /** A kept run reopens frozen with no menu: menu awards wait until a menu is back. */
    private var menuHeld = thawing
    private val pollAchievements = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if (runStarted) {
                if (runOver == null && pauseSheet == null) achievementToast.enqueue(Achievements.drainUnlocks())
            } else {
                // Menus: a purchase, a haptics toggle, a wardrobe unlock. Not over the launch shot,
                // a restart's pause card or the void's show: their awards wait until they are over.
                val shown = !opening && !menuHeld && voidPurchase == null && pauseSheet == null && restartBlocker == null
                achievementToast.setMenuActive(shown)
                if (shown) achievementToast.enqueue(Achievements.drainUnlocks())
            }
            postDelayed(this, 500)
        }
    }
    private val menu: MainMenu = MainMenu(activity, kit, { openShop() }, { openWardrobe() }, { openSettings() },
        openAchievements = { openAchievements() }, openingEntrance = openingEntrance,
        returningToMenu = returningToMenu)

    /** One launch clock owns the fade. Controls are laid out at their final positions from frame one. */
    fun setOpeningProgress(amount: Float) {
        alpha = amount
        if (amount >= 1f) {
            menu.finishOpeningEntrance()
            if (opening) {
                opening = false; scheduleShopPreparation()
                // Once the menu has settled: the first launch after an update says what changed.
                // Its tiles are painted off the main thread meanwhile, so the card's first frame stays light.
                updateNotesDue = UpdateNotes.due(activity)
                if (updateNotesDue) UpdateNotesArt.prepare(activity, kit.dp(UpdateNotesSheet.TILE_DP))
                postDelayed({
                    if (isAttachedToWindow && !runStarted && page == null && languageSheet == null && UpdateNotes.takeUnseen(activity)) openUpdateNotes()
                    updateNotesDue = false
                }, 420)
            }
        }
    }
    init {
        isClickable = false
        isFocusable = false
        clipChildren = false; clipToPadding = false
        addView(menu, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (thawing) menu.hideInstant()
        addView(topBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(44f) })
        addView(pauseChip, LayoutParams(dp(48f), dp(52f)).apply { gravity = Gravity.TOP or Gravity.END; topMargin = dp(48f); marginEnd = dp(14f) })
        addView(achievementToast, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM; bottomMargin = dp(32f); leftMargin = dp(22f); rightMargin = dp(22f)
        })
        // Pages are added above it later; raised, it draws over them (it takes no touches and casts no shadow).
        achievementToast.translationZ = dpf(8f)
        addView(jackpotCounter, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setBubbles(Progress.bubbles)
        setOnApplyWindowInsetsListener { _, insets ->
            val (l, t, r, b) = insetsOf(insets)
            safeTop = t; safeBottom = b
            val endInset = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) l else r
            (topBox.layoutParams as LayoutParams).topMargin = maxOf(dp(44f), t + dp(6f))
            (pauseChip.layoutParams as LayoutParams).apply { topMargin = maxOf(dp(48f), t + dp(10f)); marginEnd = dp(14f) + endInset }
            topBox.requestLayout(); pauseChip.requestLayout()
            (achievementToast.layoutParams as LayoutParams).bottomMargin = dp(32f) + b
            insets
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val (_, safeTop, _, safeBottom) = uncovered.of(intArrayOf(0, safeTop, 0, safeBottom))
        val compact = CompactLayout.uses(this, MeasureSpec.getSize(heightMeasureSpec), safeTop, safeBottom)
        val size = if (compact) 32f else 60f
        val pixels = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, size, resources.displayMetrics)
        if (scoreText.textSize != pixels) scoreText.textSize = size
        (topBox.layoutParams as LayoutParams).topMargin = maxOf(dp(if (compact) 4f else 44f), safeTop + dp(6f))
        (pauseChip.layoutParams as LayoutParams).topMargin = maxOf(dp(if (compact) 8f else 48f), safeTop + dp(10f))
        boost?.layoutParams?.let { params ->
            params as LayoutParams
            params.width = dp(if (compact) 56f else 84f)
            params.height = dp(if (compact) 96f else 160f)
            params.topMargin = maxOf(dp(if (compact) 100f else 116f), safeTop + dp(if (compact) 98f else 110f))
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    // ------------------------------------------------------------- pages

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        cachePreferences.forEach { it.registerOnSharedPreferenceChangeListener(cacheChanges) }
        schedulePagePreparation()
        scheduleShopPreparation()
        removeCallbacks(pollAchievements); postDelayed(pollAchievements, 500)
    }

    fun settleLanguageTransition() {
        menu.settleLanguageTransition()
        languageSheet?.settleEntrance()
    }

    /** A language change rebuilds the HUD: it comes back on the settings page, the language sheet still open. */
    fun showLanguagesAfterChange() {
        openSettings()
        openLanguages()
        settleLanguageTransition()
    }

    fun resumeLanguageIdle() = menu.resumeLanguageIdle()

    override fun onDetachedFromWindow() {
        clearHardwareFocus()
        removeCallbacks(prepareShop)
        removeCallbacks(preparePages)
        removeCallbacks(prepareSettingsMenus)
        cachePreferences.forEach { it.unregisterOnSharedPreferenceChangeListener(cacheChanges) }
        cachedPages.values.forEach { it.painted = false }
        removeCallbacks(pollAchievements)
        preparedShop?.let { removeView(it) }; preparedShop = null; closedShop = null
        voidPurchase = null
        shopGift = null
        super.onDetachedFromWindow()
    }

    /** The update card is about to open: background warm-up waits for it too. */
    private var updateNotesDue = false

    /**
     * The update card's entrance owns the frames: warming pages before or behind it stuttered
     * it (a 100+ ms page build just as it opened, another mid-entrance). Retries [r] once it has played.
     */
    private fun afterUpdateNotesEntrance(r: Runnable): Boolean {
        val left = if (updateNotesDue) 200L else updateNotes?.entranceLeftMs() ?: 0L
        if (left > 0L) postDelayed(r, left)
        return left > 0L
    }

    private fun scheduleShopPreparation() {
        removeCallbacks(prepareShop)
        // Let the navigation response paint before warming a large shop tree.
        postDelayed(prepareShop, 180)
        schedulePagePreparation()
    }

    private fun schedulePagePreparation() {
        removeCallbacks(preparePages)
        if (isAttachedToWindow) postDelayed(preparePages, 160)
        removeCallbacks(prepareSettingsMenus)
        if (isAttachedToWindow) postOnAnimation(prepareSettingsMenus)
    }

    private fun pageCacheKey(name: String): List<Any> = when (name) {
        // Settings refreshes its live values on show. Gameplay and slider changes
        // must never discard its controls or the already-laid-out language menu.
        "settings" -> emptyList()
        "sections" -> emptyList()
        "wardrobe" -> listOf(Progress.coalAlchemyRevealed, Progress.coins, Progress.skin, Progress.bubbleSkin, Progress.trail,
            Progress.ownedSkins, Progress.ownedBubbleSkins, Progress.ownedTrails, (0..2).map(Progress::shards), Progress.voidPurchases)
        else -> listOf(
            Progress.coalAlchemyRevealed, Progress.coins, Progress.bubbles, Progress.skin, Progress.bubbleSkin, Progress.trail,
            Progress.ownedSkins, Progress.ownedBubbleSkins, Progress.ownedTrails, Progress.achievementsUnlocked,
            (0..2).map(Progress::shards), Progress.voidPurchases, Achievements.snapshot(), Settings.devMode,
        )
    }

    private fun newCachedPage(name: String): Page = when (name) {
        "achievements" -> AchievementsView(activity, kit, preparing = true,
            canPrepareOffscreen = { !runStarted && runOver == null && updateNotes == null && languageSheet == null }) { closed() }
        "wardrobe" -> WardrobeView(activity, kit) { closed() }
        "settings" -> SettingsView(activity, kit, openLanguages = { openLanguages() }, openSections = { openSectionsFromSettings() },
            openUpdateNotes = { openUpdateNotes() }, devChanged = { menu.pulseBank() }, openStats = { openStats() }) { closed() }
        else -> SectionsView(activity, kit, reloadMenu = { relaunch(autoStart = false) }) { closed() }
    }

    private fun openCached(name: String) {
        if (pageOpen()) return
        clearHardwareFocus()
        val key = pageCacheKey(name)
        var cached = cachedPages[name]
        if (cached == null || cached.key != key) {
            cached?.let { removeView(it.view) }
            val fresh = newCachedPage(name).apply { prepareInstantNavigation() }
            cached = CachedPage(fresh, key)
            cachedPages[name] = cached
            addView(fresh, 0, LayoutParams(-1, -1))
        }
        Stage.homeScreen = false
        page = cached.view
        menu.hideInstant()
        cached.view.bringToFront()
        cached.view.showPrepared()
        schedulePagePreparation()
    }

    /** System Back navigates out of the stores and the settings page. */
    fun navigateBack() {
        if (restartBlocker != null) return
        updateNotes?.let { it.dismiss(); return }
        languageSheet?.let { it.dismiss(); return }
        statsPage?.let { it.navigateBack(); return }
        if (runStarted || pauseSheet != null || runOver != null) return
        if (voidPurchase != null || shopGift != null) return // keep a purchased presentation intact
        val current = page
        if (current is ShopView || current is WardrobeView || current is AchievementsView || current is SettingsView) current.navigateBack()
    }

    private fun pageOpen() = page != null || languageSheet != null || updateNotes != null || runStarted

    fun clearHardwareFocus() = hardwareNavigation.clear()

    /** Return false only when the GL game should receive this action. */
    fun handlePhysicalAction(action: PhysicalAction): Boolean {
        if (restartBlocker != null) return true
        if (resumePrompt != null) { // one way on, nothing else
            if (action == PhysicalAction.CONFIRM) resumeFromPrompt()
            return true
        }
        if (opening) return false
        if (action == PhysicalAction.BACK || action == PhysicalAction.PAUSE) {
            clearHardwareFocus()
            when {
                pauseSheet != null -> pauseSheet?.dismiss()
                updateNotes != null -> updateNotes?.dismiss()
                languageSheet != null -> languageSheet?.dismiss()
                statsPage != null -> statsPage?.navigateBack()
                shopGift != null -> Unit // the box is already paid for: it opens, as after a run
                page != null -> page?.navigateBack()
                runOver == null -> pause()
            }
            return true
        }
        (runOver ?: shopGift)?.let {
            if (action == PhysicalAction.CONFIRM) it.confirm()
            return true
        }
        val scope = pauseSheet ?: updateNotes ?: languageSheet ?: statsPage ?: page ?: if (!runStarted) menu else null
        if (scope != null) {
            if (action.swipe != null) hardwareNavigation.move(scope, action, if (scope === menu) menu.startControl else null)
            if (action == PhysicalAction.CONFIRM) {
                val target = hardwareNavigation.target(scope)
                if (scope === menu && (target == null || target === menu.startControl)) {
                    clearHardwareFocus()
                    return false
                }
                if (target != null) target.performClick()
                else if (pauseSheet != null) pauseSheet?.dismiss()
                else if (updateNotes != null) updateNotes?.dismiss()
                else hardwareNavigation.move(scope, PhysicalAction.DOWN)
            }
            return true
        }
        if (action == PhysicalAction.BOOST) { boost?.performClick(); return true }
        return false
    }

    private fun open(p: Page) {
        clearHardwareFocus()
        Stage.homeScreen = false
        page = p
        menu.setShown(false)
        addView(p, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun closed() {
        clearHardwareFocus()
        Stage.homeScreen = true
        page = null
        menu.showInstant()
        setBubbles(Progress.bubbles)
        scheduleShopPreparation()
    }

    private fun newShop(): ShopView {
        lateinit var shop: ShopView
        shop = ShopView(activity, kit, menu.shopBalance, menu::setShopProgress,
            onVoidPurchase = ::showVoidPurchase,
            onGiftPurchase = ::showShopGift,
            onProgressReset = ::refreshAfterProgressReset) {
            clearHardwareFocus()
            page = null
            menu.finishShop()
            Progress.shopClosed()
            Stage.homeScreen = true
            setBubbles(Progress.bubbles)
            // Keep the expensive card tree for the next visit, but re-attach it in the
            // delayed preparation so Back does not pay for it. Purchases and changes
            // to progress still invalidate it through isCurrent().
            closedShop = shop.takeIf { it.isCurrent() }
            scheduleShopPreparation()
        }
        return shop
    }

    /** Reset the visible caches too, so closing the developer shop shows a fresh game. */
    private fun refreshAfterProgressReset() {
        removeCallbacks(prepareShop)
        preparedShop?.let { removeView(it) }; preparedShop = null; closedShop = null
        achievementToast.reset()
        jackpotCounter.reset()
        bonusVisited.clear()
        score = 0; scoreText.text = "0"; resetScoreBoost()
        runCoins = 0; kit.labelOf(haul).text = "0"
        kit.labelOf(boxes).text = "×0"; boxes.visibility = GONE
        setBest(0)
        setBubbleCooldown(0)
        setBubbles(Progress.bubbles)
        menu.refresh()
        Anim.repaint(this)
    }

    /** The language sheet opens over the settings page. */
    private fun openLanguages() {
        if (languageSheet != null || runStarted || page !is SettingsView) return
        clearHardwareFocus()
        Stage.homeScreen = false
        removeCallbacks(prepareShop)
        val sheet = preparedLanguages ?: newLanguageSheet().apply {
            prepareNavigation()
            this@Hud.addView(this, LayoutParams(-1, -1))
            preparedLanguages = this
        }
        languageSheet = sheet
        sheet.bringToFront()
        sheet.showPrepared()
    }

    private fun newLanguageSheet() = LanguageSheet(activity, kit, { code ->
        (activity as GameActivity).changeLanguage(code)
    }, {
        languageSheet = null
        Stage.homeScreen = page == null
        scheduleShopPreparation()
    })

    /** "In this update" over the menu (after an update) or over the settings page. */
    /** Lifetime stats, over Settings; Back returns to it. */
    private var statsPage: StatsView? = null
    private fun openStats() {
        if (statsPage != null || runStarted) return
        clearHardwareFocus()
        cube.run.data.Stats.flush()
        statsPage = StatsView(activity, kit) {
            statsPage = null
            clearHardwareFocus()
        }.also { addView(it, LayoutParams(-1, -1)); rootWindowInsets?.let { insets -> it.dispatchApplyWindowInsets(insets) } }
    }

    private fun openUpdateNotes() {
        if (updateNotes != null || runStarted || languageSheet != null) return
        clearHardwareFocus()
        Stage.homeScreen = false
        updateNotes = UpdateNotesSheet(activity, kit) {
            updateNotes = null
            clearHardwareFocus()
            Stage.homeScreen = page == null
            if (Stage.homeScreen) scheduleShopPreparation()
        }.also { addView(it, LayoutParams(-1, -1)) }
    }

    private fun openShop() {
        if (pageOpen()) return
        clearHardwareFocus()
        Progress.shopOpened()
        Stage.homeScreen = false
        removeCallbacks(prepareShop)
        // A shop closed moments ago may not be re-attached yet; attaching it still beats a rebuild.
        val ready = preparedShop?.takeIf { it.isCurrent() }
            ?: closedShop?.takeIf { it.isCurrent() }?.also { preparedShop?.let(::removeView); attachPrepared(it) }
        closedShop = null
        if (ready == null) preparedShop?.let { removeView(it) }
        val shop = ready ?: newShop()
        preparedShop = null
        menu.beginShop()
        page = shop
        if (ready != null) { shop.bringToFront(); shop.showAnimatedPrepared() }
        else addView(shop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        menu.bringToFront() // corner controls return above the sheet instead of flashing out from beneath it
    }
    private fun openWardrobe() = openCached("wardrobe")
    private fun openSettings() {
        // The section explorer opens only from Settings' debug card: warm it once that is in reach,
        // not during launch, where painting its hundreds of rows held up the menu's first seconds.
        // It starts after Settings' own entrance has played.
        if (cube.run.BuildConfig.DEBUG && !warmSections) {
            warmSections = true
            removeCallbacks(preparePages); postDelayed(preparePages, 600)
        }
        openCached("settings")
    }
    private var warmSections = false

    /** Debug: the section explorer replaces the settings page (its Back returns to the menu). */
    private fun openSectionsFromSettings() {
        // Both pages are cached. Replace Settings directly so the menu and its GL scene
        // are never resumed and hidden again in the same tap handler.
        (page as? SettingsView)?.let { it.visibility = INVISIBLE; page = null }
        openCached("sections")
    }
    private fun openAchievements() {
        if (Progress.achievementsUnlocked) openCached("achievements")
    }

    /**
     * The void takes its offering on the 3D stage (game.stage.VoidShow): the shop page drops
     * away so the show has the whole screen, only the bank stays up (its coins pour into the
     * hole), and the page rises back, already showing the next offering, when the show says so.
     */
    private fun showVoidPurchase(onCovered: () -> Unit, onFinished: () -> Unit) {
        if (voidPurchase != null) return
        val shop = page as? ShopView
        val oldShopAccessibility = shop?.importantForAccessibility
        val oldMenuAccessibility = menu.importantForAccessibility
        shop?.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        menu.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        centreOf(menu.shopBalance).let { at ->
            Stage.voidCoinX = at.x / width.coerceAtLeast(1); Stage.voidCoinY = at.y / height.coerceAtLeast(1)
        }
        // A beat for the press to land where you tapped, then the sheet drops away.
        shop?.stepAside(away = true)
        lateinit var fx: VoidShowOverlay
        val line = activity.gameText(Progress.voidLine)
        Stage.voidSpeechSeconds = VoidBeats.speakSeconds(line.length)
        fx = VoidShowOverlay(activity, kit, line, onReturn = {
            onCovered() // the next offering is in place before the page comes back
            shop?.stepAside(away = false)
        }, onEnd = {
            if (voidPurchase === fx) {
                voidPurchase = null
                removeView(fx)
                shop?.stepAside(away = false, instant = true)
                shop?.importantForAccessibility = oldShopAccessibility ?: IMPORTANT_FOR_ACCESSIBILITY_AUTO
                menu.importantForAccessibility = oldMenuAccessibility
                onFinished()
                Anim.repaint(this@Hud)
            }
        })
        voidPurchase = fx
        addView(fx, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // The stage starts as the sheet starts to move, so the camera never drags the cube under it.
        postDelayed({ if (voidPurchase === fx) Stage.voidRequests.incrementAndGet() }, 120)
    }

    /**
     * A mystery box bought in the shop is opened the way the boxes after a run are, with the same
     * page (RunOverFlow's boxes) on the same 3D gift stage (game.stage.GiftStage): the shop steps
     * away for it, and comes back once the prize has been seen. [onFinished] runs as it returns.
     */
    private fun showShopGift(onFinished: () -> Unit) {
        val shop = page as? ShopView
        if (shopGift != null || shop == null) { onFinished(); return }
        clearHardwareFocus()
        val bank = menu.shopBalance
        val hidden = listOf<View>(shop, bank)
        hidden.forEach { v -> v.animate().cancel(); v.animate().alpha(0f).setDuration(160).setUpdateListener { Anim.repaintWindow(this) }.start() }
        lateinit var flow: RunOverFlow
        flow = RunOverFlow(activity, kit, 0, best, false, 0, 1, world, emptyList(), giftsOnly = true,
            onRestart = {}, onMenu = {
                if (shopGift !== flow) return@RunOverFlow
                shopGift = null
                flow.inert = true
                Stage.mode = Stage.SHOP // the showroom comes back around the cube
                flow.move().alpha(0f).setDuration(200).withEndAction { removeView(flow) }.start()
                kit.labelOf(bank).text = Progress.coins.toString() // a coin prize is in the bank already
                hidden.forEach { v -> v.animate().cancel(); v.animate().alpha(1f).setDuration(220).setUpdateListener { Anim.repaintWindow(this) }.start() }
                onFinished()
            })
        shopGift = flow
        addView(flow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun centreOf(v: View): android.graphics.PointF {
        val host = IntArray(2); val at = IntArray(2)
        getLocationInWindow(host); v.getLocationInWindow(at)
        return android.graphics.PointF(at[0] - host[0] + v.width / 2f, at[1] - host[1] + v.height / 2f)
    }

    // ------------------------------------------------------------- HUD values

    fun setBest(best: Int) {
        this.best = best
        menu.setBest(best)
    }

    fun setWorld(name: String) { world = name }

    /** Entered a bonus world (or left one: -1). Remembered for the results. */
    fun setBonus(id: Int) { if (id >= 0 && id !in bonusVisited) bonusVisited.add(id) }

    /** Coins collected this run: the counter pops on each pickup. */
    fun setRunCoins(v: Int) {
        val jump = v - runCoins >= 1000 // a jackpot landing in the pill gets a real pop
        runCoins = v
        kit.labelOf(haul).text = number(v)
        if (jump) Anim.pulse(haul, 1.45f, 320) else Anim.pulse(haul, 1.18f, 160)
    }

    /** The 3D jackpot show began: its counter rolls the win into the haul, which updates when it lands. */
    fun showJackpot(amount: Int) {
        if (!runStarted || runOver != null || amount <= 0) return
        jackpotCounter.show()
    }

    private val haulAt = IntArray(2)
    private val hudAt = IntArray(2)

    /** Where the counter lands: the coin pill's centre, in this view's coordinates. */
    private fun haulCentre(): android.graphics.PointF? {
        if (!haul.isLaidOut || topBox.visibility != VISIBLE) return null
        haul.getLocationInWindow(haulAt); getLocationInWindow(hudAt)
        return android.graphics.PointF(haulAt[0] - hudAt[0] + haul.width / 2f, haulAt[1] - hudAt[1] + haul.height / 2f)
    }

    fun setBoxes(n: Int) {
        kit.labelOf(boxes).text = "×$n"
        boxes.visibility = if (n > 0) VISIBLE else GONE
        Anim.pulse(boxes, 1.4f)
    }

    private var bubbleStock = 0
    private var bubbleCooldown = 0

    fun setBubbleCooldown(seconds: Int) {
        bubbleCooldown = seconds
        refreshBubbleLabel()
    }

    private fun refreshBubbleLabel() {
        kit.labelOf(bubbles).text = if (bubbleCooldown > 0) kit.ctx.getString(R.string.text_seconds, bubbleCooldown.toString()) else "×$bubbleStock"
        bubbles.alpha = if (bubbleCooldown > 0) .65f else 1f
        bubbles.visibility = if ((bubbleStock > 0 || bubbleCooldown > 0) && runStarted) VISIBLE else GONE
    }

    fun setBubbles(n: Int) {
        bubbleStock = n
        refreshBubbleLabel()
        menu.refresh()
    }

    fun setScore(v: Int) {
        score = v
        scoreText.text = v.toString()
        Anim.pulse(scoreText, 1.14f, 160)
    }

    private var scoreBoost = false
    private var scoreTint: android.animation.ValueAnimator? = null

    /** While rows score double the score glows 2× pink, with a pop as it switches on. */
    fun setScoreBoost(on: Boolean) {
        if (on == scoreBoost) return
        scoreBoost = on
        scoreTint?.cancel()
        scoreTint = android.animation.ValueAnimator.ofArgb(scoreText.currentTextColor, if (on) Theme.MULT else Theme.WHITE).apply {
            duration = 220
            addUpdateListener { scoreText.setTextColor(it.animatedValue as Int) }
            start()
        }
        if (on) Anim.pulse(scoreText, 1.3f, 240)
    }

    private fun resetScoreBoost() { scoreTint?.cancel(); scoreTint = null; scoreBoost = false; scoreText.setTextColor(Theme.WHITE) }

    /** The boost window opened or closed (GL → UI); [taps] used so far. */
    fun setBoost(open: Boolean, taps: Int, max: Int) {
        if (open) {
            val b = boost ?: BoostArrows(activity, ::dpf).also { b ->
                b.max = max
                b.setOnClickListener {
                    if (b.taps >= b.max) return@setOnClickListener
                    b.taps += 1
                    Stage.boostRequests.incrementAndGet()
                    SoundFx.play("tap", rate = 1.1f + b.taps * 0.1f); Haptics.click()
                }
                addView(b, LayoutParams(dp(84f), dp(160f)).apply { gravity = Gravity.TOP or Gravity.END; topMargin = dp(116f); marginEnd = dp(10f) })
                boost = b
                if (restartBlocker == null) Anim.popIn(b, 250, 0.4f, 420) else Anim.reset(b)
                restartBlocker?.bringToFront()
            }
            b.taps = taps
        } else {
            val b = boost ?: return
            boost = null
            b.taps = taps
            b.move().translationX(dpf(if (layoutDirection == View.LAYOUT_DIRECTION_RTL) -120f else 120f)).alpha(0f).setDuration(260).setInterpolator(Anim.ease).withEndAction {
                removeView(b)
            }.start()
        }
    }

    /** A run has begun: the menu drops away, the HUD and the pause chip pop in. */
    fun hideOptions(animate: Boolean = true) {
        if (restartBlocker != null) return // Reveal the reset HUD with the submitted new scene.
        clearHardwareFocus()
        Stage.homeScreen = false
        runStarted = true
        pausable = true
        runPauseResumes = 0
        removeCallbacks(pollAchievements)
        postDelayed(pollAchievements, 500)
        // Purchases and result-screen unlocks belong on the achievement page, not the next run.
        Achievements.drainUnlocks()
        achievementToast.reset()
        achievementToast.setRunActive(true)
        jackpotCounter.reset()
        jackpotCounter.setRunActive(true)
        page?.let { removeView(it); page = null }
        menu.hide()
        setBubbles(bubbleStock)
        if (!Progress.zenRun) { // Zen keeps no score, no haul, no stock: an empty sky
            topBox.visibility = VISIBLE
            if (animate) Anim.popIn(topBox, 120, 0.6f) else Anim.reset(topBox)
        }
        pauseChip.visibility = VISIBLE
        if (animate) Anim.popIn(pauseChip, 200, 0.5f) else Anim.reset(pauseChip)
    }

    // ------------------------------------------------------------- pause

    /** Off while a crash plays out: no pause card over the wreck. */
    private var pausable = true

    fun setPausable(on: Boolean) {
        if (pausable == on) return
        pausable = on
        if (!runStarted || runOver != null || pauseSheet != null) return
        if (on) { pauseChip.visibility = VISIBLE; Anim.popIn(pauseChip, 0, 0.6f) } else pauseChip.visibility = INVISIBLE
    }

    /** Freeze the run under the pause card. No-op unless a run is live. */
    fun pause(animate: Boolean = true) {
        if (!runStarted || !pausable || runOver != null || pauseSheet != null || resumePrompt != null) return
        clearHardwareFocus()
        Stage.paused = true
        achievementToast.setRunActive(false)
        jackpotCounter.setRunActive(false)
        pauseChip.visibility = INVISIBLE
        val sheet = PauseSheet(activity, kit,
            onResume = {
                clearHardwareFocus()
                if (animate) {
                    runPauseResumes++
                    Progress.bestMetric("nervous_tic", runPauseResumes)
                }
                pauseSheet = null
                Stage.paused = false
                achievementToast.setRunActive(true)
                jackpotCounter.setRunActive(true)
                pauseChip.visibility = VISIBLE
                Anim.popIn(pauseChip, 0, 0.6f)
            },
            onRestart = { (activity as GameActivity).restartFromPause() },
            onMenu = { relaunch(autoStart = false) },
            onResumeLater = { (activity as GameActivity).resumeLater() },
        )
        pauseSheet = sheet
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (!animate) sheet.settleEntrance()
    }

    /** The activity left the foreground mid-run (home, a call): pause so nothing is lost. */
    fun autoPause() {
        if (resumePrompt != null) return // already frozen, and its one tap is all there is
        pause(animate = false); pauseSheet?.settleEntrance()
    }

    // ------------------------------------------------------------- resume

    private var resumePrompt: View? = null
    private var resumeBreath: android.animation.ValueAnimator? = null

    /**
     * The app opened on a run kept for later: it stands frozen exactly as it was left,
     * and one tap anywhere lets it go on. Nothing else to choose here; the pause chip
     * comes back with the run.
     */
    fun showResumePrompt() {
        if (resumePrompt != null || runOver != null) return
        clearHardwareFocus()
        Stage.paused = true
        achievementToast.setRunActive(false)
        jackpotCounter.setRunActive(false)
        pauseChip.visibility = INVISIBLE
        val label = kit.stageText(activity.getString(R.string.tap_to_resume), 22f, Theme.WHITE, stroke = 3f).apply {
            letterSpacing = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 0f else 0.12f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val prompt = FrameLayout(activity).apply {
            isClickable = true
            contentDescription = activity.getString(R.string.tap_to_resume)
            tag = "resume_prompt"
            addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setOnClickListener { resumeFromPrompt() }
        }
        resumePrompt = prompt
        addView(prompt, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        resumeBreath = Anim.breathe(label, 0.55f, 1f, 750)
    }

    private fun resumeFromPrompt() {
        val prompt = resumePrompt ?: return
        resumePrompt = null
        SoundFx.play("tap"); Haptics.click()
        resumeBreath?.cancel(); resumeBreath = null
        removeView(prompt)
        Stage.paused = false
        achievementToast.setRunActive(true)
        jackpotCounter.setRunActive(true)
        pauseChip.visibility = VISIBLE
        Anim.popIn(pauseChip, 0, 0.6f)
    }

    /** The prompt's one tap (physical input, tests). */
    fun confirmResumePrompt(): Boolean { if (resumePrompt == null) return false; resumeFromPrompt(); return true }

    // ------------------------------------------------------------- run over

    /** MENU resets the live host. RESTART still launches a new run before finishing this activity. */
    private fun relaunch(autoStart: Boolean) {
        if (!autoStart) {
            (activity as GameActivity).returnToMenu()
            return
        }
        SoundFx.play("whoosh", rate = 0.8f)
        Achievements.drainUnlocks() // results awards belong on the achievement page, not over the next run's start
        activity.startActivity(Intent(activity, activity.javaClass).putExtra(EXTRA_AUTOSTART, autoStart))
        activity.finish()
    }

    private var restartBlocker: View? = null

    fun beginPauseRestart() {
        pauseSheet?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clearHardwareFocus()
        SoundFx.play("whoosh", rate = 0.8f)
        restartBlocker = View(activity).apply {
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        boost?.let { Anim.cancelTree(it); removeView(it) }; boost = null
        // Clear the old run before GL publishes the new run's score, stock and
        // boost window. The pause card still covers the surface during the reset.
        resetRunChrome(keepPauseCard = true)
    }

    fun finishPauseRestart() {
        pauseSheet?.let(::dissolve); pauseSheet = null
        restartBlocker?.let { removeView(it) }; restartBlocker = null
        hideOptions(animate = false)
    }

    /** Called after the GL thread has reset the run; the old menu and its page cache are still here. */
    fun finishMenuReturn() {
        resetRunChrome()
        menuHeld = false
        Stage.homeScreen = true
        menu.showInstant()
        scheduleShopPreparation()
    }

    private fun resetRunChrome(keepPauseCard: Boolean = false) {
        clearHardwareFocus()
        listOfNotNull(runOver, pauseSheet.takeUnless { keepPauseCard }).forEach(::dissolve)
        runOver = null
        if (!keepPauseCard) pauseSheet = null
        runStarted = false; runPauseResumes = 0; pausable = true
        page?.let { it.visibility = INVISIBLE }; page = null
        achievementToast.reset(); jackpotCounter.reset(); bonusVisited.clear()
        Anim.cancelTree(topBox); topBox.visibility = GONE; pauseChip.visibility = GONE
        setBoost(false, 0, 5)
        score = 0; scoreText.text = "0"; resetScoreBoost(); runCoins = 0; kit.labelOf(haul).text = "0"
        kit.labelOf(boxes).text = "×0"; boxes.visibility = GONE
        setBest(cube.run.data.Scores.best("cuberun"))
        setBubbleCooldown(0); setBubbles(Progress.bubbles)
    }

    /**
     * The results and the pause card stay until the scene behind them has changed, and that
     * scene reaches the screen a frame or two before the HUD's next frame does. Removed outright,
     * they flashed over the new scene; fading out, they hand over to it. Taps pass through.
     */
    private fun dissolve(v: View) {
        (v as? Sheet)?.inert = true
        (v as? RunOverFlow)?.inert = true
        v.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        v.move().alpha(0f).setDuration(160).withEndAction { removeView(v) }.start()
    }

    fun showRunOver(score: Int, best: Int, isNewBest: Boolean, coins: Int, boxes: Int, shards: IntArray = IntArray(3)) {
        clearHardwareFocus()
        achievementToast.setRunActive(false)
        jackpotCounter.reset()
        if (Stage.botPlaying && Settings.devMode) { // the idle bot plays on: straight into the next run on the live host
            (activity as GameActivity).restartFromPause(idleBot = true)
            return
        }
        if (runOver != null) return
        // The engine cuts to the results stage: the run's score and haul go with that cut
        // instead of fading out over the cube.
        Anim.cancelTree(topBox); topBox.visibility = GONE
        pauseChip.visibility = GONE
        setBoost(false, 0, 5)
        val flow = RunOverFlow(activity, kit, score, best, isNewBest, coins, boxes, world, bonusVisited,
            shards = shards,
            onRestart = { relaunch(autoStart = true) },
            onMenu = { relaunch(autoStart = false) },
        )
        runOver = flow
        addView(flow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // Results own the frame budget. Refresh the retained menu caches after returning,
        // so their construction does not compete with the count or celebration.
        removeCallbacks(prepareShop)
        removeCallbacks(preparePages)
        removeCallbacks(prepareSettingsMenus)
    }

    /** The game's 3D gift stage opened a box (GL → UI via the session). */
    fun onBoxOpened(kind: Int, amount: Int, cat: Int, id: Int) {
        (runOver ?: shopGift)?.onBoxOpened(kind, amount, cat, id)
    }
}
