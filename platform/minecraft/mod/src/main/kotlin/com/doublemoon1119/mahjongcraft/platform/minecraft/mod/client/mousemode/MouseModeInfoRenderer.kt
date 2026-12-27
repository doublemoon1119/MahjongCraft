package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlStatusHudRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.playerInfoDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.windText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceRangeSeparator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelBreakdownStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.gameProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.shownChangesFor
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 滑鼠模式中畫在畫面邊緣的本局資訊與各家資訊，代替飄在牌桌上方的面板。
 *
 * - 各家資訊的方向與從鏡頭看過去的相同。玩家可以在 HUD 位置編輯器調整每一個的位置，預設讓開各家的外觀。
 * - 與已經放好的資訊重疊時往下讓開。
 * - 輪到的那一家外面圍一圈亮黃色的框。
 * - 玩家在空白處按住左鍵時，其他各家的分數改為與自己的分差。
 * - 牌牆中翻開的牌排在本局資訊的文字下方，牌牆藏起來時也看得到。
 * - 胡大牌演出與結算期間漸漸淡出，之後再淡入。進入與離開時跟著鏡頭淡入淡出。
 * - 不受面板顯示設定影響，因為在這個鏡頭下看不到牌桌上方的面板。
 *
 * @property camera 滑鼠模式的鏡頭。
 * @property roundInfo 提供本局資訊的文字。
 * @property playerInfo 牌桌上方的玩家資訊面板，期間不畫。
 * @property portraits 頭像繪製器。
 * @property tileFaces 牌面繪製器。
 * @property indicatorTexts 將公開指示器轉成文字與顏色。
 * @property indicatorIcons 找出公開指示器旁邊的圖示與牌面範圍。
 * @property displayNames 解析各家顯示的名稱。
 * @property automaticControls 畫面左側的自動操作清單，各家的資訊要讓開它。
 * @property positions 各個 HUD 的位置。
 * @property wall 找出牌牆中翻開的牌。
 * @property appearances 牌組外觀。
 * @property clock 計算淡入淡出的時鐘。
 */
class MouseModeInfoRenderer(
    private val camera: MouseModeCamera,
    private val roundInfo: RoundInfoPanelRenderer,
    private val playerInfo: PlayerInfoPanelRenderer,
    private val portraits: PlayerPortraitRenderer,
    private val tileFaces: MahjongTileFaceRenderer,
    private val indicatorTexts: PublicPlayerIndicatorTextResolver,
    private val indicatorIcons: PublicPlayerIndicatorIconResolver,
    private val displayNames: ClientPlayerDisplayNameResolver,
    private val automaticControls: AutomaticControlStatusHudRenderer,
    private val positions: MouseModeHudPositions,
    private val wall: MouseModeWall,
    private val appearances: ClientTileAppearanceResolver,
    private val clock: RealTimeClientMonotonicClock,
) {
    /**
     * 資訊框中頭像下方的一列。
     *
     * @property label 靠左的文字。
     * @property color 文字的 ARGB 顏色。
     * @property icon 文字前面的物品圖示。沒有時為 null。
     * @property tiles 文字後面的牌面範圍。沒有時為 null。
     * @property amount 靠右的分數增減與顏色。沒有時為 null。
     */
    private class Row(
        val label: Component,
        val color: Int,
        val icon: ItemStack? = null,
        val tiles: TileFaceRange? = null,
        val amount: Pair<Component, Int>? = null,
    )

    /**
     * 一家的資訊框。
     *
     * @property player 這一家。
     * @property name 顯示的名稱。
     * @property isDealer 是否為莊家。
     * @property rows 頭像下方的各列。
     */
    private class Box(val player: MahjongPlayerInfoEntry, val name: String, val isDealer: Boolean, val rows: List<Row>)

    /**
     * 本局資訊的內容。
     *
     * @property texts 每一行文字。
     * @property tiles 排在文字下方的牌面資源鍵。
     */
    private class Round(val texts: List<Component>, val tiles: List<String>)

    /** 正在顯示的牌桌與自己的座位。沒有顯示時為 null。 */
    private var seat: MouseModeSeat? = null

    /** 演出與結算期間為 0，平時為 1，之間是正在淡入淡出。 */
    var visibility = 1.0
        private set

    /** 上一幀的時間。沒有顯示時為 null。 */
    private var lastFrame: Duration? = null

    /** 最近一幀各家資訊框的範圍，以座位索引為鍵。 */
    private val boxAreas = mutableMapOf<Int, ScreenRectangle>()

    /**
     * 游標在哪一家的資訊框上。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 座位索引。不在資訊框上時為 null。
     */
    fun seatAt(mouseX: Double, mouseY: Double): Int? = boxAreas.entries.firstOrNull { (_, area) -> area.covers(mouseX, mouseY) }?.key

    /** 最近一幀各家資訊框的範圍，以畫面上的方向為鍵。 */
    private val sideAreas = mutableMapOf<MouseModeHudElement, ScreenRectangle>()

    /**
     * 畫面上正在顯示的資訊的範圍，包含自動操作清單。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 各個資訊的範圍，沒有顯示的不包含在內。
     */
    fun shownAreas(screenWidth: Int, screenHeight: Int): Map<MouseModeHudElement, ScreenRectangle> = buildMap {
        roundArea?.let { put(MouseModeHudElement.ROUND_INFO, it) }
        automaticArea(screenWidth, screenHeight)?.let { put(MouseModeHudElement.AUTOMATIC_CONTROL, it) }
        putAll(sideAreas)
    }

    /** 自動操作清單的範圍。沒有顯示時為 null。 */
    private fun automaticArea(screenWidth: Int, screenHeight: Int): ScreenRectangle? = automaticControls.currentPanel(screenWidth, screenHeight)?.layout?.bounds
        ?.let { ScreenRectangle(it.left, it.top, it.width, it.height) }

    /** 最近一幀本局資訊的範圍。沒有顯示時為 null。 */
    private var roundArea: ScreenRectangle? = null

    /**
     * 游標是否在任何一個資訊框上，這時點擊不會點到後面的牌桌。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 在資訊框上時為 true。
     */
    fun covers(mouseX: Double, mouseY: Double): Boolean = roundArea?.covers(mouseX, mouseY) == true || seatAt(mouseX, mouseY) != null

    /**
     * 一家資訊框的中心，供自動測試把游標放在上面。
     *
     * @param seatIndex 座位索引。
     * @return 中心的 GUI 座標。沒有顯示時為 null。
     */
    fun boxCenter(seatIndex: Int): Pair<Int, Int>? = boxAreas[seatIndex]?.let { (it.left() + it.right()) / 2 to (it.top() + it.bottom()) / 2 }

    /** 遊戲的文字繪製器。 */
    private val font get() = Minecraft.getInstance().font

    /** 讓牌桌上方的面板在期間不畫。只能在用戶端初始化時呼叫一次。 */
    fun register() {
        val replaced = { seat?.tableId?.takeIf { camera.isAway } }
        roundInfo.replacedTable = replaced
        playerInfo.replacedTable = replaced
    }

    /**
     * 指定要顯示哪張牌桌、從哪個座位看。離開後鏡頭回到玩家的視角之前繼續顯示同一張。
     *
     * @param seat 牌桌與座位。
     */
    fun show(seat: MouseModeSeat) {
        this.seat = seat
    }

    /**
     * 繪製這一幀的資訊。
     *
     * @param context 本次 GUI 繪製環境。
     */
    fun render(context: GuiGraphics) {
        boxAreas.clear()
        sideAreas.clear()
        roundArea = null
        val shown = seat ?: return
        if (!camera.isAway) {
            seat = null
            lastFrame = null
            visibility = 1.0
            return
        }
        if (Minecraft.getInstance().options.hideGui) return
        val entities = Minecraft.getInstance().level?.entitiesForRendering() ?: return
        val round = entities.firstOrNull { it is MahjongRoundInfoEntity && it.managedTableId == shown.tableId } as? MahjongRoundInfoEntity
        val players = entities.firstOrNull { it is MahjongPlayerInfoEntity && it.managedTableId == shown.tableId } as? MahjongPlayerInfoEntity
        val status = entities.firstOrNull { it is MahjongTableStatusEntity && it.managedTableId == shown.tableId } as? MahjongTableStatusEntity
        fade(visible = players?.isInvisible == false)
        val opacity = (visibility * camera.progress).toFloat()
        if (opacity < MINIMUM_OPACITY) return
        context.setColor(1f, 1f, 1f, opacity)
        RenderSystem.enableBlend()
        val layout = MouseModeHudLayout(context.guiWidth(), context.guiHeight(), positions.current)
        roundArea = round?.let {
            val tiles = wall.indicatorAssetKeys(Minecraft.getInstance(), shown.tableId, it.maximumFaceUpWallTiles)
            drawRound(context, Round(texts = roundInfo.texts(it.lines, it.offlinePaused), tiles = tiles), layout)
        }
        if (players != null) drawPlayers(context, players, shown, layout, status?.turnSeat, drawsIcons = opacity >= ICON_OPACITY)
        context.setColor(1f, 1f, 1f, 1f)
    }

    /**
     * 往完全顯示或完全消失前進一幀。
     *
     * @param visible 現在是否應該顯示。
     */
    private fun fade(visible: Boolean) {
        val now = clock.now()
        val step = (now - (lastFrame ?: now)) / FADE_TIME
        lastFrame = now
        visibility = (visibility + if (visible) step else -step).coerceIn(0.0, 1.0)
    }

    /**
     * 自動操作清單的位置，不與本局資訊重疊。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @param width 清單的寬度。
     * @param height 清單的高度。
     * @return 清單的範圍。
     */
    fun automaticControlArea(screenWidth: Int, screenHeight: Int, width: Int, height: Int): ScreenRectangle = MouseModeHudLayout(
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        config = positions.current,
    ).place(MouseModeHudElement.AUTOMATIC_CONTROL, width, height, listOfNotNull(roundArea))

    /**
     * 畫本局資訊。
     *
     * @param context 本次 GUI 繪製環境。
     * @param round 要畫的內容。
     * @param layout 各個資訊的位置。
     * @return 畫出的範圍。沒有內容時為 null。
     */
    private fun drawRound(context: GuiGraphics, round: Round, layout: MouseModeHudLayout): ScreenRectangle? {
        if (round.texts.isEmpty()) return null
        val (width, height) = roundSize(round)
        val area = layout.place(MouseModeHudElement.ROUND_INFO, width, height)
        drawRoundAt(context, round, area)
        return area
    }

    /**
     * 在指定範圍畫本局資訊。
     *
     * @param context 本次 GUI 繪製環境。
     * @param round 要畫的內容。
     * @param area 範圍，大小與 [roundSize] 相同。
     */
    private fun drawRoundAt(context: GuiGraphics, round: Round, area: ScreenRectangle) {
        context.fillBackground(InterfaceBackground.WORLD_ROUND_INFO, area.left(), area.top(), area.right(), area.bottom(), BACKGROUND)
        round.texts.forEachIndexed { index, text ->
            context.drawString(font, text, area.left() + PADDING, area.top() + PADDING + index * ROW_HEIGHT, TEXT_COLOR)
        }
        val tilesTop = area.top() + PADDING + round.texts.size * ROW_HEIGHT
        val appearance = appearances.resolve(seat?.tableId)
        round.tiles.forEachIndexed { index, assetKey ->
            tileFaces.renderGui(
                context = context,
                assetKey = assetKey,
                x = area.left() + PADDING + index % INDICATOR_COLUMNS * (INDICATOR_WIDTH + INDICATOR_GAP),
                y = tilesTop + index / INDICATOR_COLUMNS * (INDICATOR_HEIGHT + INDICATOR_GAP),
                width = INDICATOR_WIDTH,
                height = INDICATOR_HEIGHT,
                appearance = appearance,
            )
        }
        RenderSystem.enableBlend()
    }

    /**
     * 本局資訊的大小。
     *
     * @param round 內容，至少一行文字。
     * @return 寬度與高度。
     */
    private fun roundSize(round: Round): Pair<Int, Int> {
        val textWidth = round.texts.maxOf(font::width)
        val textHeight = round.texts.size * ROW_HEIGHT - ROW_SPACING
        if (round.tiles.isEmpty()) return PADDING * 2 + textWidth to PADDING * 2 + textHeight
        val columns = minOf(round.tiles.size, INDICATOR_COLUMNS)
        val rows = (round.tiles.size + INDICATOR_COLUMNS - 1) / INDICATOR_COLUMNS
        val tilesWidth = columns * (INDICATOR_WIDTH + INDICATOR_GAP) - INDICATOR_GAP
        val tilesHeight = rows * (INDICATOR_HEIGHT + INDICATOR_GAP) - INDICATOR_GAP
        return PADDING * 2 + max(textWidth, tilesWidth) to PADDING * 2 + textHeight + ROW_SPACING + tilesHeight
    }

    /**
     * 版面編輯器中範例內容的大小。
     *
     * @param element 本局資訊或某一家的資訊。
     * @return 寬度與高度。
     */
    internal fun previewSize(element: MouseModeHudElement): Pair<Int, Int> {
        if (element == MouseModeHudElement.ROUND_INFO) return roundSize(previewRound())
        val box = previewBox(element)
        return widthOf(box).coerceIn(MINIMUM_WIDTH, MAXIMUM_WIDTH) to heightOf(box)
    }

    /**
     * 在版面編輯器中畫出範例內容。
     *
     * @param context 本次 GUI 繪製環境。
     * @param element 本局資訊或某一家的資訊。
     * @param area 範圍，大小與 [previewSize] 相同。
     */
    internal fun renderPreview(context: GuiGraphics, element: MouseModeHudElement, area: ScreenRectangle) {
        if (element == MouseModeHudElement.ROUND_INFO) {
            drawRoundAt(context, previewRound(), area)
            return
        }
        // 按鈕的範例是鳴左邊玩家打出的牌。
        val hasTurn = element == MouseModeHudElement.PLAYER_LEFT
        drawBox(context, previewBox(element), area, hasTurn = hasTurn, drawsIcons = true)
    }

    /** 範例的本局資訊。 */
    private fun previewRound(): Round = Round(
        texts = roundInfo.texts(
            lines = listOf(
                RoundInfoLine(BuiltInRoundInfoLineKeys.ROUND_NUMBER, listOf(RoundInfoArgument.Number(MouseModeInfoPreview.ROUND_NUMBER))),
                RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(MouseModeInfoPreview.WALL_REMAINING))),
            ),
            offlinePaused = false,
        ),
        tiles = MouseModeWall.withFaceDown(listOf(MouseModeInfoPreview.INDICATOR), MouseModeInfoPreview.MAXIMUM_INDICATORS),
    )

    /**
     * 範例的一家資訊。自己的名稱與頭像是目前的玩家，其他家是 AI。
     *
     * @param element 要示範的那一家。
     * @return 資訊框的內容。
     */
    private fun previewBox(element: MouseModeHudElement): Box {
        val profile = Minecraft.getInstance().gameProfile
        val side = PREVIEW_PLAYERS.indexOf(element)
        val name = if (side == 0) profile.name else "AI $side"
        val player = MahjongPlayerInfoEntry(
            playerId = if (side == 0) profile.id.toKotlinUuid() else Uuid.fromLongs(0L, side.toLong()),
            playerName = name,
            isAi = side != 0,
            seatIndex = side,
            seatWind = Wind.entries[side],
            score = PREVIEW_SCORE,
            indicators = emptyList(),
        )
        return Box(player = player, name = name, isDealer = side == 0, rows = emptyList())
    }

    /**
     * 畫各家的資訊。各家使用相同的寬度，分數變動時不會忽寬忽窄。
     *
     * @param context 本次 GUI 繪製環境。
     * @param entity 各家的公開資訊。
     * @param seat 牌桌與自己的座位。
     * @param layout 各個資訊的位置。
     * @param turnSeat 輪到的座位。沒有時為 null。
     * @param drawsIcons 是否畫物品圖示。圖示不會變透明，淡出時先不畫。
     */
    private fun drawPlayers(
        context: GuiGraphics,
        entity: MahjongPlayerInfoEntity,
        seat: MouseModeSeat,
        layout: MouseModeHudLayout,
        turnSeat: Int?,
        drawsIcons: Boolean,
    ) {
        val players = entity.players
        if (seat.seatIndex !in players.indices) return
        val sides = MahjongTableSeatLayout.forPlayerCount(players.size)
        val boxes = players.map { box(it, entity) }
        val ownScore = players[seat.seatIndex].score.takeIf { (Minecraft.getInstance().screen as? MouseModeScreen)?.comparesScores == true }
        val width = boxes.maxOf(::widthOf).coerceIn(MINIMUM_WIDTH, MAXIMUM_WIDTH)
        val occupied = listOfNotNull(roundArea, automaticArea(context.guiWidth(), context.guiHeight())).toMutableList()
        boxes.forEach { box ->
            val side = MouseModeInfoSide.of(side = sides.sideOf(box.player.seatIndex), own = sides.sideOf(seat.seatIndex))
            val area = layout.place(side.element, width, heightOf(box), occupied)
            occupied += area
            boxAreas[box.player.seatIndex] = area
            sideAreas[side.element] = area
            drawBox(context, box, area, hasTurn = box.player.seatIndex == turnSeat, drawsIcons = drawsIcons, comparedScore = ownScore.takeIf { box.player.seatIndex != seat.seatIndex })
        }
    }

    /**
     * 整理一家要顯示的內容。
     *
     * @param player 這一家。
     * @param entity 所屬的公開資訊。
     * @return 資訊框的內容。
     */
    private fun box(player: MahjongPlayerInfoEntry, entity: MahjongPlayerInfoEntity): Box {
        val changes = entity.scoreChanges.shownChangesFor(player.seatIndex, entity.level().gameTime).map { (reasonId, delta) ->
            val (label, color) = indicatorTexts.resolve(PublicPlayerIndicator(reasonId))
            Row(
                label = label,
                color = OPAQUE or WorldPanelBreakdownStyle.dim(color and RGB),
                amount = signedScore(delta.toLong()),
            )
        }
        val indicators = player.indicators.map { indicator ->
            val (label, color) = indicatorTexts.resolve(indicator)
            Row(label = label, color = color, icon = indicatorIcons.resolve(indicator), tiles = indicatorIcons.resolveTileRange(indicator))
        }
        val name = playerInfoDisplayName(player) { id: Uuid ->
            displayNames.resolve(tableId = entity.managedTableId, playerId = id.toString(), isAiHint = true)
        }
        return Box(player = player, name = name, isDealer = entity.dealerPlayerId == player.playerId, rows = changes + indicators)
    }

    /**
     * 畫一家的資訊框。
     *
     * @param context 本次 GUI 繪製環境。
     * @param box 要畫的內容。
     * @param area 資訊框的範圍。
     * @param hasTurn 是否輪到這一家。
     * @param drawsIcons 是否畫物品圖示。
     * @param comparedScore 要比較的自己的分數，這時畫出這一家比自己多或少幾分。null 時畫這一家的分數。
     */
    private fun drawBox(
        context: GuiGraphics,
        box: Box,
        area: ScreenRectangle,
        hasTurn: Boolean,
        drawsIcons: Boolean,
        comparedScore: Int? = null,
    ) {
        val left = area.left()
        val right = area.right()
        val bottom = area.bottom()
        context.fillBackground(InterfaceBackground.WORLD_PLAYER_INFO, left, area.top(), right, bottom, BACKGROUND)
        if (hasTurn) drawTurnFrame(context, area)
        val top = area.top() + PADDING
        portraits.renderGui(
            playerId = box.player.playerId,
            isAi = box.player.isAi,
            context = context,
            x = left + PADDING,
            y = top,
            size = PORTRAIT_SIZE,
        )
        val textLeft = left + PADDING + PORTRAIT_SIZE + PADDING
        var textRight = right - PADDING
        if (box.isDealer) {
            textRight -= font.width(DEALER_MARK)
            context.drawString(font, DEALER_MARK, textRight, top, DEALER_COLOR)
            textRight -= COLUMN_GAP
        }
        val wind = windText(box.player.seatWind)
        textRight -= font.width(wind)
        context.drawString(font, wind, textRight, top, WIND_COLOR)
        val name = WorldPanelRenderer.fitText(font, box.name, textRight - COLUMN_GAP - textLeft)
        context.drawString(font, name, textLeft, top, TEXT_COLOR)
        val (score, scoreColor) = comparedScore?.let { signedScore(scoreDifference(box.player.score, ownScore = it)) } ?: (Component.literal(box.player.score.toString()) to TEXT_COLOR)
        context.drawString(font, score, textLeft, top + ROW_HEIGHT, scoreColor)
        var rowTop = top + HEADER_HEIGHT
        box.rows.forEach { row ->
            drawRow(context, row, left + PADDING, rowTop, right - PADDING, drawsIcons)
            rowTop += heightOf(row)
        }
    }

    /**
     * 帶正負號的分數與顏色。
     *
     * @param amount 增減或相差的分數。
     * @return 文字與 ARGB 顏色。
     */
    private fun signedScore(amount: Long): Pair<Component, Int> = Component.literal(signedScoreText(amount)) to when {
        amount > 0 -> GAIN_COLOR
        amount < 0 -> LOSS_COLOR
        else -> TEXT_COLOR
    }

    /**
     * 在資訊框外面圍一圈亮黃色的框。中間隔一條深色的線，資源包的背景自帶金色邊框時也分得出來。
     *
     * @param context 本次 GUI 繪製環境。
     * @param area 資訊框的範圍。靠著畫面邊緣時框留在畫面內。
     */
    private fun drawTurnFrame(context: GuiGraphics, area: ScreenRectangle) {
        val reach = TURN_FRAME_WIDTH + TURN_FRAME_GAP
        val left = (area.left() - reach).coerceAtLeast(0)
        val top = (area.top() - reach).coerceAtLeast(0)
        val width = (area.right() + reach).coerceAtMost(context.guiWidth()) - left
        val height = (area.bottom() + reach).coerceAtMost(context.guiHeight()) - top
        repeat(reach) { inset ->
            val color = if (inset < TURN_FRAME_WIDTH) TURN_COLOR else TURN_GAP_COLOR
            context.renderOutline(left + inset, top + inset, width - inset * 2, height - inset * 2, color)
        }
    }

    /**
     * 畫頭像下方的一列。
     *
     * @param context 本次 GUI 繪製環境。
     * @param row 要畫的內容。
     * @param left 左界。
     * @param top 上界。
     * @param right 右界。
     * @param drawsIcons 是否畫物品圖示。
     */
    private fun drawRow(context: GuiGraphics, row: Row, left: Int, top: Int, right: Int, drawsIcons: Boolean) {
        val textTop = top + (heightOf(row) - ROW_HEIGHT) / 2
        var x = left
        row.icon?.let { icon ->
            if (drawsIcons) drawIcon(context, icon, x, textTop)
            x += ICON_SIZE + ICON_GAP
        }
        context.drawString(font, row.label, x, textTop, row.color)
        x += font.width(row.label) + ICON_GAP
        row.tiles?.let { range -> drawTileRange(context, range, x, top) }
        row.amount?.let { (text, color) -> context.drawString(font, text, right - font.width(text), textTop, color) }
    }

    /**
     * 畫「第一張牌面 ~ 最後一張牌面」。
     *
     * @param context 本次 GUI 繪製環境。
     * @param range 牌面範圍。
     * @param left 左界。
     * @param top 上界。
     */
    private fun drawTileRange(context: GuiGraphics, range: TileFaceRange, left: Int, top: Int) {
        tileFaces.renderGui(context = context, assetKey = range.firstAssetKey, x = left, y = top, width = TILE_WIDTH, height = TILE_HEIGHT)
        val separatorLeft = left + TILE_WIDTH + ICON_GAP
        TileFaceRangeSeparator.renderGui(context, separatorLeft, top, TileFaceRangeSeparator.WIDTH, TILE_HEIGHT, scale = 1)
        RenderSystem.enableBlend()
        tileFaces.renderGui(
            context = context,
            assetKey = range.lastAssetKey,
            x = separatorLeft + TileFaceRangeSeparator.WIDTH + ICON_GAP,
            y = top,
            width = TILE_WIDTH,
            height = TILE_HEIGHT,
        )
    }

    /**
     * 畫縮小到文字高度的物品圖示。
     *
     * @param context 本次 GUI 繪製環境。
     * @param icon 物品。
     * @param left 左界。
     * @param top 上界。
     */
    private fun drawIcon(context: GuiGraphics, icon: ItemStack, left: Int, top: Int) {
        val scale = ICON_SIZE / ITEM_SIZE
        context.pose().pushPose()
        context.pose().translate(left.toFloat(), top.toFloat(), 0f)
        context.pose().scale(scale, scale, 1f)
        context.renderItem(icon, 0, 0)
        context.pose().popPose()
        RenderSystem.enableBlend()
    }

    /**
     * 完整顯示一家的內容需要的寬度。
     *
     * @param box 資訊框的內容。
     * @return 寬度。
     */
    private fun widthOf(box: Box): Int {
        val dealer = if (box.isDealer) font.width(DEALER_MARK) + COLUMN_GAP else 0
        val name = PORTRAIT_SIZE + PADDING + font.width(box.name) + COLUMN_GAP + font.width(windText(box.player.seatWind)) + dealer
        return PADDING * 2 + max(name, box.rows.maxOfOrNull(::widthOf) ?: 0)
    }

    /**
     * 完整顯示一列需要的寬度。
     *
     * @param row 這一列。
     * @return 寬度。
     */
    private fun widthOf(row: Row): Int {
        val icon = if (row.icon == null) 0 else ICON_SIZE + ICON_GAP
        val tiles = if (row.tiles == null) 0 else ICON_GAP * 3 + TILE_WIDTH * 2 + TileFaceRangeSeparator.WIDTH
        val amount = row.amount?.let { (text, _) -> COLUMN_GAP + font.width(text) } ?: 0
        return icon + font.width(row.label) + tiles + amount
    }

    /**
     * 一家資訊框的高度。
     *
     * @param box 資訊框的內容。
     * @return 高度。
     */
    private fun heightOf(box: Box): Int = PADDING * 2 + HEADER_HEIGHT - ROW_SPACING + box.rows.sumOf(::heightOf)

    /**
     * 一列的高度。有牌面時容納牌面。
     *
     * @param row 這一列。
     * @return 高度。
     */
    private fun heightOf(row: Row): Int = if (row.tiles == null) ROW_HEIGHT else TILE_HEIGHT + ROW_SPACING

    private companion object {
        /** 範例的各家，自己在第一個。 */
        val PREVIEW_PLAYERS: List<MouseModeHudElement> = listOf(
            MouseModeHudElement.PLAYER_SELF,
            MouseModeHudElement.PLAYER_RIGHT,
            MouseModeHudElement.PLAYER_ACROSS,
            MouseModeHudElement.PLAYER_LEFT,
        )

        /** 範例的分數。 */
        const val PREVIEW_SCORE: Int = 25_000

        /** 完全淡入或淡出的時間。 */
        val FADE_TIME: Duration = 300.milliseconds

        /** 低於這個不透明度時不畫。原版會把幾乎透明的文字畫成不透明。 */
        const val MINIMUM_OPACITY: Float = 0.05f

        /** 至少這麼不透明時才畫物品圖示。 */
        const val ICON_OPACITY: Float = 0.5f

        /** 框內四周的留白。 */
        const val PADDING: Int = 5

        /** 一列文字的高度，包含與下一列的間距。 */
        const val ROW_HEIGHT: Int = 11

        /** 相鄰兩列之間的間距。 */
        const val ROW_SPACING: Int = 2

        /** 頭像的邊長，與名稱和分數兩列同高。 */
        const val PORTRAIT_SIZE: Int = 20

        /** 名稱與分數兩列的高度。 */
        const val HEADER_HEIGHT: Int = ROW_HEIGHT * 2

        /** 同一列中兩個項目之間的距離。 */
        const val COLUMN_GAP: Int = 5

        /** 物品圖示的邊長。 */
        const val ICON_SIZE: Int = 9

        /** 圖示、牌面與文字之間的距離。 */
        const val ICON_GAP: Int = 2

        /** 原版畫物品圖示的邊長。 */
        const val ITEM_SIZE: Float = 16f

        /** 牌面的寬度。 */
        const val TILE_WIDTH: Int = 9

        /** 牌面的高度。 */
        const val TILE_HEIGHT: Int = 12

        /** 資訊框的最小寬度。 */
        const val MINIMUM_WIDTH: Int = 96

        /** 資訊框的最大寬度。 */
        const val MAXIMUM_WIDTH: Int = 150

        /** 本局資訊中翻開的牌的寬度。 */
        const val INDICATOR_WIDTH: Int = 12

        /** 本局資訊中翻開的牌的高度。 */
        const val INDICATOR_HEIGHT: Int = 16

        /** 相鄰兩張翻開的牌之間的距離。 */
        const val INDICATOR_GAP: Int = 1

        /** 翻開的牌一列最多幾張。 */
        const val INDICATOR_COLUMNS: Int = 8

        /** 輪到的那一家外框的粗細。 */
        const val TURN_FRAME_WIDTH: Int = 2

        /** 外框與資訊框之間深色線的粗細。 */
        const val TURN_FRAME_GAP: Int = 1

        /** 莊家的標記。 */
        const val DEALER_MARK: String = "●"

        /** 顏色中的不透明部分。 */
        const val OPAQUE: Int = 0xFF000000.toInt()

        /** 顏色中的 RGB 部分。 */
        const val RGB: Int = 0xFFFFFF

        /** 框的背景。 */
        const val BACKGROUND: Int = 0xA8101722.toInt()

        /** 名稱、分數與本局資訊的文字顏色。 */
        const val TEXT_COLOR: Int = 0xFFFFFFFF.toInt()

        /** 座風的文字顏色。 */
        const val WIND_COLOR: Int = 0xFFFFD45A.toInt()

        /** 莊家標記的顏色。 */
        const val DEALER_COLOR: Int = 0xFFFF9D45.toInt()

        /** 輪到的那一家外框的顏色。 */
        const val TURN_COLOR: Int = 0xFFFFEB3B.toInt()

        /** 外框與資訊框之間深色線的顏色。 */
        const val TURN_GAP_COLOR: Int = 0xFF14100A.toInt()

        /** 分數增加的顏色。 */
        const val GAIN_COLOR: Int = 0xFF7DDA8B.toInt()

        /** 分數減少的顏色。 */
        const val LOSS_COLOR: Int = 0xFFF07A7A.toInt()
    }
}
