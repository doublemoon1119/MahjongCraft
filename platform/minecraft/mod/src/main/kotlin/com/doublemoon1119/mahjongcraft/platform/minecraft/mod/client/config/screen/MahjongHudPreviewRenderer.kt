package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.DiscardReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.WaitingTileAvailabilityDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.SuitDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.hud.HudPreviewScenarioRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.automaticControlStatusHudLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.CompactDecisionHudContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionBounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionCardLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionPanelContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.HEADER_TIMER_SCALE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.MeasuredDecisionPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionEntriesFrom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionPanelContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionPanelLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionTimerParts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionTimerWidth
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.discardAnalysisContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.drawDecisionPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.drawDecisionTimer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeActionBar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeActionLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHandArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHudLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModePanelScale
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModePopupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeSettingsPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.time.Duration.Companion.seconds

/**
 * 以範例內容畫出 HUD 位置編輯器中的真實 HUD 預覽，並量測它們的實際尺寸。
 *
 * 每種 HUD 都使用遊戲中相同的繪製程式與版面計算，只把即時狀態換成固定的範例內容，因此預覽的外觀、尺寸與位置都與
 * 相同範例內容在遊戲中的結果一致。預覽只供觀看：按鈕沒有 hover 效果，也不顯示卡片說明。
 *
 * @property decisionHud 操作面板、精簡提示與手牌分析的繪製。
 * @property automaticControlHud 自動操作狀態的繪製。
 * @property mouseModeInfo 滑鼠模式的本局資訊與各家資訊的繪製。
 * @property mouseModePopups 滑鼠模式中打牌提示的繪製。
 * @property scenarioRegistry 規則與擴充登記的操作面板預覽情境。
 * @property ruleNames 規則名稱，標在規則登記的預覽情境名稱後面。
 */
class MahjongHudPreviewRenderer(
    private val decisionHud: PlayerDecisionHudController,
    private val automaticControlHud: AutomaticControlStatusHudRenderer,
    private val mouseModeInfo: MouseModeInfoRenderer,
    private val mouseModePopups: MouseModePopupRenderer,
    private val scenarioRegistry: HudPreviewScenarioRegistry,
    private val ruleNames: RuleModuleDisplayNameRegistry,
) {
    /** 編輯器可切換的操作面板預覽情境，依切換順序排列。 */
    internal val scenarios: List<HudPreviewScenario> get() = HudPreviewScenario.all(scenarioRegistry)

    /**
     * 預覽情境在選單上的名稱。規則登記的情境在名稱後面標出規則，例如「立直（日本麻將）」。
     *
     * @param scenario 預覽情境。
     * @return 情境名稱。
     */
    internal fun scenarioLabel(scenario: HudPreviewScenario): Component {
        val name = Component.translatable(scenario.translationKey)
        val ruleName = scenario.prompt.ruleModuleId?.let(ruleNames::find) ?: return name
        return name.append(Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SCENARIO_RULE, Component.translatable(ruleName)))
    }

    /**
     * 操作面板與手牌分析的範例中出現的牌面。
     *
     * @param scenario 操作面板使用的預覽情境。
     * @param tiles 牌面資源。
     * @return 牌面資源鍵。
     */
    internal fun tileAssetKeys(scenario: HudPreviewScenario, tiles: MinecraftTileAssetRegistry): Set<String> = buildSet {
        scenario.prompt.triggerTileAssetKey?.let(::add)
        scenario.prompt.actions.flatMapTo(this) { it.previewTileAssetKeys }
        analysisContent().cells.mapTo(this) { it.tile.toDomain().toAssetKey(tiles) }
    }

    /** 「如何開始」的宣告選牌範例。沒有規則登記宣告選牌情境時為 null。 */
    internal val declarationTileChoiceExample: PlayerDecisionPromptDto?
        get() = HudPreviewScenario.declarationTileChoiceExample(scenarioRegistry)

    /**
     * [element] 以範例內容在 [screenWidth] × [screenHeight] 畫面上的實際尺寸。
     *
     * @param element 要量測的 HUD 類型。
     * @param scenario 操作面板使用的預覽情境。
     * @param automaticControlLabels 自動操作狀態要列出的項目名稱。沒有項目時自動操作狀態沒有尺寸。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param panelScale 滑鼠模式的本局資訊、各家資訊與自動操作清單的縮放。
     * @return HUD 的實際尺寸。自動操作狀態沒有項目時為 `null`。
     */
    internal fun size(
        element: HudElement,
        scenario: HudPreviewScenario,
        automaticControlLabels: List<Component>,
        screenWidth: Int,
        screenHeight: Int,
        panelScale: MouseModePanelScale = MouseModePanelScale.FULL,
    ): MahjongHudPreviewSize? = when (element) {
        HudElement.DECISION -> decisionLayout(scenario.prompt, screenWidth, screenHeight, panelRatioY = 0.0).let { layout ->
            MahjongHudPreviewSize(width = layout.panelWidth, height = layout.groupHeight)
        }
        HudElement.COMPACT -> decisionHud.compactHudLayout(screenWidth, screenHeight, COMPACT_PREVIEW_CONTENT, ratioX = 0.0, ratioY = 0.0).let { layout ->
            MahjongHudPreviewSize(width = layout.groupWidth, height = layout.groupHeight)
        }
        HudElement.ANALYSIS -> decisionHud.analysisLayout(screenWidth, screenHeight, analysisContent(), ratioY = 0.0).let { layout ->
            MahjongHudPreviewSize(width = layout.panelWidth, height = layout.panelHeight)
        }
        HudElement.AUTOMATIC_CONTROL -> automaticControlLayout(automaticControlLabels, screenWidth, screenHeight)?.let { layout ->
            MahjongHudPreviewSize(width = layout.bounds.width, height = layout.bounds.height)
        }
        HudElement.MOUSE_HAND_ANALYSIS -> size(HudElement.ANALYSIS, scenario, automaticControlLabels, screenWidth, screenHeight)
        HudElement.MOUSE_AUTOMATIC_CONTROL -> automaticControlLayout(automaticControlLabels, screenWidth, screenHeight, panelScale.factor)?.let { layout ->
            MahjongHudPreviewSize(width = layout.bounds.width, height = layout.bounds.height)
        }
        HudElement.MOUSE_ACTIONS -> MahjongHudPreviewSize(width = MouseModeHudLayout.ACTIONS_WIDTH, height = MouseModeHudLayout.ACTION_HEIGHT)
        HudElement.MOUSE_COUNTDOWN -> MahjongHudPreviewSize(width = MouseModeHudLayout.COUNTDOWN_WIDTH, height = MouseModeHudLayout.COUNTDOWN_HEIGHT)
        HudElement.MOUSE_SETTINGS_BUTTON -> MouseModeSettingsPanel.buttonSize().let { (width, height) -> MahjongHudPreviewSize(width = width, height = height) }
        else -> element.mouseModeElement?.let(mouseModeInfo::previewSize)?.let(panelScale::toScreen)?.let { (width, height) -> MahjongHudPreviewSize(width = width, height = height) }
    }

    /**
     * 以 [opacity] 不透明度畫出平常顯示的 [element] 的範例內容，位置依 [layout] 草稿決定。滑鼠模式的 HUD 見 [renderMouseModeAt]。
     *
     * @param context 遊戲 GUI 繪製環境。
     * @param element 要繪製的 HUD 類型。
     * @param scenario 操作面板使用的預覽情境。
     * @param layout 預覽使用的 HUD 位置草稿。
     * @param automaticControlLabels 自動操作狀態要列出的項目名稱。
     * @param opacity 預覽的不透明度。
     */
    internal fun render(
        context: GuiGraphics,
        element: HudElement,
        scenario: HudPreviewScenario,
        layout: MahjongHudLayoutConfig,
        automaticControlLabels: List<Component>,
        opacity: Float,
    ) {
        context.flush()
        RenderSystem.enableBlend()
        context.setColor(1f, 1f, 1f, opacity)
        when (element) {
            HudElement.DECISION -> renderDecisionPanel(
                context = context,
                prompt = scenario.prompt,
                screenWidth = context.guiWidth(),
                screenHeight = context.guiHeight(),
                panelRatioY = layout.decisionPanelY,
                opacity = opacity,
            )
            HudElement.COMPACT -> decisionHud.renderCompactHud(
                context = context,
                content = COMPACT_PREVIEW_CONTENT,
                timerParts = PREVIEW_TIMER_PARTS,
                ratioX = layout.compactPromptX,
                ratioY = layout.compactPromptY,
            )
            HudElement.ANALYSIS -> analysisContent().let { content ->
                decisionHud.renderAnalysisPanel(context, content, decisionHud.analysisLayout(context.guiWidth(), context.guiHeight(), content, layout.discardAnalysisY))
            }
            HudElement.AUTOMATIC_CONTROL -> automaticControlHud.renderRows(
                context = context,
                rows = automaticControlRows(automaticControlLabels),
                ratioX = layout.automaticControlStatusX,
                ratioY = layout.automaticControlStatusY,
            )
            else -> Unit
        }
        context.flush()
        context.setColor(1f, 1f, 1f, 1f)
        RenderSystem.disableBlend()
    }

    /**
     * 在 [area] 畫出滑鼠模式的一個 HUD 的範例內容。
     *
     * @param context 遊戲 GUI 繪製環境。
     * @param element 要繪製的 HUD。
     * @param scenario 操作按鈕使用的預覽情境。
     * @param area HUD 的範圍，大小與 [size] 相同。
     * @param automaticControlLabels 自動操作狀態要列出的項目名稱。
     * @param opacity 預覽的不透明度。
     * @param actions 操作按鈕的位置。null 時在 [area] 中靠右對齊排成一列。
     * @param panelScale 本局資訊、各家資訊與自動操作清單的縮放，與 [size] 使用的相同。
     */
    internal fun renderMouseModeAt(
        context: GuiGraphics,
        element: MouseModeHudElement,
        scenario: HudPreviewScenario,
        area: ScreenRectangle,
        automaticControlLabels: List<Component>,
        opacity: Float,
        actions: MouseModeActionLayout? = null,
        panelScale: MouseModePanelScale = MouseModePanelScale.FULL,
    ) {
        context.flush()
        RenderSystem.enableBlend()
        context.setColor(1f, 1f, 1f, opacity)
        when (element) {
            MouseModeHudElement.AUTOMATIC_CONTROL -> automaticControlLayout(automaticControlLabels, context.guiWidth(), context.guiHeight(), panelScale.factor)?.bounds?.let { origin ->
                context.pose().pushPose()
                context.pose().translate((area.left() - origin.left).toDouble(), (area.top() - origin.top).toDouble(), 0.0)
                automaticControlHud.renderRows(
                    context = context,
                    rows = automaticControlRows(automaticControlLabels),
                    ratioX = 0.0,
                    ratioY = 0.0,
                    maximumScale = panelScale.factor,
                )
                context.pose().popPose()
            }

            MouseModeHudElement.ACTIONS -> renderMouseModeActions(context, scenario.prompt, area, actions, opacity)

            MouseModeHudElement.COUNTDOWN -> MouseModeActionBar.drawCountdown(context = context, parts = PREVIEW_TIMER_PARTS, area = area)

            MouseModeHudElement.HAND_ANALYSIS -> analysisContent().let { content ->
                val panel = decisionHud.analysisLayout(context.guiWidth(), context.guiHeight(), content, ratioY = 0.0)
                decisionHud.renderAnalysisPanel(context, content, panel.copy(fixedLeft = area.left(), fixedTop = area.top()))
            }

            MouseModeHudElement.SETTINGS_BUTTON -> MouseModeSettingsPanel.drawButton(context, area, opacity)

            else -> {
                context.pose().pushPose()
                context.pose().scale(panelScale.factor, panelScale.factor, 1f)
                mouseModeInfo.renderPreview(
                    context = context,
                    element = element,
                    area = panelScale.inside(area),
                    screen = panelScale.inside(ScreenRectangle(0, 0, context.guiWidth(), context.guiHeight())),
                )
                context.pose().popPose()
            }
        }
        context.flush()
        context.setColor(1f, 1f, 1f, 1f)
        RenderSystem.disableBlend()
    }

    /**
     * 畫出滑鼠模式中打出一張牌的範例提示。
     *
     * @param context 遊戲 GUI 繪製環境。
     * @param assetKey 牌面資源鍵。
     * @param centerX 牌的水平位置。
     * @param tileTop 牌的垂直位置，提示顯示在上方。
     * @return 提示的範圍。
     */
    internal fun renderMouseModePopup(context: GuiGraphics, assetKey: String, centerX: Int, tileTop: Int): ScreenRectangle = mouseModePopups.renderPreview(context, assetKey, centerX, tileTop)

    /**
     * 範例情境的操作按鈕與倒數在對局中會放在哪裡。
     *
     * @param scenario 預覽情境。
     * @param layout 依位置草稿計算位置。
     * @param hand 移到鏡頭前面的手牌。
     * @return 按鈕與倒數的位置。
     */
    internal fun mouseModeActions(scenario: HudPreviewScenario, layout: MouseModeHudLayout, hand: MouseModeHandArea): MouseModeActionLayout {
        val font = Minecraft.getInstance().font
        return layout.actions(
            widths = decisionEntriesFrom(decisionHud.decisionTexts, scenario.prompt).map { MouseModeActionBar.buttonWidth(font, it) },
            skipWidth = MouseModeActionBar.buttonWidth(font, decisionHud.decisionTexts.skipLabel(scenario.prompt.ruleModuleId)),
            hand = hand,
        )
    }

    /**
     * 畫出滑鼠模式的操作按鈕。原版按鈕繪製時會重設著色，因此每顆按鈕畫完後重新套用 [opacity]。
     *
     * @param context 遊戲 GUI 繪製環境。
     * @param prompt 範例決策提示。
     * @param area 按鈕列的範圍。
     * @param actions 按鈕的位置。null 時在 [area] 中靠右對齊排成一列。
     * @param opacity 預覽的不透明度。
     */
    private fun renderMouseModeActions(
        context: GuiGraphics,
        prompt: PlayerDecisionPromptDto,
        area: ScreenRectangle,
        actions: MouseModeActionLayout?,
        opacity: Float,
    ) {
        val font = Minecraft.getInstance().font
        val skipLabel = decisionHud.decisionTexts.skipLabel(prompt.ruleModuleId)
        val entries = decisionEntriesFrom(decisionHud.decisionTexts, prompt)
        var right = area.right()

        /** 上一顆按鈕左邊的範圍。 */
        fun beside(width: Int): ScreenRectangle = ScreenRectangle(right - width, area.top(), width, area.height()).also { right = it.left() - MouseModeHudLayout.GAP }

        /** 以預覽不透明度畫出一顆按鈕，並恢復後續內容使用的著色。 */
        fun renderButton(place: ScreenRectangle, content: () -> Unit) {
            val button = RestartableMarqueeButtonWidget.builder(Component.empty()) {}.dimensions(place.left(), place.top(), place.width(), place.height()).build().apply { drawsDarkPlate = true }
            MouseModeActionBar.renderButton(context, button, opacity, NO_POINTER, NO_POINTER, 0f) { content() }
            context.setColor(1f, 1f, 1f, opacity)
        }
        val skip = actions?.skip ?: beside(MouseModeActionBar.buttonWidth(font, skipLabel))
        renderButton(skip) { MouseModeActionBar.drawLabel(context, skipLabel, skip.left() + skip.width() / 2, skip.top(), active = true) }
        entries.indices.reversed().forEach { index ->
            val place = actions?.buttons?.get(index) ?: beside(MouseModeActionBar.buttonWidth(font, entries[index]))
            renderButton(place) { MouseModeActionBar.drawContent(context, decisionHud, entries[index], place.left(), place.top(), active = true) }
        }
    }

    /**
     * 範例操作面板在 [width] 寬的範圍內所需的高度，包含上方的觸發框。
     *
     * @param prompt 範例決策提示。
     * @param width 可用寬度。
     * @return 操作面板連同觸發框的高度。
     */
    internal fun decisionPanelHeight(prompt: PlayerDecisionPromptDto, width: Int): Int = decisionLayout(prompt, width, MEASURE_HEIGHT, panelRatioY = 0.0).groupHeight

    /**
     * 在從 ([left], [top]) 起、[width] 寬的範圍內畫出範例操作面板，面板連同觸發框貼齊範圍上緣並水平置中。
     * 繪製方式與遊戲中的操作面板相同，例如「如何開始」畫面用來說明操作面板。
     *
     * @param context 畫面繪製環境。
     * @param prompt 範例決策提示。
     * @param left 範圍左界。
     * @param top 範圍上界。
     * @param width 範圍寬度。
     */
    internal fun renderDecisionPanelAt(context: GuiGraphics, prompt: PlayerDecisionPromptDto, left: Int, top: Int, width: Int) {
        val layout = decisionLayout(prompt, width, MEASURE_HEIGHT, panelRatioY = 0.0)
        context.pose().pushPose()
        context.pose().translate(left.toDouble(), (top - layout.groupTop).toDouble(), 0.0)
        renderDecisionPanel(context, prompt, width, MEASURE_HEIGHT, panelRatioY = 0.0, opacity = 1f)
        context.pose().popPose()
    }

    /**
     * 以 [left]、[top] 為左上角畫出 [element] 的範例內容，不依設定中的 HUD 位置。尺寸與 [size] 在目前畫面上的結果相同。
     *
     * @param context 畫面繪製環境。
     * @param element 要繪製的 HUD 類型。
     * @param scenario 操作面板使用的預覽情境。
     * @param automaticControlLabels 自動操作狀態要列出的項目名稱。沒有項目時不畫自動操作狀態。
     * @param left 左界。
     * @param top 上界。
     */
    internal fun renderAt(
        context: GuiGraphics,
        element: HudElement,
        scenario: HudPreviewScenario,
        automaticControlLabels: List<Component>,
        left: Int,
        top: Int,
    ) {
        val origin = originAtStart(element, scenario, automaticControlLabels, context.guiWidth(), context.guiHeight()) ?: return
        context.pose().pushPose()
        context.pose().translate((left - origin.first).toDouble(), (top - origin.second).toDouble(), 0.0)
        render(context, element, scenario, START_LAYOUT, automaticControlLabels, opacity = 1f)
        context.pose().popPose()
    }

    /**
     * 位置比例都是 0 時，[element] 在畫面上的左上角。
     *
     * @param element HUD 類型。
     * @param scenario 操作面板使用的預覽情境。
     * @param automaticControlLabels 自動操作狀態要列出的項目名稱。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 左界與上界。自動操作狀態沒有項目，或是滑鼠模式的 HUD 時為 null。
     */
    private fun originAtStart(
        element: HudElement,
        scenario: HudPreviewScenario,
        automaticControlLabels: List<Component>,
        screenWidth: Int,
        screenHeight: Int,
    ): Pair<Int, Int>? = when (element) {
        HudElement.DECISION -> decisionLayout(scenario.prompt, screenWidth, screenHeight, panelRatioY = 0.0).let { it.panelLeft to it.groupTop }
        HudElement.COMPACT -> decisionHud.compactHudLayout(screenWidth, screenHeight, COMPACT_PREVIEW_CONTENT, ratioX = 0.0, ratioY = 0.0).let {
            it.groupLeft to it.groupTop
        }
        HudElement.ANALYSIS -> decisionHud.analysisLayout(screenWidth, screenHeight, analysisContent(), ratioY = 0.0).let { it.panelLeft to it.panelTop }
        HudElement.AUTOMATIC_CONTROL -> automaticControlLayout(automaticControlLabels, screenWidth, screenHeight)?.let { it.bounds.left to it.bounds.top }
        else -> null
    }

    /**
     * 畫出操作面板與它的按鈕及倒數。原版按鈕繪製時會重設著色，因此每顆按鈕畫完後重新套用 [opacity]。
     *
     * @param context 畫面繪製環境。
     * @param prompt 範例決策提示。
     * @param screenWidth 面板所在範圍的寬度。
     * @param screenHeight 面板所在範圍的高度。
     * @param panelRatioY 面板垂直位置比例。
     * @param opacity 預覽不透明度。
     */
    private fun renderDecisionPanel(
        context: GuiGraphics,
        prompt: PlayerDecisionPromptDto,
        screenWidth: Int,
        screenHeight: Int,
        panelRatioY: Double,
        opacity: Float,
    ) {
        val renderer = Minecraft.getInstance().font
        val content = decisionContent(prompt, screenWidth)
        val measured = measureDecisionPanel(content, screenWidth, screenHeight, panelRatioY)
        val layout = measured.geometry
        val scroll = layout.maximumScroll
        val placements = layout.cardPlacements(scroll)

        /** 以預覽不透明度繪製按鈕，並恢復後續內容使用的著色。 */
        fun renderButton(label: Component, bounds: DecisionBounds) {
            val button = RestartableMarqueeButtonWidget.builder(label) {}.dimensions(bounds.x, bounds.y, bounds.width, bounds.height).build()
            button.setAlpha(opacity)
            button.render(context, NO_POINTER, NO_POINTER, 0f)
            context.flush()
            context.setColor(1f, 1f, 1f, opacity)
        }
        context.drawDecisionPanel(
            renderer = renderer,
            measured = measured,
            content = content,
            placements = placements,
            scroll = scroll,
            mouseX = NO_POINTER,
            mouseY = NO_POINTER,
            drawTile = { assetKey, x, y ->
                decisionHud.renderTileFace(context, assetKey, x, y, DecisionCardLayout.PREVIEW_TILE_WIDTH, DecisionCardLayout.PREVIEW_TILE_HEIGHT)
            },
        ) {
            content.entries.forEachIndexed { index, entry -> renderButton(entry.label, layout.cardButtonBounds(placements[index])) }
        }
        renderButton(decisionHud.decisionTexts.skipLabel(ruleModuleId = null), layout.skipButtonBounds)
        context.drawDecisionTimer(
            renderer = renderer,
            parts = PREVIEW_TIMER_PARTS,
            y = layout.headerTextTop(renderer.lineHeight),
            centerX = layout.timerLeft + decisionTimerWidth(renderer, PREVIEW_TIMER_PARTS, HEADER_TIMER_SCALE) / 2,
            scale = HEADER_TIMER_SCALE,
        )
    }

    /**
     * 建立 [prompt] 的操作面板內容。
     *
     * @param prompt 範例決策提示。
     * @param screenWidth 畫面寬度。
     * @return 可供版面計算與繪製使用的面板內容。
     */
    private fun decisionContent(prompt: PlayerDecisionPromptDto, screenWidth: Int): DecisionPanelContent = decisionPanelContent(
        prompt = prompt,
        texts = decisionHud.decisionTexts,
        resolvePlayerName = decisionHud::resolveTriggerPlayerName,
        renderer = Minecraft.getInstance().font,
        screenWidth = screenWidth,
    )

    /**
     * 建立 [prompt] 的操作面板版面。
     *
     * @param prompt 範例決策提示。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param panelRatioY 面板垂直位置比例。
     * @return 對應的操作面板版面幾何。
     */
    private fun decisionLayout(
        prompt: PlayerDecisionPromptDto,
        screenWidth: Int,
        screenHeight: Int,
        panelRatioY: Double,
    ): DecisionCardLayout = measureDecisionPanel(decisionContent(prompt, screenWidth), screenWidth, screenHeight, panelRatioY).geometry

    /**
     * 建立 [content] 的操作面板版面。倒數保留寬度依範例倒數量測。
     *
     * @param content 面板內容。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param panelRatioY 面板垂直位置比例。
     * @return 對應的操作面板版面幾何與已換行文字。
     */
    private fun measureDecisionPanel(
        content: DecisionPanelContent,
        screenWidth: Int,
        screenHeight: Int,
        panelRatioY: Double,
    ): MeasuredDecisionPanel {
        val renderer = Minecraft.getInstance().font
        return decisionPanelLayout(
            content = content,
            renderer = renderer,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            panelRatioY = panelRatioY,
            timerWidth = decisionTimerWidth(renderer, PREVIEW_TIMER_PARTS, HEADER_TIMER_SCALE),
        )
    }

    /**
     * 建立手牌分析範例內容：聽二、五、八萬三面，各自剩下不同張數。
     *
     * @return 供預覽繪製使用的分析內容。
     */
    private fun analysisContent() = discardAnalysisContent(
        texts = decisionHud.decisionTexts,
        ruleModuleId = null,
        analysis = DiscardReadinessAnalysisDto(
            discardTileId = PREVIEW_DISCARD_TILE_ID,
            waitingTiles = listOf(2, 5, 8).mapIndexed { index, value ->
                WaitingTileAvailabilityDto(
                    tile = TileDto.Numeric(SuitDto.CHARACTER, value),
                    remainingCount = 3 - index,
                    winAvailability = WaitingTileAvailabilityIds.WIN_AVAILABLE,
                )
            },
            statusIndicatorId = null,
        ),
    )

    /**
     * 建立自動操作狀態範例：依序交替顯示開啟與關閉的 [labels]。
     *
     * @param labels 要呈現的項目名稱。
     * @return 與名稱順序相同的範例狀態列。
     */
    private fun automaticControlRows(labels: List<Component>): List<AutomaticControlStatusRow> = labels.mapIndexed { index, label ->
        AutomaticControlStatusRow(controlId = "preview:$index", label = label, enabled = index % 2 == 0)
    }

    /**
     * 計算自動操作狀態在指定畫面上的版面。沒有項目時為 null。
     *
     * @param labels 要呈現的項目名稱。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param maximumScale 最多放到多大，1 為原本的大小。
     * @return 自動操作狀態版面。沒有項目時為 `null`。
     */
    private fun automaticControlLayout(labels: List<Component>, screenWidth: Int, screenHeight: Int, maximumScale: Float = 1f) = labels.takeIf { it.isNotEmpty() }?.let {
        val renderer = Minecraft.getInstance().font
        automaticControlStatusHudLayout(
            rowWidths = AutomaticControlStatusHudText.rowWidths(renderer, labels),
            textHeight = AutomaticControlStatusHudText.textHeight(renderer),
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            ratioX = 0.0,
            ratioY = 0.0,
            maximumScale = maximumScale,
            summaryWidth = { AutomaticControlStatusHudText.summaryWidth(renderer, it) },
        )
    }

    private companion object {
        /** 預覽不跟隨游標，以畫面外的座標畫出沒有 hover 效果的按鈕與卡片。 */
        const val NO_POINTER = -1

        /** 在指定範圍內繪製時計算版面所用的高度。面板貼齊上緣，高度只需足夠容納面板。 */
        const val MEASURE_HEIGHT = 1000

        /** 每種 HUD 的位置比例都是 0。 */
        val START_LAYOUT = MahjongHudLayoutConfig(
            decisionPanelY = 0.0,
            compactPromptX = 0.0,
            compactPromptY = 0.0,
            discardAnalysisY = 0.0,
            automaticControlStatusX = 0.0,
            automaticControlStatusY = 0.0,
        )

        /** 範例倒數：基本 5 秒加保留 20 秒。 */
        val PREVIEW_TIMER_PARTS = decisionTimerParts(base = 5.seconds, reserve = 20.seconds)

        /** 精簡提示的範例：操作介面收起後的重新開啟提醒。 */
        val COMPACT_PREVIEW_CONTENT: CompactDecisionHudContent = CompactDecisionHudContent.ReopenReminder

        /** 手牌分析範例中假想打出的牌。 */
        const val PREVIEW_DISCARD_TILE_ID = "00000000-0000-0000-0000-000000000000"
    }
}
