package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.WindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.measuringTimeNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseReplayState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryOutcomeCardRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPaging
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryTileGroupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.isTransparentHistoryFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayDrag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayDrawnTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayLatestState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatCamera
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatViewState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySpeed
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.translationKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.isControlHeld
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * 牌譜回放畫面：把一局的每一筆交易依序擺成牌桌場景，可以播放、暫停、逐筆前後移動、拖曳進度條與換局。
 *
 * 牌面與事件由瀏覽控制器在背景讀取。本畫面只負責呈現、播放計時與輸入。
 *
 * @property session 共用查詢、導航及呈現來源。
 */
internal class HistoryReplayScreen(
    private val session: HistoryBrowseSession,
) : MahjongScreen(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_TITLE)) {
    /** 版面。 */
    private var layout = HistoryReplayLayout.measure(width = 0, height = 0, labelWidth = 0, speedSelectorWidth = 0)

    /** 播放狀態，同一次瀏覽共用。 */
    private val playback = session.replayPlayback

    /** 場景繪製器。 */
    private val renderer = session.sceneRenderers.create()

    /** 下拉清單。 */
    private val dropdown = DropdownOverlay()

    /** 進行中的拖曳。沒有拖曳時為 null，版面重建時結束。 */
    private var drag: HistoryReplayDrag? = null

    /** 場景在放得下桌椅的大小上再放大的倍數。 */
    private var zoom = 1f

    /** 放大後場景往右移動的像素。 */
    private var panX = 0f

    /** 放大後場景往下移動的像素。 */
    private var panY = 0f

    /** 場景是否全螢幕。 */
    private var fullscreen = false

    /** 全螢幕時最近一次移動滑鼠或換步的時間，決定控制區何時淡出。 */
    private var lastActivity = Duration.ZERO

    /** 上一幀的游標位置，用來偵測滑鼠移動。 */
    private var lastPointer: Pair<Int, Int>? = null

    /** 控制區目前的不透明度。一般版面固定為 1。 */
    private var controlsAlpha = 1f

    /** 窄視窗是否叫出交易列表。 */
    private var listOpen = false

    /** 依牌譜記下的資料畫出的本局資訊、玩家資訊與桌上物件。 */
    private val tableDisplays = HistoryReplayTableDisplays(session)

    /** 某一家的視角中固定在畫面上的資訊。 */
    private val seatPanels = HistoryReplaySeatPanels(roundInfo = session.roundInfoPanel, panels = session.infoPanels)

    /** 這一局最近一次取得的牌面，視角與可見性按鈕的玩家資料由此取得。 */
    private val latestState = HistoryReplayLatestState()

    /** 牌桌場景：視角、手牌選擇與牌的動畫。 */
    private val tableScene = HistoryReplayTableScene(session, tableDisplays)

    /** 交易列表與交易說明。 */
    private val transactionList = HistoryReplayTransactionList(session)

    /** 停在胡牌或流局那一步時疊在場景上的結算卡片。 */
    private val settlementCard by lazy {
        val tileGroups = HistoryTileGroupRenderer(
            faces = session.tileFaces,
            assets = session.tileAssets,
            markerDisplays = session.discardMarkers,
            displayNames = session.tileDisplayNames,
            networkRegistries = session.networkRegistries,
        )
        HistoryReplaySettlementCard(
            session = session,
            textRenderer = font,
            outcomeRows = HistoryOutcomeCardRows(session.eventPresenter, session.settlementTemplates, session.setAsideDisplays),
            rowRenderer = HistoryCardRowRenderer(session, font, session.tileFaces, session.tileAssets, tileGroups),
            eventPresenter = session.eventPresenter,
            actorText = { seat -> session.controller.state.value.replay?.state?.identity?.let { session.seatName(it, seat) } ?: Component.translatable(MinecraftHistoryScreenKeys.ROUND_SEAT, seat + 1) },
            participant = { seat -> session.controller.state.value.replay?.state?.identity?.let { session.participantAt(it, seat) } },
        )
    }

    /** 收起結算卡片的按鈕。 */
    private lateinit var settlementHideButton: RestartableMarqueeButtonWidget

    /** 結算按鈕與卡片已經出現的局序號。還沒出現時為 null。 */
    private var settlementRevealedRound: Int? = null

    /** 收起後重新顯示結算卡片的按鈕。 */
    private lateinit var settlementShowButton: RestartableMarqueeButtonWidget

    /** 播放控制按鈕：第一筆、上一筆、播放、下一筆、最後一筆。 */
    private val controlButtons = mutableListOf<RestartableMarqueeButtonWidget>()

    /** 速度選擇器。 */
    private lateinit var speedButton: RestartableMarqueeButtonWidget

    /** 視角選擇器。 */
    private lateinit var viewButton: RestartableMarqueeButtonWidget

    /** 手牌選擇器。 */
    private lateinit var handButton: RestartableMarqueeButtonWidget

    /** 開啟可見性子頁的按鈕。 */
    private lateinit var visibilityButton: RestartableMarqueeButtonWidget

    /** 開啟音效子頁的按鈕。 */
    private lateinit var soundsButton: RestartableMarqueeButtonWidget

    /** 窄視窗叫出交易列表的按鈕。 */
    private var listButton: RestartableMarqueeButtonWidget? = null

    /** 上一局按鈕。 */
    private lateinit var previousRoundButton: RestartableMarqueeButtonWidget

    /** 下一局按鈕。 */
    private lateinit var nextRoundButton: RestartableMarqueeButtonWidget

    /** 讀取或回放失敗時的重試按鈕。 */
    private lateinit var retryButton: RestartableMarqueeButtonWidget

    /** 場景右上角切換全螢幕的按鈕。 */
    private lateinit var fullscreenButton: RestartableMarqueeButtonWidget

    /** 建立控制項。 */
    override fun init() {
        val labelWidth = listOf(MinecraftHistoryScreenKeys.REPLAY_VIEW, MinecraftHistoryScreenKeys.REPLAY_HAND).maxOf { font.width(Component.translatable(it)) }
        val speedWidth = RestartableMarqueeButtonWidget.selectorWidth(HistoryReplaySpeed.entries.maxOf { font.width(speedText(it)) })
        layout = if (fullscreen) {
            HistoryReplayLayout.fullscreen(width = width, height = height, speedSelectorWidth = speedWidth)
        } else {
            HistoryReplayLayout.measure(width = width, height = height, labelWidth = labelWidth, speedSelectorWidth = speedWidth)
        }
        clampPan()
        dropdown.close()
        // 版面重建後進度條、列表與場景的位置不再適用，結束依舊版面開始的拖曳，等下一次按下再開始。
        drag = null
        settlementCard.endDrag()
        clearWidgets()
        controlButtons.clear()
        val actions = listOf(::first, ::previous, ::togglePlay, ::next, ::last)
        val icons = listOf(PixelIcon.SKIP_FIRST, PixelIcon.STEP_BACKWARD, PixelIcon.PLAY, PixelIcon.STEP_FORWARD, PixelIcon.SKIP_LAST)
        actions.forEachIndexed { index, action ->
            val bounds = layout.controlButton(index)
            controlButtons += addRenderableWidget(
                button(Component.empty(), bounds) { action() }.also { it.icon = icons[index] },
            )
        }
        speedButton = addRenderableWidget(button(speedText(playback.speed), layout.speedSelector()) { toggleSpeedList() })
        speedButton.selectorExpanded = { dropdown.isOpenFor(SPEED_KEY) }
        viewButton = addRenderableWidget(button(Component.empty(), layout.viewSelector) { toggleViewList() })
        viewButton.selectorExpanded = { dropdown.isOpenFor(VIEW_KEY) }
        handButton = addRenderableWidget(button(Component.empty(), layout.handSelector) { toggleHandList() })
        handButton.selectorExpanded = { dropdown.isOpenFor(HAND_KEY) }
        visibilityButton = addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY), layout.visibilityButton) { openVisibility() })
        visibilityButton.setTooltip(Tooltip.create(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TOOLTIP)))
        soundsButton = addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SOUNDS), layout.soundsButton) { session.openReplaySounds(this) })
        soundsButton.setTooltip(Tooltip.create(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_TOOLTIP)))
        listButton = layout.listToggle?.let { bounds ->
            addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_LIST), bounds) { listOpen = !listOpen })
        }
        val frame = HistoryPageFrame(windowWidth = width, windowHeight = height)
        previousRoundButton = addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_PREVIOUS_ROUND), frame.footerSlot(0)) { changeRound(-1) })
        nextRoundButton = addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_NEXT_ROUND), frame.footerSlot(2)) { changeRound(1) })
        val backButton = addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.BACK), frame.footerSlot(HistoryPageFrame.LAST_SLOT)) { session.backFromReplay() })
        retryButton = addRenderableWidget(button(Component.translatable(MinecraftHistoryScreenKeys.RETRY), HistoryScreenLayout.Bounds(0, 0, RETRY_WIDTH, FormScreenLayout.BUTTON_HEIGHT)) { session.controller.retry() })
        retryButton.visible = false
        settlementHideButton = addRenderableWidget(
            button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT_HIDE), HistoryScreenLayout.Bounds(0, 0, SETTLEMENT_BUTTON_WIDTH, SETTLEMENT_BUTTON_HEIGHT)) {
                settlementCard.collapsed = true
            },
        )
        settlementHideButton.setTooltip(Tooltip.create(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT_HIDE_TOOLTIP)))
        settlementShowButton = addRenderableWidget(
            button(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT), HistoryScreenLayout.Bounds(0, 0, SETTLEMENT_BUTTON_WIDTH, SETTLEMENT_BUTTON_HEIGHT)) {
                settlementCard.collapsed = false
            },
        )
        settlementShowButton.setTooltip(Tooltip.create(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT_SHOW_TOOLTIP)))
        settlementHideButton.visible = false
        settlementShowButton.visible = false
        fullscreenButton = addRenderableWidget(button(Component.empty(), layout.fullscreenToggle) { toggleFullscreen() })
        if (fullscreen) {
            // 全螢幕只留播放控制；視角、手牌、交易列表與底部按鈕回到一般版面才出現。
            listOfNotNull(viewButton, handButton, visibilityButton, soundsButton, listButton, previousRoundButton, nextRoundButton, backButton).forEach { it.visible = false }
        } else if (layout.playbackOnly) {
            // 矮視窗放不下選擇器，只留播放控制與底部按鈕；視窗拉高後回到一般版面。
            listOf(viewButton, handButton, visibilityButton, soundsButton).forEach { it.visible = false }
        }
    }

    /** 切換全螢幕，重新排版。進入時控制區先顯示，滑鼠一段時間沒動才淡出。 */
    private fun toggleFullscreen() {
        fullscreen = !fullscreen
        listOpen = false
        lastActivity = measuringTimeNow()
        rebuildWidgets()
    }

    /**
     * 建立一顆按鈕。
     *
     * @param text 按鈕文字。
     * @param bounds 按鈕範圍。
     * @param onPress 按下時的動作。
     * @return 按鈕。
     */
    private fun button(text: Component, bounds: HistoryScreenLayout.Bounds, onPress: () -> Unit): RestartableMarqueeButtonWidget = RestartableMarqueeButtonWidget.builder(text) { onPress() }.dimensions(bounds.x, bounds.y, bounds.width, bounds.height).build()

    /** 歷史瀏覽不暫停整合伺服器。 */
    override fun isPauseScreen(): Boolean = false

    /** Esc 回到事件頁。 */
    override fun onClose() {
        session.backFromReplay()
    }

    /** 釋放場景繪製器，正常子頁切換不結束共用 session。 */
    override fun removed() {
        renderer.close()
        session.removed(this)
        super.removed()
    }

    /** 更新連線生命週期。 */
    override fun tick() {
        session.tick()
        super.tick()
    }

    /**
     * 推進播放、繪製場景、說明、交易列表、進度條與控制列。
     *
     * @param context 繪製上下文。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param delta 幀內插值。
     */
    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        advancePlayback()
        val now = measuringTimeNow()
        if (lastPointer != mouseX to mouseY) {
            lastPointer = mouseX to mouseY
            lastActivity = now
        }
        controlsAlpha = controlsAlpha(now, mouseX, mouseY)
        val replay = session.controller.state.value.replay
        tableScene.advance(replay, now)
        if (!layout.fullscreen) {
            val heading = title.copy().append(TITLE_SEPARATOR).append(Component.translatable(MinecraftHistoryScreenKeys.ROUND_NUMBER, replay?.roundNumber ?: "—"))
            ScreenRendering.title(context, font, heading, width)
        }
        val rows = replay?.let(transactionList::rows).orEmpty()
        val pointerX = dropdown.pointer(mouseX)
        val pointerY = dropdown.pointer(mouseY)
        var tooltip: List<Component>? = null
        updateControls(replay)
        renderScene(context, replay, pointerX, pointerY)
        renderSettlement(context, replay, pointerX, pointerY)?.let { tooltip = it }
        layout.controlBar?.let { bar ->
            context.fillBackground(InterfaceBackground.REPLAY_PANEL, bar.x, bar.y, bar.right, bar.bottom, faded(CONTROL_BAR_BACKGROUND), controlsAlpha)
        }
        if (layout.sideControlsShown) {
            transactionList.renderCaption(context, font, layout.caption, replay, rows)
            renderSelectorLabels(context)
        }
        if (layout.listShown(listOpen)) {
            val listRows = layout.listRows(transactionList.contentHeight(rows))
            tooltip = transactionList.render(context, font, listRows, layout.listScrollbarX, replay, rows, pointerX, pointerY)
        }
        if (!layout.fullscreen) renderRoundNumber(context, replay)
        if (controlsShown()) {
            renderSpeedLabel(context)
            renderProgress(context, replay, rows, pointerX, pointerY)?.let { tooltip = it }
            renderCounter(context, replay)
        }
        renderWidgets(context, pointerX, pointerY, delta)
        dropdown.render(context, font, height, mouseX, mouseY)
        if (!dropdown.isOpen && drag != HistoryReplayDrag.PROGRESS && drag != HistoryReplayDrag.LIST_BAR) tooltip?.let { context.renderComponentTooltip(font, it, mouseX, mouseY) }
    }

    /**
     * 控制區的不透明度：一般版面固定顯示。全螢幕時暫停中、游標在控制區或全螢幕按鈕上、拖曳進度條或清單展開時
     * 一直顯示，否則滑鼠一段時間沒動就淡出。
     *
     * @param now 目前時間。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 0 到 1 的不透明度。
     */
    private fun controlsAlpha(now: Duration, mouseX: Int, mouseY: Int): Float {
        if (!layout.fullscreen) return 1f
        val bar = layout.controlBar
        val toggle = layout.fullscreenToggle
        val overControls = (bar != null && mouseY >= bar.y) ||
            (mouseX >= toggle.x && mouseX < toggle.right && mouseY >= toggle.y && mouseY < toggle.bottom)
        if (!playback.playing || drag == HistoryReplayDrag.PROGRESS || dropdown.isOpen || overControls) return 1f
        val idle = now - lastActivity
        return ((CONTROLS_HIDE_DELAY + CONTROLS_FADE - idle) / CONTROLS_FADE).toFloat().coerceIn(0f, 1f)
    }

    /**
     * 控制區是否看得見、可以操作。
     *
     * @return 不透明度高到看得見時為 true。
     */
    private fun controlsShown(): Boolean = controlsAlpha >= MIN_VISIBLE_ALPHA

    /**
     * 依控制區的不透明度淡化一個顏色。
     *
     * @param argb 原本的 ARGB 顏色。沒有 alpha 位元時視為不透明。
     * @return 淡化後的 ARGB 顏色。
     */
    private fun faded(argb: Int): Int {
        val alpha = if (argb ushr ALPHA_SHIFT == 0) FULL_ALPHA else argb ushr ALPHA_SHIFT
        return ((alpha * controlsAlpha).toInt() shl ALPHA_SHIFT) or (argb and RGB_MASK)
    }

    /** 播放中時間到了就前進一步。 */
    private fun advancePlayback() {
        val replay = session.controller.state.value.replay ?: return
        val stepCount = replay.stepCount ?: return
        val next = playback.advance(
            step = replay.step,
            stepCount = stepCount,
            now = measuringTimeNow(),
            nextReady = session.controller.isReplayStepReady(replay.step + 1),
            marked = transactionList.markerAt(replay, replay.step) != null,
        ) ?: return
        if (session.controller.replayTo(next)) tableScene.voiceStep(replay.roundNumber, next)
    }

    /**
     * 更新按鈕的文字、圖示與可用狀態。
     *
     * @param replay 目前回放。不在回放時為 null。
     */
    private fun updateControls(replay: HistoryBrowseReplayState?) {
        // 還不知道總步數時當成沒有步數，所有移動按鈕停用。
        val stepCount = replay?.stepCount ?: 0
        val step = replay?.step ?: 0
        controlButtons[0].active = stepCount > 0 && step > 0
        controlButtons[1].active = stepCount > 0 && step > 0
        controlButtons[2].active = stepCount > 1
        controlButtons[3].active = step < stepCount - 1
        controlButtons[4].active = step < stepCount - 1
        controlButtons[2].icon = if (playback.playing) PixelIcon.PAUSE else PixelIcon.PLAY
        (controlButtons + speedButton + fullscreenButton).forEach {
            it.visible = controlsShown()
            it.setAlpha(controlsAlpha)
        }
        fullscreenButton.icon = if (fullscreen) PixelIcon.FULLSCREEN_EXIT else PixelIcon.FULLSCREEN_ENTER
        val fullscreenLabel = Component.translatable(if (fullscreen) MinecraftHistoryScreenKeys.REPLAY_EXIT_FULLSCREEN else MinecraftHistoryScreenKeys.REPLAY_FULLSCREEN)
        fullscreenButton.message = fullscreenLabel
        fullscreenButton.setTooltip(Tooltip.create(ControlTooltip.description(fullscreenLabel)))
        val labels = listOf(
            MinecraftHistoryScreenKeys.REPLAY_FIRST,
            MinecraftHistoryScreenKeys.REPLAY_PREVIOUS,
            if (playback.playing) MinecraftHistoryScreenKeys.REPLAY_PAUSE else MinecraftHistoryScreenKeys.REPLAY_PLAY,
            MinecraftHistoryScreenKeys.REPLAY_NEXT,
            MinecraftHistoryScreenKeys.REPLAY_LAST,
        )
        controlButtons.forEachIndexed { index, button ->
            button.message = Component.translatable(labels[index])
            button.setTooltip(Tooltip.create(ControlTooltip.description(Component.translatable(labels[index]))))
        }
        val speeds = HistoryReplaySpeed.entries
        speedButton.message = speedText(playback.speed)
        speedButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SPEED),
                    labels = speeds.map(::speedText),
                    currentIndex = speeds.indexOf(playback.speed),
                ),
            ),
        )
        // 下一步的牌面還沒載入時沿用上一步的玩家，按鈕不會短暫停用。
        val state = latestState.update(replay)
        val players = state?.players.orEmpty()
        if (tableScene.viewSeat != null && players.isNotEmpty() && players.none { it.initialSeatIndex == tableScene.viewSeat }) tableScene.view(null)
        visibilityButton.active = players.isNotEmpty()
        viewButton.message = viewText(state, tableScene.viewSeat)
        viewButton.active = players.isNotEmpty()
        val seats = viewSeats(state)
        viewButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VIEW),
                    labels = seats.map { viewText(state, it) },
                    currentIndex = seats.indexOf(tableScene.viewSeat),
                ),
            ),
        )
        handButton.message = Component.translatable(HAND_KEYS[if (tableScene.handsOpen) 1 else 0])
        handButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_HAND),
                    labels = HAND_KEYS.map { Component.translatable(it) },
                    currentIndex = if (tableScene.handsOpen) 1 else 0,
                ),
            ),
        )
        listButton?.outlined = listOpen
        val rounds = roundNumbers()
        val index = rounds.indexOf(replay?.roundNumber)
        previousRoundButton.active = index > 0
        nextRoundButton.active = index >= 0 && index < rounds.lastIndex
        val failed = replay?.status is HistoryBrowseStatus.Failed ||
            replay?.eventsStatus is HistoryBrowseStatus.Failed ||
            replay?.aheadStatus is HistoryBrowseStatus.Failed ||
            session.controller.replayRuleSettingsFailed()
        retryButton.visible = failed
        retryButton.active = failed && session.controller.canRetry()
    }

    /**
     * 滑鼠指著的牌。拖曳場景或清單展開時不算，免得拖曳中的提示跟著游標閃動。
     *
     * @return 局內牌索引。沒有時為 null。
     */
    private fun hoveredTile(): Int? = renderer.hoveredTileKey.takeIf {
        drag != HistoryReplayDrag.SCENE && drag != HistoryReplayDrag.TURN && drag != HistoryReplayDrag.PAN && !dropdown.isOpen
    }

    /**
     * 繪製場景。牌面還沒取得或無法擺牌時改寫說明。
     *
     * @param context 繪製上下文。
     * @param replay 目前回放。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderScene(context: GuiCanvas, replay: HistoryBrowseReplayState?, mouseX: Int, mouseY: Int) {
        val bounds = layout.scene
        context.fillBackground(InterfaceBackground.REPLAY_SCENE, bounds.x, bounds.y, bounds.right, bounds.bottom, SCENE_BACKGROUND)
        val state = replay?.state
        // 全螢幕的控制區疊在場景下方，某一家的視角把手牌留在控制區上方，不會被蓋住。
        val seatArea = ScreenRectangle(bounds.x, bounds.y, bounds.width, ((layout.controlBar?.y ?: bounds.bottom) - bounds.y).coerceAtLeast(1))
        val scene = state?.let { tableScene.build(it, hoveredTile(), aspect = seatArea.width().toDouble() / seatArea.height()) }
        val notice = when {
            replay == null -> Component.translatable(MinecraftHistoryScreenKeys.LOADING)
            replay.status is HistoryBrowseStatus.Failed -> Component.translatable(replay.status.reason.translationKey)
            state == null -> Component.translatable(MinecraftHistoryScreenKeys.LOADING)
            scene == null -> tableScene.notice(state)
            else -> null
        }
        val shot = tableScene.seatShot
        val panels = state?.takeIf { scene != null }?.let(tableScene::seatPanels)
        if (panels == null) seatPanels.clear()
        if (scene != null && shot != null) {
            context.flush()
            context.enableScissor(bounds.x, bounds.y, bounds.right, bounds.bottom)
            renderer.render(
                context = context,
                scene = scene,
                shot = shot,
                area = seatArea,
                pointer = (mouseX to mouseY).takeIf { isOverScene(mouseX.toDouble(), mouseY.toDouble()) && !seatPanels.covers(mouseX.toDouble(), mouseY.toDouble()) },
            )
            panels?.let {
                val toggle = layout.fullscreenToggle
                seatPanels.render(
                    context = context,
                    content = it,
                    bounds = seatArea,
                    occupied = listOf(ScreenRectangle(toggle.x, toggle.y, toggle.width, toggle.height)),
                    hand = tableScene.handArea?.within(seatArea),
                )
            }
            context.disableScissor()
        } else if (scene != null) {
            renderer.render(
                context = context,
                scene = scene,
                left = bounds.x,
                top = bounds.y,
                width = bounds.width,
                height = bounds.height,
                mouseX = mouseX,
                mouseY = mouseY,
                yawOffset = tableScene.yawOffset,
                zoom = zoom,
                panX = panX,
                panY = panY,
            )
        }
        if (notice != null) {
            val lines = font.split(notice, (bounds.width - NOTICE_PADDING * 2).coerceAtLeast(1))
            val top = bounds.y + (bounds.height - lines.size * LINE_HEIGHT) / 2
            lines.forEachIndexed { index, line ->
                context.drawCenteredString(font, line, bounds.x + bounds.width / 2, top + index * LINE_HEIGHT, TEXT_COLOR)
            }
            if (retryButton.visible) {
                retryButton.x = bounds.x + (bounds.width - retryButton.width) / 2
                retryButton.y = top + lines.size * LINE_HEIGHT + NOTICE_PADDING
            }
        } else if (retryButton.visible) {
            // 場景右上角是全螢幕按鈕，重試按鈕排在它左邊。
            retryButton.x = layout.fullscreenToggle.x - NOTICE_PADDING - retryButton.width
            retryButton.y = layout.fullscreenToggle.y
        }
    }

    /**
     * 目前版面中進度條上代表指定步數的位置，讓自動測試以真實的滑鼠事件操作進度條。
     *
     * @param step 步數。
     * @return 位置的水平與垂直座標。沒有回放步數時為 null。
     */
    fun progressPoint(step: Int): Pair<Double, Double>? {
        val stepCount = session.controller.state.value.replay?.stepCount ?: return null
        val bounds = layout.progress
        val fraction = if (stepCount <= 1) 0.0 else step.coerceIn(0, stepCount - 1).toDouble() / (stepCount - 1)
        return bounds.x + bounds.width * fraction to bounds.y + bounds.height / 2.0
    }

    /** 自由視角時拖曳轉動的角度，讓自動測試確認場景拖曳的效果。 */
    val sceneYawOffset: Float get() = tableScene.yawOffset

    /**
     * 打開或收起結算卡片。
     *
     * @param shown 是否打開。
     */
    fun setSettlementShown(shown: Boolean) {
        settlementCard.collapsed = !shown
    }

    /**
     * 結算卡片在目前這一步有幾頁。
     *
     * @return 頁數。不在回放或還沒有結算時為 0。
     */
    fun settlementPageCount(): Int = settlementCard.pageCount(session.controller.state.value.replay)

    /**
     * 結算卡片翻到指定的頁。
     *
     * @param page 頁碼，從 0 起算。
     * @return 有這一頁時為 true。
     */
    fun showSettlementPage(page: Int): Boolean = session.controller.state.value.replay?.let { settlementCard.showPage(it, page) } == true

    /**
     * 改變視角。選同一家時，轉動過的鏡頭回到正對著那一家。
     *
     * @param seat 觀看的玩家初始座位。自由視角為 null。
     */
    fun viewSeat(seat: Int?) = tableScene.view(seat)

    /** 上一幀畫出的牌，讓自動測試確認牌牆與投影的設定。還沒有畫出來時為 null。 */
    val drawnTiles: HistoryReplayDrawnTiles? get() = tableScene.drawnTiles

    /** 目前這一步列出聽的牌的座位 index，讓自動測試確認內容。 */
    val waitingSeats: Set<Int> get() = session.controller.state.value.replay?.state?.let(tableDisplays::readiness)?.keys.orEmpty()

    /** 某一家的視角目前的狀態，讓自動測試確認鏡頭與手牌。自由視角時為 null。 */
    val seatView: HistoryReplaySeatViewState? get() = tableScene.seatView

    /**
     * 某一家的視角中，一家玩家資訊面板的中心，讓自動測試以真實的滑鼠事件點擊。
     *
     * @param seat 那一家的初始座位。
     * @return 水平與垂直座標。沒有畫出面板，或面板不在場景範圍內時為 null。
     */
    fun playerPanelPoint(seat: Int): Pair<Double, Double>? {
        val index = session.controller.state.value.replay?.state?.players?.indexOfFirst { it.initialSeatIndex == seat } ?: return null
        return seatPanels.playerCenter(index)?.takeIf { (x, y) -> isOverScene(x, y) }
    }

    /** 某一家的視角中，上一幀畫出的各個資訊面板在畫面上的範圍，讓自動測試確認彼此不重疊。 */
    val seatPanelAreas: List<ScreenRectangle> get() = seatPanels.drawnAreas

    /** 目前視角：觀看的玩家初始座位。自由視角為 null。 */
    val viewedSeat: Int? get() = tableScene.viewSeat

    /**
     * 可以按住轉動場景的位置，讓自動測試以真實的滑鼠事件轉動場景。自由視角按左鍵，某一家的視角按右鍵。
     *
     * @return 場景中央的水平與垂直座標。中央被結算卡片蓋住時為 null。
     */
    fun sceneDragPoint(): Pair<Double, Double>? {
        val scene = layout.scene
        val x = scene.x + scene.width / 2.0
        val y = scene.y + scene.height / 2.0
        return (x to y).takeIf { isOverScene(x, y) }
    }

    /** 場景已經顯示、這一步的動畫也播完的步數。還在播放或還沒畫出時為 null。 */
    val settledStep: Int? get() = session.controller.state.value.replay?.takeIf(tableScene::isSettled)?.step

    /** 開啟可見性子頁，帶入目前各家的名稱與視角。 */
    fun openVisibility() {
        val state = latestState.update(session.controller.state.value.replay) ?: return
        val seats = state.players.sortedBy { it.initialSeatIndex }.map { player ->
            HistoryReplayVisibilityContext.Seat(initialSeat = player.initialSeatIndex, label = viewText(state, player.initialSeatIndex))
        }
        session.openReplayVisibility(
            replay = this,
            context = HistoryReplayVisibilityContext(
                seats = seats,
                facedSeat = tableScene.facedSeat,
                seatView = tableScene.viewSeat != null,
                wall = state.wallPlacements != null,
                transparentTiles = state.tileCatalog.any { it.isTransparentHistoryFace() },
                viewLabel = viewText(state, tableScene.viewSeat),
            ),
        )
    }

    /**
     * 繪製視角與手牌選擇器左側的標籤。
     *
     * @param context 繪製上下文。
     */
    private fun renderSelectorLabels(context: GuiCanvas) {
        listOf(MinecraftHistoryScreenKeys.REPLAY_VIEW to layout.viewSelector, MinecraftHistoryScreenKeys.REPLAY_HAND to layout.handSelector).forEach { (key, bounds) ->
            val label = Component.translatable(key)
            val y = bounds.y + (bounds.height - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2
            context.drawString(font, label, bounds.x - layout.selectorLabelWidth - LABEL_GAP, y, MUTED_COLOR)
        }
    }

    /**
     * 繪製速度選擇器左側的標籤，隨控制區淡出。
     *
     * @param context 繪製上下文。
     */
    private fun renderSpeedLabel(context: GuiCanvas) {
        val speed = layout.speedSelector()
        val speedLabel = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SPEED)
        context.drawString(font, speedLabel, speed.x - LABEL_GAP - font.width(speedLabel), speed.y + (speed.height - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2, faded(MUTED_COLOR))
    }

    /**
     * 繪製進度條、已播放的部分、標記與目前位置。
     *
     * @param context 繪製上下文。
     * @param replay 目前回放。
     * @param rows 整局的交易列。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 游標指著進度條時那一步的說明。沒有時為 null。
     */
    private fun renderProgress(context: GuiCanvas, replay: HistoryBrowseReplayState?, rows: List<HistoryReplayTransactionList.Row>, mouseX: Int, mouseY: Int): List<Component>? {
        val bounds = layout.progress
        val trackTop = bounds.y + (bounds.height - TRACK_HEIGHT) / 2
        context.fill(bounds.x, trackTop, bounds.right, trackTop + TRACK_HEIGHT, faded(TRACK_COLOR))
        val stepCount = replay?.stepCount ?: return null
        val lastStep = (stepCount - 1).coerceAtLeast(1)
        val currentX = bounds.x + bounds.width * replay.step / lastStep
        context.fill(bounds.x, trackTop, currentX, trackTop + TRACK_HEIGHT, faded(PLAYED_COLOR))
        rows.forEachIndexed { index, row ->
            val marker = row.marker ?: return@forEachIndexed
            val x = bounds.x + bounds.width * (index + 1) / lastStep
            // 鳴牌最常出現，只畫在軌道上的短刻度；宣告與和牌畫滿進度條的高度，不靠顏色也分得出來。
            val (top, bottom) = if (marker == GameActionReplayMarker.MELD) {
                trackTop - SHORT_MARKER_OVERHANG to trackTop + TRACK_HEIGHT + SHORT_MARKER_OVERHANG
            } else {
                bounds.y to bounds.bottom
            }
            context.fill(x - 1, top, x + 1, bottom, faded(HistoryReplayTransactionList.markerColor(marker)))
        }
        context.fill(currentX - KNOB_HALF_WIDTH, bounds.y, currentX + KNOB_HALF_WIDTH, bounds.bottom, faded(KNOB_BORDER))
        context.fill(currentX - KNOB_HALF_WIDTH + 1, bounds.y + 1, currentX + KNOB_HALF_WIDTH - 1, bounds.bottom - 1, faded(KNOB_COLOR))
        if (mouseY < bounds.y - PROGRESS_HIT_MARGIN || mouseY >= bounds.bottom + PROGRESS_HIT_MARGIN || mouseX < bounds.x || mouseX > bounds.right) return null
        val step = stepAt(mouseX.toDouble(), stepCount)
        val row = rows.getOrNull(step - 1)
        return if (step == 0) {
            listOf(Component.translatable(MinecraftHistoryScreenKeys.STATE_INITIAL))
        } else {
            listOfNotNull(row?.heading ?: Component.translatable(MinecraftHistoryScreenKeys.REPLAY_CAPTION, step), row?.summary)
        }
    }

    /**
     * 繪製控制列上的目前交易與總交易數。
     *
     * @param context 繪製上下文。
     * @param replay 目前回放。
     */
    private fun renderCounter(context: GuiCanvas, replay: HistoryBrowseReplayState?) {
        val stepCount = replay?.stepCount ?: return
        val text = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_COUNTER, replay.step, stepCount - 1)
        val right = layout.speedSelector().x - LABEL_GAP * 2 - font.width(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SPEED))
        val available = (right - layout.counterX).coerceAtLeast(0)
        if (available <= 0) return
        context.drawString(font, fitClientText(font, text, available), layout.counterX, layout.controls.y + (layout.controls.height - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2, faded(TEXT_COLOR))
    }

    /**
     * 在底部中間格繪製局數與總局數。
     *
     * @param context 繪製上下文。
     * @param replay 目前回放。
     */
    private fun renderRoundNumber(context: GuiCanvas, replay: HistoryBrowseReplayState?) {
        val bounds = HistoryPageFrame(windowWidth = width, windowHeight = height).footerSlot(1)
        HistoryPaging.renderRange(
            context = context,
            textRenderer = font,
            bounds = bounds,
            primary = Component.translatable(MinecraftHistoryScreenKeys.ROUND_NUMBER, replay?.roundNumber ?: "—"),
            secondary = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_ROUND_TOTAL, roundNumbers().size),
        )
    }

    /**
     * 視角選擇器顯示的文字。
     *
     * @param state 目前牌面。還沒取得時為 null。
     * @param seat 觀看的玩家初始座位。自由視角為 null。
     * @return 文字。
     */
    private fun viewText(state: HistoryRoundStateDto?, seat: Int?): Component {
        val player = state?.players?.firstOrNull { it.initialSeatIndex == seat } ?: return Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VIEW_FREE)
        return Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VIEW_SEAT, windText(player.seatWind), session.seatName(state.identity, player.initialSeatIndex))
    }

    /**
     * 座位風的名稱。
     *
     * @param wind 座位風。
     * @return 名稱。
     */
    private fun windText(wind: WindDto): Component = Component.translatable(
        when (wind) {
            WindDto.EAST -> MinecraftHistoryScreenKeys.REPLAY_WIND_EAST
            WindDto.SOUTH -> MinecraftHistoryScreenKeys.REPLAY_WIND_SOUTH
            WindDto.WEST -> MinecraftHistoryScreenKeys.REPLAY_WIND_WEST
            WindDto.NORTH -> MinecraftHistoryScreenKeys.REPLAY_WIND_NORTH
        },
    )

    /**
     * 速度選擇器顯示的文字。
     *
     * @param speed 速度。
     * @return 文字。
     */
    private fun speedText(speed: HistoryReplaySpeed): Component = Component.translatable(
        MinecraftHistoryScreenKeys.REPLAY_SPEED_VALUE,
        speed.multiplier.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() },
    )

    /**
     * 視角清單的選項：自由，接著依初始座位排列的每一家。
     *
     * @param state 目前牌面。還沒取得時只有自由。
     * @return 觀看的玩家初始座位。自由為 null。
     */
    private fun viewSeats(state: HistoryRoundStateDto?): List<Int?> = listOf<Int?>(null) + state?.players?.sortedBy { it.initialSeatIndex }?.map { it.initialSeatIndex }.orEmpty()

    /** 展開或收合視角清單。 */
    private fun toggleViewList() {
        val state = latestState.update(session.controller.state.value.replay) ?: return
        val seats = viewSeats(state)
        dropdown.toggle(
            key = VIEW_KEY,
            anchor = viewButton,
            options = seats.map { DropdownOption(label = viewText(state, it)) },
            selectedIndex = seats.indexOf(tableScene.viewSeat).takeIf { it >= 0 },
        ) { index -> tableScene.view(seats[index]) }
    }

    /** 展開或收合手牌清單。 */
    private fun toggleHandList() {
        dropdown.toggle(
            key = HAND_KEY,
            anchor = handButton,
            options = HAND_KEYS.map { DropdownOption(label = Component.translatable(it)) },
            selectedIndex = if (tableScene.handsOpen) 1 else 0,
        ) { index -> tableScene.handsOpen = index == 1 }
    }

    /** 展開或收合速度清單。 */
    private fun toggleSpeedList() {
        val speeds = HistoryReplaySpeed.entries
        dropdown.toggle(
            key = SPEED_KEY,
            anchor = speedButton,
            options = speeds.map { DropdownOption(label = speedText(it)) },
            selectedIndex = speeds.indexOf(playback.speed),
        ) { index -> playback.speed = speeds[index] }
    }

    /** 播放或暫停。 */
    private fun togglePlay() {
        val replay = session.controller.state.value.replay ?: return
        val stepCount = replay.stepCount ?: return
        if (playback.playing) {
            playback.pause()
            return
        }
        lastActivity = measuringTimeNow()
        val start = playback.play(step = replay.step, stepCount = stepCount, now = lastActivity)
        if (start != replay.step) session.controller.replayTo(start)
    }

    /** 回到初始牌面。 */
    private fun first() = moveTo(0)

    /** 上一筆交易。 */
    private fun previous() = moveBy(-1)

    /** 下一筆交易，和自動播放一樣播放這一步的宣告語音。 */
    fun next() {
        val replay = session.controller.state.value.replay ?: return
        val stepCount = replay.stepCount ?: return
        moveBy(1)
        if (replay.step + 1 < stepCount) tableScene.voiceStep(replay.roundNumber, replay.step + 1)
    }

    /** 最後一筆交易。 */
    private fun last() {
        val stepCount = session.controller.state.value.replay?.stepCount ?: return
        moveTo(stepCount - 1)
    }

    /**
     * 相對目前步數移動。
     *
     * @param delta 移動的步數。
     */
    private fun moveBy(delta: Int) {
        val replay = session.controller.state.value.replay ?: return
        moveTo(replay.step + delta)
    }

    /**
     * 移到指定步數。播放中會重新計時，交易列表恢復跟隨。
     *
     * @param step 新的步數。
     */
    private fun moveTo(step: Int) {
        val stepCount = session.controller.state.value.replay?.stepCount ?: return
        if (session.controller.replayTo(step.coerceIn(0, stepCount - 1))) playback.moved(measuringTimeNow())
    }

    /**
     * 換到前一局或後一局。
     *
     * @param direction 往前為 -1，往後為 1。
     */
    private fun changeRound(direction: Int) {
        val rounds = roundNumbers()
        val current = rounds.indexOf(session.controller.state.value.replay?.roundNumber)
        val target = rounds.getOrNull(current + direction) ?: return
        if (current < 0 || !session.controller.replayRound(target)) return
        playback.roundChanged()
        transactionList.resetScroll()
    }

    /**
     * 摘要列出的局序號。
     *
     * @return 依順序排列的局序號。
     */
    private fun roundNumbers(): List<Int> = session.controller.state.value.summary?.detail?.rounds?.map { it.roundNumber }.orEmpty()

    /**
     * 游標水平位置對應的步數。
     *
     * @param mouseX 游標水平座標。
     * @param stepCount 這一局的總步數。
     * @return 步數。
     */
    private fun stepAt(mouseX: Double, stepCount: Int): Int {
        val bounds = layout.progress
        val fraction = ((mouseX - bounds.x) / bounds.width.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        return (fraction * (stepCount - 1)).roundToInt()
    }

    /**
     * 處理下拉清單、進度條、交易列表與場景的點擊。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param button 按鍵。
     * @return 是否處理。
     */
    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown.mouseClicked(font, height, mouseX, mouseY, button)) return true
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && tableScene.viewSeat != null && isOverScene(mouseX, mouseY)) {
            drag = HistoryReplayDrag.TURN
            return true
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && tableScene.viewSeat == null && zoom > 1f && isOverScene(mouseX, mouseY)) {
            drag = HistoryReplayDrag.PAN
            return true
        }
        if (button != 0) return super.mouseButtonPressed(mouseX, mouseY, button)
        if (super.mouseButtonPressed(mouseX, mouseY, button)) return true
        if (settlementCard.mouseClicked(mouseX, mouseY)) return true
        val replay = session.controller.state.value.replay ?: return false
        val progress = layout.progress
        val stepCount = replay.stepCount
        if (stepCount != null && controlsShown() && mouseX >= progress.x && mouseX <= progress.right && mouseY >= progress.y - PROGRESS_HIT_MARGIN && mouseY < progress.bottom + PROGRESS_HIT_MARGIN) {
            drag = HistoryReplayDrag.PROGRESS
            moveTo(stepAt(mouseX, stepCount))
            return true
        }
        if (layout.listShown(listOpen)) {
            if (transactionList.pressScrollbar(layout.list, layout.listScrollbarX, replay, mouseX, mouseY)) {
                drag = HistoryReplayDrag.LIST_BAR
                return true
            }
            if (transactionList.clickRow(layout.listRows(transactionList.contentHeight(transactionList.rows(replay))), replay, mouseX, mouseY, ::moveTo)) return true
        }
        if (tableScene.viewSeat == null && isOverScene(mouseX, mouseY)) {
            drag = HistoryReplayDrag.SCENE
            return true
        }
        return tableScene.viewSeat != null && isOverScene(mouseX, mouseY) && viewPlayerAt(replay, mouseX, mouseY)
    }

    /**
     * 游標是否在場景範圍內。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 在場景內時為 true。
     */
    private fun isOverScene(mouseX: Double, mouseY: Double): Boolean {
        val scene = layout.scene
        return mouseX >= scene.x && mouseX < scene.right && mouseY >= scene.y && mouseY < scene.bottom && !settlementCard.contains(mouseX, mouseY)
    }

    /**
     * 本局結果確定之後，在場景中間偏下畫出本局的結算。預設收起，場景下方放一顆展開的按鈕。
     *
     * - 結果確定的那一步等牌的動畫播完，按鈕與卡片才出現。
     * - 出現之後直到這一局結束都不再因為動畫藏起來；退回結果確定之前時一起消失。
     *
     * @param context 繪製上下文。
     * @param replay 目前回放。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 游標指著的內容提示。沒有時為 null。
     */
    private fun renderSettlement(context: GuiCanvas, replay: HistoryBrowseReplayState?, mouseX: Int, mouseY: Int): List<Component>? {
        val scene = layout.scene
        val bottom = layout.controlBar?.y ?: scene.bottom
        val available = settlementCard.available(replay)
        // 本局結果確定的那一步等牌的動畫播完才出現；出現之後這一局不再因為動畫藏起來，連續播放時不會閃。
        if (!available) {
            settlementRevealedRound = null
        } else if (!tableScene.animating) {
            settlementRevealedRound = replay?.roundNumber
        }
        val showing = available && settlementRevealedRound == replay?.roundNumber
        val tooltip = if (showing) settlementCard.render(context, scene, bottom, replay, mouseX, mouseY) else null
        val card = settlementCard.bounds.takeIf { showing }
        settlementHideButton.visible = card != null
        card?.let {
            settlementHideButton.width = settlementButtonWidth(settlementHideButton, it.width - SETTLEMENT_BUTTON_MARGIN * 2)
            settlementHideButton.x = it.right - SETTLEMENT_BUTTON_MARGIN - settlementHideButton.width
            settlementHideButton.y = it.y + SETTLEMENT_BUTTON_MARGIN
        }
        settlementShowButton.visible = showing && settlementCard.collapsed
        settlementShowButton.width = settlementButtonWidth(settlementShowButton, scene.width - SETTLEMENT_BUTTON_MARGIN * 2)
        settlementShowButton.x = scene.x + (scene.width - settlementShowButton.width) / 2
        settlementShowButton.y = bottom - SETTLEMENT_BUTTON_MARGIN * 2 - settlementShowButton.height
        return tooltip
    }

    /**
     * 結算卡片按鈕的寬度。
     *
     * - 完整顯示文字所需的寬度，不小於預設寬度。
     * - 超過可用寬度時以可用寬度為準，文字改為截斷，並在游標停留時捲動。
     *
     * @param button 按鈕。
     * @param available 可用的寬度。
     * @return 按鈕寬度。
     */
    private fun settlementButtonWidth(button: RestartableMarqueeButtonWidget, available: Int): Int = RestartableMarqueeButtonWidget.buttonWidth(font.width(button.message)).coerceAtLeast(SETTLEMENT_BUTTON_WIDTH).coerceAtMost(available.coerceAtLeast(1))

    /**
     * 調整放大倍數。回到原本大小時平移歸零，並讓平移不超出放大後多出來的範圍。
     *
     * @param value 新的放大倍數，超出範圍時夾到最小或最大倍數。
     */
    private fun setZoom(value: Float) {
        zoom = value.coerceIn(MIN_ZOOM, MAX_ZOOM)
        clampPan()
    }

    /** 讓平移不超出放大後多出來的範圍。 */
    private fun clampPan() {
        val maxX = layout.scene.width * (zoom - 1f) / 2f
        val maxY = layout.scene.height * (zoom - 1f) / 2f
        panX = panX.coerceIn(-maxX, maxX)
        panY = panY.coerceIn(-maxY, maxY)
    }

    /**
     * 手牌在 GUI 座標中的範圍。
     *
     * @receiver 手牌在場景中的範圍。
     * @param scene 場景在畫面上的範圍。
     * @return 包含整排手牌的範圍。
     */
    private fun HistoryReplaySeatCamera.HandArea.within(scene: ScreenRectangle): ScreenRectangle {
        val leftEdge = floor(scene.left() + (left + 1) / 2 * scene.width()).toInt()
        val rightEdge = ceil(scene.left() + (right + 1) / 2 * scene.width()).toInt()
        val topEdge = floor(scene.top() + (1 - top) / 2 * scene.height()).toInt()
        val bottomEdge = ceil(scene.top() + (1 - bottom) / 2 * scene.height()).toInt()
        return ScreenRectangle(leftEdge, topEdge, rightEdge - leftEdge, bottomEdge - topEdge)
    }

    /**
     * 在某一家的視角點另一家的玩家資訊面板時，改看那一家。
     *
     * @param replay 目前回放。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 有指著面板時為 true。
     */
    private fun viewPlayerAt(replay: HistoryBrowseReplayState, mouseX: Double, mouseY: Double): Boolean {
        val player = seatPanels.playerAt(mouseX, mouseY)?.let { replay.state?.players?.getOrNull(it) } ?: return false
        tableScene.view(player.initialSeatIndex)
        return true
    }

    /**
     * 拖曳進度條、交易列表捲軸或轉動場景。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param button 按鍵。
     * @param deltaX 水平位移。
     * @param deltaY 垂直位移。
     * @return 是否處理。
     */
    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (settlementCard.mouseDragged(mouseY)) return true
        val replay = session.controller.state.value.replay
        when {
            drag == HistoryReplayDrag.PROGRESS -> replay?.stepCount?.let { stepCount ->
                val step = stepAt(mouseX, stepCount)
                if (step != replay.step) moveTo(step)
            }
            layout.listDragActive(drag == HistoryReplayDrag.LIST_BAR, listOpen) -> replay?.let {
                transactionList.dragScrollbar(layout.list, it, mouseY)
                playback.scrolled()
            }
            drag == HistoryReplayDrag.SCENE -> tableScene.yawOffset += deltaX.toFloat() * DRAG_DEGREES_PER_PIXEL
            drag == HistoryReplayDrag.TURN -> tableScene.turnBy(right = deltaX, down = deltaY)
            drag == HistoryReplayDrag.PAN -> {
                panX += deltaX.toFloat()
                panY += deltaY.toFloat()
                clampPan()
            }
            else -> return super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)
        }
        return true
    }

    /**
     * 結束拖曳。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param button 按鍵。
     * @return 是否處理。
     */
    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (settlementCard.mouseReleased()) return true
        val handled = drag != null
        drag = null
        return handled || super.mouseButtonReleased(mouseX, mouseY, button)
    }

    /**
     * 捲動交易列表。玩家自己捲動後，列表停止跟隨。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param amount 捲動量。
     * @return 是否處理。
     */
    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (dropdown.mouseScrolled(font, height, amount)) return true
        val list = layout.list
        if (layout.listShown(listOpen) && mouseX >= list.x && mouseX < layout.listScrollbarX + VerticalScrollbar.WIDTH && mouseY >= list.y && mouseY < list.bottom) {
            transactionList.scrollBy(amount)
            return true
        }
        if (settlementCard.mouseScrolled(mouseX, mouseY, amount)) return true
        if (isOverScene(mouseX, mouseY) && tableScene.viewSeat != null) {
            if (isControlHeld()) tableScene.tiltBy(amount) else tableScene.zoomBy(amount)
            return true
        }
        if (isOverScene(mouseX, mouseY)) {
            setZoom(zoom * ZOOM_STEP.pow(amount.toFloat()))
            return true
        }
        return super.mouseWheelScrolled(mouseX, mouseY, amount)
    }

    /**
     * 空白鍵播放或暫停，左右方向鍵上一筆、下一筆，Home、End 第一筆、最後一筆，F 切換全螢幕，全螢幕時 Esc 只結束
     * 全螢幕。先於按鈕焦點處理。
     *
     * @param keyCode 按鍵碼。
     * @param scanCode 掃描碼。
     * @param modifiers 修飾鍵。
     * @return 是否處理。
     */
    override fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (dropdown.keyPressed(font, height, keyCode)) return true
        when (keyCode) {
            InputConstants.KEY_SPACE -> togglePlay()
            InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_HOME, InputConstants.KEY_END -> {
                // 換步時讓全螢幕的控制區短暫出現，看得到進度。
                lastActivity = measuringTimeNow()
                when (keyCode) {
                    InputConstants.KEY_LEFT -> previous()
                    InputConstants.KEY_RIGHT -> next()
                    InputConstants.KEY_HOME -> first()
                    else -> last()
                }
            }
            InputConstants.KEY_F -> toggleFullscreen()
            InputConstants.KEY_ESCAPE -> if (fullscreen) toggleFullscreen() else return super.keyboardKeyPressed(keyCode, scanCode, modifiers)
            else -> return super.keyboardKeyPressed(keyCode, scanCode, modifiers)
        }
        return true
    }

    /** 版面尺寸與配色。 */
    private companion object {
        /** 視角清單的識別值。 */
        const val VIEW_KEY = "view"

        /** 手牌清單的識別值。 */
        const val HAND_KEY = "hand"

        /** 手牌清單的選項：立著、攤開。 */
        val HAND_KEYS = listOf(MinecraftHistoryScreenKeys.REPLAY_HAND_STANDING, MinecraftHistoryScreenKeys.REPLAY_HAND_OPEN)

        /** 速度清單的識別值。 */
        const val SPEED_KEY = "speed"

        /** 標題與局數之間的分隔。 */
        const val TITLE_SEPARATOR = " · "

        /** 重試按鈕寬度。 */
        const val RETRY_WIDTH = 80

        /** 文字列高。 */
        const val LINE_HEIGHT = 10

        /** 說明文字的內距。 */
        const val NOTICE_PADDING = 6

        /** 選擇器標籤與選擇器之間的距離。 */
        const val LABEL_GAP = 4

        /** 進度條軌道的高度。 */
        const val TRACK_HEIGHT = 2

        /** 鳴牌短刻度超出軌道上下緣的像素。 */
        const val SHORT_MARKER_OVERHANG = 1

        /** 目前位置標示的半寬。 */
        const val KNOB_HALF_WIDTH = 3

        /** 結算卡片收起與顯示按鈕的寬度。 */
        const val SETTLEMENT_BUTTON_WIDTH = 44

        /** 結算卡片收起與顯示按鈕的高度。 */
        const val SETTLEMENT_BUTTON_HEIGHT = 14

        /** 結算按鈕與卡片邊緣的距離。 */
        const val SETTLEMENT_BUTTON_MARGIN = 4

        /** 進度條上下可點擊的額外範圍。 */
        const val PROGRESS_HIT_MARGIN = 3

        /** 全螢幕時滑鼠沒動多久後控制區開始淡出。 */
        val CONTROLS_HIDE_DELAY: Duration = 2.seconds

        /** 控制區淡出所需的時間。 */
        val CONTROLS_FADE: Duration = 250.milliseconds

        /** 控制區看得見、可以操作的最低不透明度。 */
        const val MIN_VISIBLE_ALPHA = 0.05f

        /** ARGB 顏色中 alpha 位元的位移。 */
        const val ALPHA_SHIFT = 24

        /** 完全不透明的 alpha 值。 */
        const val FULL_ALPHA = 0xFF

        /** ARGB 顏色中 RGB 的位元。 */
        const val RGB_MASK = 0xFFFFFF

        /** 全螢幕控制區的底色。 */
        const val CONTROL_BAR_BACKGROUND = 0x99000000.toInt()

        /** 最小放大倍數：剛好放得下桌椅。 */
        const val MIN_ZOOM = 1f

        /** 最大放大倍數。 */
        const val MAX_ZOOM = 4f

        /** 滾輪一格放大的倍數。 */
        const val ZOOM_STEP = 1.15f

        /** 拖曳一個像素轉動的角度。 */
        const val DRAG_DEGREES_PER_PIXEL = 0.5f

        /** 場景底色：立體場景直接疊在背景上時邊界不清楚，加一層底讓場景範圍分明。 */
        const val SCENE_BACKGROUND = 0x40000000

        /** 一般文字。 */
        const val TEXT_COLOR = 0xFFFFFF

        /** 次要文字。 */
        const val MUTED_COLOR = 0xBBBBBB

        /** 進度條軌道。 */
        const val TRACK_COLOR = 0xCC505050.toInt()

        /** 已播放的部分。 */
        const val PLAYED_COLOR = 0xFFD0D0D0.toInt()

        /** 目前位置標示的外框。 */
        const val KNOB_BORDER = 0xFF000000.toInt()

        /** 目前位置標示。 */
        const val KNOB_COLOR = 0xFFFFFFFF.toInt()
    }
}
