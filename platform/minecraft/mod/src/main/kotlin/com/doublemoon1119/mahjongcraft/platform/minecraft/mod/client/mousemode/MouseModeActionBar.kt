package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.DARK_PLATE_COLOR
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.CompactDecisionHudContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionChoices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionEntryIntent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionTimerPart
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionEntriesFrom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.decisionTriggerText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.drawDecisionTimerParts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.tileSelectionDetailText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ClaimedTileMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.measuringTimeNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceRangeSeparator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftHudKeys
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration

/**
 * 滑鼠模式的操作按鈕與倒數，放在手牌上方。
 *
 * - 每一種吃、碰、槓的組合各一顆按鈕，畫出用到的牌。跳過固定在最右邊。
 * - 按鈕出現時由右往左滑入，輪到本人時倒數輕輕放大一次，見 [MouseModePromptAnimation]。
 * - 倒數比平常大，沒有按鈕、只是等自己出牌時也在同一個位置。最後幾秒變成紅色。
 * - 選牌的進度與規則選擇的步驟以文字顯示在按鈕上方。
 *
 * @property decisions 提供目前的決策、文字與倒數，並接收玩家的選擇。
 * @property config 玩家設定的位置。
 */
internal class MouseModeActionBar(
    private val decisions: PlayerDecisionHudController,
    private val config: () -> MouseModeHudLayoutConfig,
) {
    /**
     * 一個決策的全部按鈕。
     *
     * @property decisionKey 決策的識別碼。
     * @property prompt 顯示動作的決策。只有確認選牌的按鈕時為 null。
     * @property entries 由左至右的動作。只有確認選牌的按鈕時為空。
     * @property buttons 與動作順序相同的按鈕，或確認選牌的按鈕。
     * @property skip 跳過按鈕。不能跳過時為 null。
     */
    private class Buttons(
        val decisionKey: String,
        val prompt: PlayerDecisionPromptDto?,
        val entries: List<DecisionEntry>,
        val buttons: List<Button>,
        val skip: Button?,
    ) {
        /** 包含跳過在內的全部按鈕。 */
        val all: List<Button> = buttons + listOfNotNull(skip)
    }

    /** 目前的按鈕。沒有可以選擇的動作時為 null。 */
    private var current: Buttons? = null

    /** 目前的按鈕是什麼時候出現的。 */
    private var shownAt = Duration.ZERO

    /** 倒數上一次放大時的決策。 */
    private var countdownDecision: String? = null

    /** 倒數上一次開始放大的時間。 */
    private var countdownStartedAt = Duration.ZERO

    /** 繪製與量測文字的字型。 */
    private val font: Font get() = Minecraft.getInstance().font

    /**
     * 換了決策時換成新的按鈕，並依畫面大小與手牌的位置擺放。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     */
    fun update(width: Int, height: Int, hand: MouseModeHandArea?) {
        val prompt = decisions.shownPanelPrompt()
        val confirmedKey = if (prompt == null && decisions.awaitsTileConfirmation) decisions.decisionKey else null
        if ((prompt?.decisionKey ?: confirmedKey) != current?.decisionKey || prompt?.decisionKey != current?.prompt?.decisionKey) {
            current = prompt?.let(::buttonsOf) ?: confirmedKey?.let(::confirmButtonOf)
            shownAt = measuringTimeNow()
        }
        arrange(width, height, hand)
    }

    /** 全部按鈕合起來的範圍。沒有按鈕時為 null。 */
    val buttonsArea: ScreenRectangle?
        get() = current?.all?.map { ScreenRectangle(it.x, it.y, it.width, it.height) }?.takeIf { it.isNotEmpty() }?.reduce(ScreenRectangle::enclosing)

    /** 是否正在倒數。 */
    val hasCountdown: Boolean get() = decisions.currentTimerParts() != null

    /** 收起全部按鈕。 */
    fun clear() {
        current = null
    }

    /**
     * 建立一個決策的按鈕。
     *
     * @param prompt 目前權威決策提示。
     * @return 全部按鈕。
     */
    private fun buttonsOf(prompt: PlayerDecisionPromptDto): Buttons {
        val choices = DecisionChoices(prompt, decisions.isReacting, decisions)
        val entries = decisionEntriesFrom(decisions.decisionTexts, prompt)
        return Buttons(
            decisionKey = prompt.decisionKey,
            prompt = prompt,
            entries = entries,
            buttons = entries.map { entry -> button(entry.label, buttonWidth(font, entry)) { choices.choose(entry) } },
            skip = if (choices.canSkip) {
                val label = decisions.decisionTexts.skipLabel(prompt.ruleModuleId)
                button(label, buttonWidth(font, label)) { choices.skip() }
            } else {
                null
            },
        )
    }

    /**
     * 正在選好幾張牌時，建立選完後確認的按鈕。
     *
     * @param decisionKey 選牌所屬的決策。
     * @return 只有確認的按鈕。
     */
    private fun confirmButtonOf(decisionKey: String): Buttons {
        val label = Component.translatable(MinecraftMouseModeKeys.CONFIRM_SELECTION)
        return Buttons(
            decisionKey = decisionKey,
            prompt = null,
            entries = emptyList(),
            buttons = listOf(button(label, buttonWidth(font, label)) { decisions.confirmTileSelection() }),
            skip = null,
        )
    }

    /**
     * 建立一顆按鈕，位置由 [arrange] 決定。
     *
     * @param label 按鈕上的文字，供旁白使用。文字與牌另外畫。
     * @param width 按鈕寬度。
     * @param action 按下後的行為。
     * @return 按鈕。
     */
    private fun button(label: Component, width: Int, action: () -> Unit): Button = RestartableMarqueeButtonWidget.builder(label) { action() }
        .dimensions(0, 0, width, MouseModeHudLayout.ACTION_HEIGHT)
        .build()
        .apply {
            showsMessage = false
            drawsDarkPlate = true
        }

    /**
     * 擺放按鈕。等待伺服器確認最終提交期間停用全部按鈕，還沒選夠牌時停用確認的按鈕。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     * @return 按鈕與倒數的位置。
     */
    private fun arrange(width: Int, height: Int, hand: MouseModeHandArea?): MouseModeActionLayout {
        val shown = current
        val layout = MouseModeHudLayout(width, height, config()).actions(
            widths = shown?.buttons.orEmpty().map { it.width },
            skipWidth = shown?.skip?.width,
            hand = hand,
        )
        if (shown == null) return layout
        val active = !decisions.isSubmissionPending(shown.decisionKey) && (shown.prompt != null || decisions.currentTileSelectionConfirmable() == true)
        shown.buttons.zip(layout.buttons).forEach { (button, area) -> button.moveTo(area) }
        layout.skip?.let { shown.skip?.moveTo(it) }
        shown.all.forEach { it.active = active }
        return layout
    }

    /** 把按鈕移到指定的範圍。 */
    private fun Button.moveTo(area: ScreenRectangle) {
        x = area.left()
        y = area.top()
    }

    /**
     * 游標是否在任何一顆按鈕上。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 在按鈕上時為 true，停用的按鈕也算。
     */
    fun contains(mouseX: Double, mouseY: Double): Boolean = current?.all.orEmpty().any { it.contains(mouseX, mouseY) }

    /** 座標是否在按鈕的範圍內。 */
    private fun Button.contains(mouseX: Double, mouseY: Double): Boolean = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height

    /**
     * 一個位置上的按鈕。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 按鈕，停用的也算。沒有按鈕時為 null。
     */
    fun buttonAt(mouseX: Double, mouseY: Double): Button? = current?.all.orEmpty().lastOrNull { it.contains(mouseX, mouseY) }

    /**
     * 一個位置上的按鈕是哪一個動作。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 按下就會送出的動作。沒有按鈕、按鈕停用或還要選牌時為 null。
     */
    fun actionAt(mouseX: Double, mouseY: Double): PlayerDecisionActionDto? {
        val shown = current ?: return null
        val index = shown.buttons.indexOf(buttonAt(mouseX, mouseY)?.takeIf { it.active })
        val token = (shown.entries.getOrNull(index)?.intent as? DecisionEntryIntent.SubmitAction)?.token ?: return null
        return shown.prompt?.actions?.firstOrNull { it.token == token }
    }

    /** 確認選牌的按鈕中心，供自動測試把游標放在上面。沒有在選好幾張牌時為 null。 */
    val confirmButtonCenter: Pair<Int, Int>?
        get() = current?.takeIf { it.prompt == null }?.buttons?.singleOrNull()?.let { it.x + it.width / 2 to it.y + it.height / 2 }

    /**
     * 一個動作的按鈕中心，供自動測試把游標放在上面。
     *
     * @param token 動作的權威 token，或規則選擇的選項識別碼。
     * @return 按鈕中心的 GUI 座標。沒有這個動作時為 null。
     */
    fun buttonCenter(token: String): Pair<Int, Int>? {
        val shown = current ?: return null
        val index = shown.entries.indexOfFirst {
            when (val intent = it.intent) {
                is DecisionEntryIntent.SubmitAction -> intent.token == token
                is DecisionEntryIntent.ChooseRuleDecisionOption -> intent.optionId == token
                else -> false
            }
        }
        return shown.buttons.getOrNull(index)?.let { it.x + it.width / 2 to it.y + it.height / 2 }
    }

    /**
     * 畫出按鈕、說明文字與倒數。
     *
     * @param context 本幀繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     */
    fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float, hand: MouseModeHandArea?) {
        val layout = arrange(context.guiWidth(), context.guiHeight(), hand)
        val shown = current
        val now = measuringTimeNow()
        shown?.all?.asReversed()?.forEachIndexed { order, button ->
            val progress = MouseModePromptAnimation.buttonProgress(now - shownAt, order)
            context.pose().pushPose()
            context.pose().translate((1 - progress) * MouseModePromptAnimation.SLIDE_DISTANCE, 0f, 0f)
            renderButton(context, button, progress, mouseX, mouseY, delta) {
                val entry = shown.entries.getOrNull(shown.buttons.indexOf(button))
                if (entry == null) {
                    drawLabel(context, button.message, button.x + button.width / 2, button.y, button.active)
                } else {
                    drawContent(context, decisions, entry, button.x, button.y, button.active)
                }
            }
            context.pose().popPose()
        }
        drawLines(context, layout, linesOf(shown?.prompt, context.guiWidth()))
        if (decisions.decisionKey != countdownDecision) {
            countdownDecision = decisions.decisionKey
            countdownStartedAt = now
        }
        decisions.currentTimerParts(warnsAtEnd = true)?.let {
            drawCountdown(context, it, layout.countdown, MouseModePromptAnimation.countdownScale(now - countdownStartedAt))
        }
        val description = shown?.buttons?.indexOfFirst { it.contains(mouseX.toDouble(), mouseY.toDouble()) }?.let(shown.entries::getOrNull)?.let(::descriptionOf).orEmpty()
        if (description.isNotEmpty()) context.renderTooltip(font, description.flatMap { font.split(it, TOOLTIP_WIDTH) }, mouseX, mouseY)
    }

    /**
     * 手牌分析要放在哪裡，見 [MouseModeHudLayout.analysis]。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @param panelWidth 面板寬度。
     * @param panelHeight 面板高度。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     * @return 面板的範圍。
     */
    fun analysisArea(width: Int, height: Int, panelWidth: Int, panelHeight: Int, hand: MouseModeHandArea?): ScreenRectangle {
        val actions = arrange(width, height, hand)
        return MouseModeHudLayout(width, height, config()).analysis(
            width = panelWidth,
            height = panelHeight,
            hand = hand,
            actions = actions,
            texts = textArea(width, height, actions, linesOf(current?.prompt, width)),
        )
    }

    /**
     * 說明文字的範圍，見 [MouseModeHudLayout.texts]。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @param actions 按鈕與倒數的位置。
     * @param lines 由上而下的每一行與顏色。
     * @return 說明文字的範圍。沒有文字時為 null。
     */
    private fun textArea(width: Int, height: Int, actions: MouseModeActionLayout, lines: List<Pair<FormattedCharSequence, Int>>): ScreenRectangle? {
        val widest = lines.maxOfOrNull { (text, _) -> font.width(text) } ?: return null
        return MouseModeHudLayout(width, height, config()).texts(actions, width = widest, height = lines.size * TEXT_LINE_HEIGHT)
    }

    /**
     * 游標停在按鈕上時顯示的說明。
     *
     * @param entry 按鈕的動作。
     * @return 說明的每一段。沒有說明時為空清單。
     */
    private fun descriptionOf(entry: DecisionEntry): List<Component> = listOfNotNull(entry.cardBody, entry.cardHint, entry.description)

    /**
     * 按鈕上方的說明文字：選牌進度、規則選擇的步驟，或不是打牌觸發的決策是誰做了什麼。別人打出的牌在牌河標示，不另外說明。
     *
     * @param prompt 顯示按鈕的決策。沒有按鈕時為 null。
     * @param screenWidth 畫面寬度。
     * @return 由上而下的每一行與顏色。
     */
    private fun linesOf(prompt: PlayerDecisionPromptDto?, screenWidth: Int): List<Pair<FormattedCharSequence, Int>> {
        val maximumWidth = (screenWidth * TEXT_WIDTH_RATIO).toInt()
        val texts = if (prompt == null) {
            val selection = decisions.compactContent() as? CompactDecisionHudContent.TileSelection ?: return emptyList()
            listOfNotNull(
                Component.translatable(MinecraftHudKeys.TILE_SELECTION_IN_PROGRESS) to TITLE_COLOR,
                selection.description?.let { it to DETAIL_COLOR },
                tileSelectionDetailText(selection.progress) to DETAIL_COLOR,
            )
        } else {
            val calledByDiscard = prompt.triggerActionId == null || prompt.triggerActionId == BuiltInGameActionIds.DISCARD
            if (prompt.ruleDecision == null && calledByDiscard) return emptyList()
            listOfNotNull(decisionTriggerText(prompt, decisions.decisionTexts, decisions::resolveTriggerPlayerName)?.let { it to TITLE_COLOR })
        }
        return texts.flatMap { (text, color) -> font.split(text, maximumWidth).map { it to color } }
    }

    /**
     * 靠右對齊畫出說明文字，避開倒數。
     *
     * @param context 本幀繪製環境。
     * @param layout 按鈕與倒數的位置。
     * @param lines 由上而下的每一行與顏色。
     */
    private fun drawLines(context: GuiGraphics, layout: MouseModeActionLayout, lines: List<Pair<FormattedCharSequence, Int>>) {
        val area = textArea(context.guiWidth(), context.guiHeight(), layout, lines) ?: return
        lines.forEachIndexed { index, (text, color) -> context.drawString(font, text, area.right() - font.width(text), area.top() + index * TEXT_LINE_HEIGHT, color) }
    }

    /** 按鈕與倒數的繪製。版面編輯器的預覽也使用這裡。 */
    companion object {
        /** 倒數文字的放大倍率。 */
        private const val COUNTDOWN_SCALE: Float = 2.5f

        /** 按鈕文字的放大倍率。 */
        private const val LABEL_SCALE: Float = 1.5f

        /** 按鈕左右的留白。 */
        private const val PADDING: Int = 6

        /** 按鈕的最小寬度。 */
        private const val MINIMUM_WIDTH: Int = 44

        /** 按鈕中牌面的寬度。 */
        private const val TILE_WIDTH: Int = 15

        /** 按鈕中牌面的高度。 */
        private const val TILE_HEIGHT: Int = 20

        /** 相鄰牌面的間距。 */
        private const val TILE_GAP: Int = 1

        /** 牌面與文字的間距。 */
        private const val LABEL_GAP: Int = 5

        /** 說明文字的行高。 */
        private const val TEXT_LINE_HEIGHT: Int = 11

        /** 說明文字最多佔畫面寬度的比例。 */
        private const val TEXT_WIDTH_RATIO: Double = 0.4

        /** 按鈕說明的最大寬度。 */
        private const val TOOLTIP_WIDTH: Int = 220

        /** 說明文字第一行的顏色。 */
        private const val TITLE_COLOR: Int = 0xFFD54F

        /** 其他說明文字的顏色。 */
        private const val DETAIL_COLOR: Int = 0xFFFFFF

        /** 按鈕文字的顏色。 */
        private const val LABEL_COLOR: Int = 0xFFFFFF

        /** 停用的按鈕文字的顏色。 */
        private const val DISABLED_LABEL_COLOR: Int = 0xA0A0A0

        /**
         * 要在按鈕上畫的牌面。要到手牌中選牌的動作不畫，可以選的牌直接在手牌標示。
         *
         * @param entry 按鈕的動作。
         * @return 牌面資源鍵。
         */
        private fun tilesOf(entry: DecisionEntry): List<String> = if (entry.intent == DecisionEntryIntent.BeginRuleDecisionTileSelection) emptyList() else entry.previewTileAssetKeys

        /**
         * 按鈕中牌面佔的寬度。
         *
         * @param entry 按鈕的動作。
         * @return 寬度。沒有牌面時為 0。
         */
        private fun tilesWidth(entry: DecisionEntry): Int {
            if (entry.previewTileRange != null) return TILE_WIDTH * 2 + TILE_GAP * 2 + TileFaceRangeSeparator.WIDTH
            val count = tilesOf(entry).size
            return if (count == 0) 0 else count * TILE_WIDTH + (count - 1) * TILE_GAP
        }

        /**
         * 按鈕放得下牌面與文字的寬度。
         *
         * @param font 量測文字的字型。
         * @param entry 按鈕的動作。
         * @return 寬度。
         */
        fun buttonWidth(font: Font, entry: DecisionEntry): Int {
            val tiles = tilesWidth(entry).let { if (it == 0) 0 else it + LABEL_GAP }
            return (PADDING * 2 + tiles + labelWidth(font, entry.label)).coerceAtLeast(MINIMUM_WIDTH)
        }

        /**
         * 只有文字的按鈕，例如跳過，放得下文字的寬度。
         *
         * @param font 量測文字的字型。
         * @param label 按鈕上的文字。
         * @return 寬度。
         */
        fun buttonWidth(font: Font, label: Component): Int = (PADDING * 2 + labelWidth(font, label)).coerceAtLeast(MINIMUM_WIDTH)

        /** 放大後的按鈕文字寬度。 */
        private fun labelWidth(font: Font, label: Component): Int = ceil(font.width(label) * LABEL_SCALE).toInt()

        /**
         * 以指定的不透明度畫出一顆按鈕與上面的內容。原版按鈕繪製時會重設著色，所以內容另外套用。
         *
         * @param context 本幀繪製環境。
         * @param button 按鈕。
         * @param opacity 不透明度。
         * @param mouseX 滑鼠的水平位置。
         * @param mouseY 滑鼠的垂直位置。
         * @param delta 這一幀的時間進度。
         * @param content 畫出按鈕上的內容。
         */
        fun renderButton(context: GuiGraphics, button: Button, opacity: Float, mouseX: Int, mouseY: Int, delta: Float, content: () -> Unit) {
            button.setAlpha(opacity)
            button.render(context, mouseX, mouseY, delta)
            context.flush()
            context.setColor(1f, 1f, 1f, opacity)
            content()
            context.flush()
            context.setColor(1f, 1f, 1f, 1f)
        }

        /**
         * 畫出放大的按鈕文字。
         *
         * @param context 本幀繪製環境。
         * @param label 文字。
         * @param centerX 文字的水平中心。
         * @param top 按鈕上界。
         * @param active 按鈕是否可以按。
         */
        fun drawLabel(context: GuiGraphics, label: Component, centerX: Int, top: Int, active: Boolean) {
            val font = Minecraft.getInstance().font
            context.pose().pushPose()
            context.pose().translate(centerX - font.width(label) * LABEL_SCALE / 2, top + (MouseModeHudLayout.ACTION_HEIGHT - TEXT_HEIGHT * LABEL_SCALE) / 2, 0f)
            context.pose().scale(LABEL_SCALE, LABEL_SCALE, 1f)
            context.drawString(font, label, 0, 0, if (active) LABEL_COLOR else DISABLED_LABEL_COLOR)
            context.pose().popPose()
        }

        /**
         * 在按鈕上畫出牌面與文字，整體置中。鳴取的那張上方有標記。
         *
         * @param context 本幀繪製環境。
         * @param decisions 提供牌面的繪製。
         * @param entry 按鈕的動作。
         * @param left 按鈕左界。
         * @param top 按鈕上界。
         * @param active 按鈕是否可以按。
         */
        fun drawContent(context: GuiGraphics, decisions: PlayerDecisionHudController, entry: DecisionEntry, left: Int, top: Int, active: Boolean) {
            val font = Minecraft.getInstance().font
            val tilesWidth = tilesWidth(entry)
            val contentWidth = labelWidth(font, entry.label) + if (tilesWidth == 0) 0 else tilesWidth + LABEL_GAP
            var x = left + (buttonWidth(font, entry) - contentWidth) / 2
            val marked = entry.claimedTileIndex != null && entry.previewTileRange == null
            val tileTop = top + (MouseModeHudLayout.ACTION_HEIGHT - TILE_HEIGHT) / 2 + if (marked) MARKED_TILE_OFFSET else 0
            val range = entry.previewTileRange
            if (range != null) {
                decisions.renderTileFace(context, range.firstAssetKey, x, tileTop, TILE_WIDTH, TILE_HEIGHT)
                val separatorLeft = x + TILE_WIDTH + TILE_GAP
                TileFaceRangeSeparator.renderGui(context, separatorLeft, tileTop, TileFaceRangeSeparator.WIDTH, TILE_HEIGHT, scale = 1)
                decisions.renderTileFace(context, range.lastAssetKey, separatorLeft + TileFaceRangeSeparator.WIDTH + TILE_GAP, tileTop, TILE_WIDTH, TILE_HEIGHT)
            } else {
                tilesOf(entry).forEachIndexed { index, assetKey ->
                    val tileLeft = x + index * (TILE_WIDTH + TILE_GAP)
                    decisions.renderTileFace(context, assetKey, tileLeft, tileTop, TILE_WIDTH, TILE_HEIGHT)
                    if (index == entry.claimedTileIndex) drawMarker(context, tileLeft + TILE_WIDTH / 2, tileTop - ClaimedTileMarker.height - 1)
                }
            }
            if (tilesWidth > 0) x += tilesWidth + LABEL_GAP
            drawLabel(context, entry.label, x + labelWidth(font, entry.label) / 2, top, active)
        }

        /**
         * 畫出標示鳴取牌的倒三角形。
         *
         * @param context 本幀繪製環境。
         * @param centerX 水平中心。
         * @param top 上界。
         */
        private fun drawMarker(context: GuiGraphics, centerX: Int, top: Int) {
            ClaimedTileMarker.ROW_WIDTHS.forEachIndexed { row, width ->
                val left = centerX - width / 2
                context.fill(left, top + row, left + width, top + row + 1, ClaimedTileMarker.COLOR)
            }
        }

        /**
         * 靠左對齊畫出放大的倒數與深色底框。底框跟著數字的寬度縮短，四邊離數字一樣遠。
         *
         * @param context 本幀繪製環境。
         * @param parts 倒數文字片段。沒有片段時不畫底框。
         * @param area 倒數的範圍。
         * @param growth 以底框的中心再放大幾倍。
         */
        fun drawCountdown(context: GuiGraphics, parts: List<DecisionTimerPart>, area: ScreenRectangle, growth: Float = 1f) {
            if (parts.isEmpty()) return
            val font = Minecraft.getInstance().font
            val height = area.height()
            val digitsWidth = (parts.sumOf { font.width(it.text) } - LETTER_SPACING) * COUNTDOWN_SCALE
            val digitsHeight = DIGIT_HEIGHT * COUNTDOWN_SCALE
            val padding = (height - digitsHeight) / 2
            val width = (digitsWidth + padding * 2).roundToInt()
            context.pose().pushPose()
            context.pose().translate(area.left().coerceAtMost(context.guiWidth() - width) + width / 2f, area.top() + height / 2f, 0f)
            context.pose().scale(growth, growth, 1f)
            context.pose().translate(-width / 2f, -height / 2f, 0f)
            context.fillBackground(InterfaceBackground.WORLD_PLAYER_INFO, 0, 0, width, height, DARK_PLATE_COLOR)
            context.pose().translate((width - digitsWidth) / 2, padding, 0f)
            context.pose().scale(COUNTDOWN_SCALE, COUNTDOWN_SCALE, 1f)
            // 底框已經夠深，不加文字陰影，右側與下方才不會看起來比較窄。
            context.drawDecisionTimerParts(font, parts, x = 0, y = 0, shadow = false)
            context.pose().popPose()
        }

        /** 數字的可見高度。 */
        private const val DIGIT_HEIGHT: Int = 7

        /** 每個字後面的間隔，最後一個字之後看不見。 */
        private const val LETTER_SPACING: Int = 1

        /** 按鈕文字的可見高度。 */
        private const val TEXT_HEIGHT: Int = 8

        /** 有鳴牌標記時，牌面往下讓出的距離。 */
        private const val MARKED_TILE_OFFSET: Int = 3
    }
}
