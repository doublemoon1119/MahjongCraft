package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.ScoreChangeColors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.HandReadinessRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorIconResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.windText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceRangeSeparator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.signedScoreText
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.uuid.Uuid

/**
 * 畫在畫面上的本局資訊與各家資訊，滑鼠模式與牌譜回放選某一家的視角時共用。
 *
 * - 各家資訊的方向與從鏡頭看過去的相同，位置依玩家在 HUD 位置編輯器的設定。
 * - 與已經放好的資訊重疊時往下讓開。
 * - 輪到的那一家外面圍一圈亮黃色的框。
 *
 * @property portraits 頭像繪製器。
 * @property tileFaces 牌面繪製器。
 * @property indicatorTexts 將公開指示器轉成文字與顏色。
 * @property indicatorIcons 找出公開指示器旁邊的圖示與牌面範圍。
 * @property positions 各個 HUD 的位置。
 */
class MouseModeInfoPanels(
    private val portraits: PlayerPortraitRenderer,
    private val tileFaces: MahjongTileFaceRenderer,
    private val indicatorTexts: PublicPlayerIndicatorTextResolver,
    private val indicatorIcons: PublicPlayerIndicatorIconResolver,
    private val positions: MouseModeHudPositions,
) {
    /**
     * 資訊框中頭像下方的一列。
     *
     * @property label 靠左的文字。
     * @property color 文字的 ARGB 顏色。
     * @property icon 文字前面的物品圖示。沒有時為 null。
     * @property tiles 文字後面的牌面範圍。沒有時為 null。
     * @property amount 靠右的分數增減與顏色。沒有時為 null。
     * @property waits 聽的牌。沒有時為 null。
     */
    internal class Row(
        val label: Component,
        val color: Int,
        val icon: ItemStack? = null,
        val tiles: TileFaceRange? = null,
        val amount: Pair<Component, Int>? = null,
        val waits: HandReadinessRow.Waits? = null,
    )

    /**
     * 一家的資訊框。
     *
     * @property player 這一家。
     * @property name 顯示的名稱。
     * @property isDealer 是否為莊家。
     * @property rows 頭像下方的各列。
     * @property historyMatchId 牌譜的場次，頭像使用該場保存的 AI 外觀。不是牌譜時為 null。
     */
    internal class Box(val player: MahjongPlayerInfoEntry, val name: String, val isDealer: Boolean, val rows: List<Row>, val historyMatchId: Uuid?)

    /**
     * 本局資訊的內容。
     *
     * @property texts 每一行文字。
     * @property tiles 排在文字下方的牌面資源鍵。
     */
    internal class Round(val texts: List<Component>, val tiles: List<String>)

    /** 遊戲的文字繪製器。 */
    private val font get() = Minecraft.getInstance().font

    /**
     * 畫出來的一家資訊框。
     *
     * @property seatIndex 座位索引。
     * @property element 這一家使用哪一個位置設定，與畫面上的方向對應。
     * @property area 資訊框在畫面上的範圍。
     */
    internal data class DrawnBox(val seatIndex: Int, val element: MouseModeHudElement, val area: ScreenRectangle)

    /**
     * 整理一家要顯示的內容，公開指示器各佔一列。
     *
     * @param player 這一家。
     * @param name 顯示的名稱。
     * @param isDealer 是否為莊家。
     * @param firstRows 排在公開指示器前面的各列。
     * @param readiness 排在公開指示器後面、關於聽的牌的各列。
     * @param historyMatchId 牌譜的場次。不是牌譜時為 null。
     * @return 資訊框的內容。
     */
    internal fun box(
        player: MahjongPlayerInfoEntry,
        name: String,
        isDealer: Boolean,
        firstRows: List<Row> = emptyList(),
        readiness: List<HandReadinessRow> = emptyList(),
        historyMatchId: Uuid? = null,
    ): Box {
        val indicators = player.indicators.map { indicator ->
            val (label, color) = indicatorTexts.resolve(indicator)
            Row(label = label, color = color, icon = indicatorIcons.resolve(indicator), tiles = indicatorIcons.resolveTileRange(indicator))
        }
        val hand = readiness.map { row ->
            when (row) {
                is HandReadinessRow.Status -> Row(label = row.text, color = row.color)
                is HandReadinessRow.Waits -> Row(label = Component.empty(), color = TEXT_COLOR, waits = row)
            }
        }
        return Box(player = player, name = name, isDealer = isDealer, rows = firstRows + indicators + hand, historyMatchId = historyMatchId)
    }

    /**
     * 單獨顯示一家時資訊框的大小。
     *
     * @param box 資訊框的內容。
     * @return 寬度與高度。
     */
    internal fun boxSize(box: Box): Pair<Int, Int> = widthOf(box).coerceIn(MINIMUM_WIDTH, MAXIMUM_WIDTH) to heightOf(box)

    /**
     * 依設定的位置畫本局資訊。
     *
     * @param context 本次 GUI 繪製環境。
     * @param round 要畫的內容。
     * @param bounds 可以使用的畫面範圍。
     * @param appearance 翻開的牌使用的外觀。
     * @param occupied 已經放好的東西，本局資訊往下或往上讓開它們。
     * @return 畫出的範圍。沒有內容時為 null。
     */
    internal fun drawRound(
        context: GuiGraphics,
        round: Round,
        bounds: ScreenRectangle,
        appearance: MinecraftTileSetAppearanceDefinition,
        occupied: List<ScreenRectangle> = emptyList(),
    ): ScreenRectangle? {
        if (round.texts.isEmpty()) return null
        val (width, height) = roundSize(round)
        val area = layoutIn(bounds)
            .place(element = MouseModeHudElement.ROUND_INFO, width = width, height = height, occupied = occupied.map { it.movedBy(-bounds.left(), -bounds.top()) }, movesUp = true)
            .movedBy(bounds.left(), bounds.top())
        drawRoundAt(context, round, area, appearance)
        return area
    }

    /**
     * 畫各家的資訊。各家使用相同的寬度，分數變動時不會忽寬忽窄。
     *
     * @param context 本次 GUI 繪製環境。
     * @param boxes 要畫的各家。
     * @param playerCount 對局人數。
     * @param ownSeat 從哪個座位看。
     * @param bounds 可以使用的畫面範圍。
     * @param occupied 已經放好的東西，各家的資訊讓開它們。
     * @param turnSeat 輪到的座位。沒有時為 null。
     * @param drawsIcons 是否畫物品圖示。
     * @param ownScore 要與各家比較的自己的分數。不比較時為 null。
     * @param movesUp 下方放不下時是否改為往上讓開。
     * @param avoided 有空間時才讓開的東西。
     * @param screen 整個畫面的範圍，輪到的那一家外面的框留在裡面。
     * @return 畫出的資訊框。
     */
    internal fun drawPlayers(
        context: GuiGraphics,
        boxes: List<Box>,
        playerCount: Int,
        ownSeat: Int,
        bounds: ScreenRectangle,
        occupied: List<ScreenRectangle>,
        turnSeat: Int?,
        drawsIcons: Boolean,
        ownScore: Int?,
        movesUp: Boolean = false,
        avoided: List<ScreenRectangle> = emptyList(),
        screen: ScreenRectangle,
    ): List<DrawnBox> {
        if (boxes.isEmpty()) return emptyList()
        val sides = MahjongTableSeatLayout.forPlayerCount(playerCount)
        val layout = layoutIn(bounds)
        val width = boxes.maxOf(::widthOf).coerceIn(MINIMUM_WIDTH, MAXIMUM_WIDTH)
        val elements = boxes.map { MouseModeInfoSide.of(side = sides.sideOf(it.player.seatIndex), own = sides.sideOf(ownSeat)).element }
        val areas = layout.placePlayers(
            elements = elements.zip(boxes.map(::heightOf)),
            width = width,
            occupied = occupied.map { it.movedBy(-bounds.left(), -bounds.top()) },
            movesUp = movesUp,
            avoided = avoided.map { it.movedBy(-bounds.left(), -bounds.top()) },
        )
        return boxes.mapIndexed { index, box ->
            val seat = box.player.seatIndex
            val area = areas[index].movedBy(bounds.left(), bounds.top())
            drawBox(
                context = context,
                box = box,
                area = area,
                hasTurn = seat == turnSeat,
                drawsIcons = drawsIcons,
                comparedScore = ownScore.takeIf { seat != ownSeat },
                screen = screen,
            )
            DrawnBox(seatIndex = seat, element = elements[index], area = area)
        }
    }

    /**
     * 各個資訊在一個範圍內的位置，左上角為原點。
     *
     * @param bounds 可以使用的畫面範圍。
     * @return 位置。
     */
    private fun layoutIn(bounds: ScreenRectangle): MouseModeHudLayout = MouseModeHudLayout(bounds.width(), bounds.height(), positions.current)

    /** 平移一個範圍。 */
    private fun ScreenRectangle.movedBy(x: Int, y: Int): ScreenRectangle = ScreenRectangle(left() + x, top() + y, width(), height())

    /**
     * 在指定範圍畫本局資訊。
     *
     * @param context 本次 GUI 繪製環境。
     * @param round 要畫的內容。
     * @param area 範圍，大小與 [roundSize] 相同。
     * @param appearance 翻開的牌使用的外觀。
     */
    internal fun drawRoundAt(context: GuiGraphics, round: Round, area: ScreenRectangle, appearance: MinecraftTileSetAppearanceDefinition) {
        context.fillBackground(InterfaceBackground.WORLD_ROUND_INFO, area.left(), area.top(), area.right(), area.bottom(), BACKGROUND)
        round.texts.forEachIndexed { index, text ->
            context.drawString(font, text, area.left() + PADDING, area.top() + PADDING + index * ROW_HEIGHT, TEXT_COLOR)
        }
        val tilesTop = area.top() + PADDING + round.texts.size * ROW_HEIGHT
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
    internal fun roundSize(round: Round): Pair<Int, Int> {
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
     * 畫一家的資訊框。
     *
     * @param context 本次 GUI 繪製環境。
     * @param box 要畫的內容。
     * @param area 資訊框的範圍。
     * @param hasTurn 是否輪到這一家。
     * @param drawsIcons 是否畫物品圖示。
     * @param comparedScore 要比較的自己的分數，這時畫出這一家比自己多或少幾分。null 時畫這一家的分數。
     * @param screen 整個畫面的範圍，輪到的那一家外面的框留在裡面。
     */
    internal fun drawBox(
        context: GuiGraphics,
        box: Box,
        area: ScreenRectangle,
        hasTurn: Boolean,
        drawsIcons: Boolean,
        comparedScore: Int? = null,
        screen: ScreenRectangle,
    ) {
        val left = area.left()
        val right = area.right()
        val bottom = area.bottom()
        context.fillBackground(InterfaceBackground.WORLD_PLAYER_INFO, left, area.top(), right, bottom, BACKGROUND)
        if (hasTurn) drawTurnFrame(context, area, screen)
        val top = area.top() + PADDING
        portraits.renderGui(
            playerId = box.player.playerId,
            isAi = box.player.isAi,
            context = context,
            x = left + PADDING,
            y = top,
            size = PORTRAIT_SIZE,
            historyMatchId = box.historyMatchId,
        )
        val textLeft = left + PADDING + PORTRAIT_SIZE + PADDING
        var textRight = right - PADDING
        if (box.isDealer) {
            textRight -= font.width(PlayerInfoStyle.DEALER_MARK)
            context.drawString(font, PlayerInfoStyle.DEALER_MARK, textRight, top, PlayerInfoStyle.DEALER_COLOR)
            textRight -= COLUMN_GAP
        }
        val wind = windText(box.player.seatWind)
        textRight -= font.width(wind)
        context.drawString(font, wind, textRight, top, PlayerInfoStyle.WIND_COLOR)
        val name = fitClientText(box.name, textRight - COLUMN_GAP - textLeft, font::width)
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
    internal fun signedScore(amount: Long): Pair<Component, Int> = Component.literal(signedScoreText(amount)) to when {
        amount > 0 -> ScoreChangeColors.GAIN
        amount < 0 -> ScoreChangeColors.LOSS
        else -> TEXT_COLOR
    }

    /**
     * 在資訊框外面圍一圈亮黃色的框。中間隔一條深色的線，資源包的背景自帶金色邊框時也分得出來。
     *
     * @param context 本次 GUI 繪製環境。
     * @param area 資訊框的範圍。靠著畫面邊緣時框留在畫面內。
     * @param screen 整個畫面的範圍。
     */
    private fun drawTurnFrame(context: GuiGraphics, area: ScreenRectangle, screen: ScreenRectangle) {
        val reach = TURN_FRAME_WIDTH + TURN_FRAME_GAP
        val left = (area.left() - reach).coerceAtLeast(screen.left())
        val top = (area.top() - reach).coerceAtLeast(screen.top())
        val width = (area.right() + reach).coerceAtMost(screen.right()) - left
        val height = (area.bottom() + reach).coerceAtMost(screen.bottom()) - top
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
        row.waits?.let { waits ->
            drawWaits(context, waits, left, top)
            return
        }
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
     * 畫一列聽的牌，剩餘張數在各張牌的下方置中。
     *
     * @param context 本次 GUI 繪製環境。
     * @param waits 聽的牌，畫成一列。
     * @param left 左界。
     * @param top 上界。
     */
    private fun drawWaits(context: GuiGraphics, waits: HandReadinessRow.Waits, left: Int, top: Int) {
        waits.tiles.forEachIndexed { index, wait ->
            val x = left + index * (INDICATOR_WIDTH + WAIT_GAP)
            tileFaces.renderGui(context = context, assetKey = wait.assetKey, x = x, y = top, width = INDICATOR_WIDTH, height = INDICATOR_HEIGHT)
            wait.count?.let { count ->
                RenderSystem.enableBlend()
                context.drawString(font, count, x + (INDICATOR_WIDTH - font.width(count) + 1) / 2, top + INDICATOR_HEIGHT + ROW_SPACING, wait.color)
            }
        }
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
        val dealer = if (box.isDealer) font.width(PlayerInfoStyle.DEALER_MARK) + COLUMN_GAP else 0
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
        row.waits?.let { return it.tiles.size * (INDICATOR_WIDTH + WAIT_GAP) - WAIT_GAP }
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
     * 一列的高度。有牌面時容納牌面，聽的牌再加上下方已知的剩餘張數。
     *
     * @param row 這一列。
     * @return 高度。
     */
    private fun heightOf(row: Row): Int = when {
        row.waits != null -> INDICATOR_HEIGHT + ROW_SPACING + if (row.waits.hasCounts) ROW_HEIGHT else 0
        row.tiles != null -> TILE_HEIGHT + ROW_SPACING
        else -> ROW_HEIGHT
    }

    private companion object {
        /** 相鄰兩張聽的牌之間的距離。 */
        const val WAIT_GAP: Int = 5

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

        /** 框的背景。 */
        const val BACKGROUND: Int = 0xA8101722.toInt()

        /** 名稱、分數與本局資訊的文字顏色。 */
        const val TEXT_COLOR: Int = 0xFFFFFFFF.toInt()

        /** 輪到的那一家外框的顏色。 */
        const val TURN_COLOR: Int = 0xFFFFEB3B.toInt()

        /** 外框與資訊框之間深色線的顏色。 */
        const val TURN_GAP_COLOR: Int = 0xFF14100A.toInt()
    }
}
