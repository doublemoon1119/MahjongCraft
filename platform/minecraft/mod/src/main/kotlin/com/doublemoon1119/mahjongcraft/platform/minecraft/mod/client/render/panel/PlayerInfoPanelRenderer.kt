package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.ScoreChangeColors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.ClientPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.playerInfoDisplayName
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileFaceRangeSeparator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelBreakdownStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.signedScoreText
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.shownChangesFor
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import kotlin.uuid.Uuid

/**
 * 繪製各座位頭頂後方的雙面公開資訊，牌桌上的玩家資訊與畫面中的場景共用。不需要載入世界。
 *
 * @property portraits 繪製各玩家頭像的共用 renderer。
 * @property tileFaces 繪製公開指示器牌面範圍的共用牌面 renderer。
 * @property indicatorTextResolver 將公開指示器轉成文字與顏色。
 * @property indicatorIconResolver 找出公開指示器旁邊要畫的物品圖示與牌面範圍。
 * @property configStore 提供玩家資訊面板可見性設定。
 * @property displayNames 依已授權描述解析需本地翻譯的角色名稱。
 */
class PlayerInfoPanelRenderer(
    private val portraits: PlayerPortraitRenderer,
    private val tileFaces: MahjongTileFaceRenderer,
    private val indicatorTextResolver: PublicPlayerIndicatorTextResolver,
    private val indicatorIconResolver: PublicPlayerIndicatorIconResolver,
    private val configStore: MahjongClientConfigStore,
    private val displayNames: ClientPlayerDisplayNameResolver,
) {
    /** 遊戲的文字繪製器。 */
    private val textRenderer
        get() = Minecraft.getInstance().font

    /** 畫指示器圖示的物品 renderer，與桌上點棒共用同一個物品外觀。 */
    private val itemRenderer
        get() = Minecraft.getInstance().itemRenderer

    /** 改以畫面邊緣的資訊代替這種面板的牌桌。沒有時為 null。 */
    var replacedTable: () -> Uuid? = { null }

    /**
     * 這張牌桌是否改以畫面邊緣的資訊代替面板。
     *
     * @param tableId 面板所屬的牌桌。不屬於任何牌桌時為 null。
     * @return 不必畫面板時為 true。
     */
    fun isReplacedAt(tableId: Uuid?): Boolean = tableId != null && tableId == replacedTable()

    /** 玩家是否要顯示玩家資訊面板。 */
    val isEnabled: Boolean
        get() = configStore.current.presentationVisibility.playerInfoEnabled

    /**
     * 繪製指定座位的資訊面板。玩家關閉玩家資訊面板時不畫。
     *
     * @param content 要顯示的公開玩家資訊。
     * @param matrices 目前模型矩陣，原點在桌子中心。
     * @param consumers 頂點緩衝。
     * @param shownSeat 依座位 index 判斷是否繪製該座位的面板。例如教學畫面的示意場景不畫鏡頭所在座位、會擋住視線的那一面。
     */
    fun render(
        content: PlayerInfoPanelContent,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        shownSeat: (Int) -> Boolean = { true },
    ) {
        if (!isEnabled) return
        val players = content.players.sortedBy { it.seatIndex }
        if (players.isEmpty()) return
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(players.size)
        val names = players.associate { player ->
            player.playerId to playerInfoDisplayName(player) { id ->
                displayNames.resolve(
                    tableId = content.tableId,
                    playerId = id.toString(),
                    isAiHint = true,
                )
            }
        }
        val scoreChanges = content.scoreChanges
        val shownChanges = players.associate { player ->
            player.seatIndex to scoreChanges.shownChangesFor(player.seatIndex, content.gameTime).map { (reasonId, delta) ->
                ScoreChangeLine(indicatorTextResolver.resolve(PublicPlayerIndicator(reasonId)), delta)
            }
        }
        val width = measureSharedWidth(
            players = players,
            dealerPlayerId = content.dealerPlayerId,
            names = names,
            shownChanges = shownChanges,
            readiness = content.readiness,
        )
        players.filter { shownSeat(it.seatIndex) }.forEach { player ->
            val shownChange = shownChanges[player.seatIndex].orEmpty()
            val side = rotateSide(seatLayout.sideOf(player.seatIndex), content.tableFacing.ordinal)
            matrices.pushPose()
            val offset = sideOffset(side)
            matrices.translate(offset.first, PANEL_HEIGHT, offset.second)
            matrices.mulPose(Axis.YP.rotationDegrees(side.yaw))
            matrices.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE)
            // 兩面背對背，只畫觀看者那一側的一面，兩面不會互相透出或閃爍。
            if (!WorldPanelRenderer.facesViewer(matrices)) matrices.mulPose(Axis.YP.rotationDegrees(180f))
            renderFace(
                player = player,
                isDealer = content.dealerPlayerId == player.playerId,
                shownChanges = shownChange,
                width = width,
                matrices = matrices,
                consumers = consumers,
                names = names,
                readiness = content.readiness[player.seatIndex].orEmpty(),
                historyMatchId = content.historyMatchId,
            )
            matrices.popPose()
        }
    }

    /**
     * 繪製單一玩家的正面資訊列與其餘公開指示器。
     *
     * @param player 要顯示的座位資訊。
     * @param isDealer 該玩家是否為莊家。
     * @param shownChanges 正在顯示的分數增減，依原因各一項。
     * @param width 所有玩家共用的面板寬度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供面板與文字頂點緩衝。
     * @param names 同一次繪製已解析的本地名稱。
     * @param readiness 關於聽的牌的各列。
     * @param historyMatchId 牌譜的場次。不是牌譜時為 null。
     */
    private fun renderFace(
        player: MahjongPlayerInfoEntry,
        isDealer: Boolean,
        shownChanges: List<ScoreChangeLine>,
        width: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        names: Map<Uuid, String>,
        readiness: List<HandReadinessRow>,
        historyMatchId: Uuid?,
    ) {
        val indicators = player.indicators.map(::indicatorRow)
        val height = PANEL_PADDING * 2 + FIRST_ROW_HEIGHT + SCORE_ROW_HEIGHT + shownChanges.size * SCORE_CHANGE_ROW_HEIGHT + indicators.sumOf { it.height().toDouble() }.toFloat() +
            readiness.sumOf { heightOf(it).toDouble() }.toFloat()
        val left = -width / 2f
        WorldPanelRenderer.drawPanel(
            background = InterfaceBackground.WORLD_PLAYER_INFO,
            left = left,
            top = -height / 2f,
            right = left + width,
            bottom = height / 2f,
            color = BACKGROUND,
            z = 0f,
            matrices = matrices,
            consumers = consumers,
        )
        val top = -height / 2f + PANEL_PADDING
        portraits.render(
            playerId = player.playerId,
            isAi = player.isAi,
            x = left + PANEL_PADDING,
            y = top,
            size = PORTRAIT_SIZE,
            alpha = 1f,
            z = TEXT_Z,
            matrices = matrices,
            consumers = consumers,
            historyMatchId = historyMatchId,
        )
        val nameX = left + PANEL_PADDING + PORTRAIT_SIZE + PORTRAIT_GAP
        val nameY = WorldPanelRenderer.textTopCenteredOn(top + PORTRAIT_SIZE / 2f)
        val suffixWidth = textRenderer.width(windText(player.seatWind)).toFloat() +
            if (isDealer) textRenderer.width(PlayerInfoStyle.DEALER_MARK) + COLUMN_GAP else 0f
        val displayName = names.getValue(player.playerId)
        val fitted = fitClientText(displayName, (left + width - PANEL_PADDING - nameX - suffixWidth).toInt(), textRenderer::width)
        WorldPanelRenderer.drawText(textRenderer, Component.literal(fitted), nameX, nameY, NAME_COLOR, TEXT_Z, matrices, consumers)
        var right = left + width - PANEL_PADDING
        if (isDealer) {
            WorldPanelRenderer.drawText(textRenderer, Component.literal(PlayerInfoStyle.DEALER_MARK), right - textRenderer.width(PlayerInfoStyle.DEALER_MARK), nameY, PlayerInfoStyle.DEALER_COLOR, TEXT_Z, matrices, consumers)
            right -= textRenderer.width(PlayerInfoStyle.DEALER_MARK) + COLUMN_GAP
        }
        val wind = windText(player.seatWind)
        WorldPanelRenderer.drawText(textRenderer, wind, right - textRenderer.width(wind), nameY, PlayerInfoStyle.WIND_COLOR, TEXT_Z, matrices, consumers)
        val scoreY = top + FIRST_ROW_HEIGHT
        val score = Component.literal(player.score.toString())
        val scoreX = left + (width - textRenderer.width(score)) / 2f
        WorldPanelRenderer.drawText(textRenderer, score, scoreX, scoreY, PlayerInfoStyle.SCORE_COLOR, TEXT_Z, matrices, consumers)
        var rowY = scoreY + SCORE_ROW_HEIGHT
        val changeColumns = scoreChangeColumns(shownChanges)
        val changeLeft = left + (width - changeColumns.width) / 2f
        shownChanges.forEach { line ->
            val (label, labelArgb) = line.label
            val labelColor = OPAQUE or WorldPanelBreakdownStyle.dim(labelArgb and 0xFFFFFF)
            val labelX = changeLeft + changeColumns.labelLeft
            WorldPanelRenderer.drawText(textRenderer, SCORE_CHANGE_BULLET, changeLeft, rowY, labelColor, TEXT_Z, matrices, consumers)
            WorldPanelRenderer.drawText(textRenderer, label, labelX, rowY, labelColor, TEXT_Z, matrices, consumers)
            val amount = line.amountText()
            val amountX = changeLeft + changeColumns.width - textRenderer.width(amount)
            val leader = Component.literal(
                WorldPanelBreakdownStyle.leader(textRenderer, amountX - labelX - textRenderer.width(label) - WorldPanelBreakdownStyle.LEADER_GAP * 2),
            )
            WorldPanelRenderer.drawText(
                renderer = textRenderer,
                text = leader,
                x = amountX - WorldPanelBreakdownStyle.LEADER_GAP - textRenderer.width(leader),
                y = rowY,
                color = OPAQUE or WorldPanelBreakdownStyle.LEADER_RGB,
                z = TEXT_Z,
                matrices = matrices,
                consumers = consumers,
            )
            val amountColor = if (line.delta > 0) ScoreChangeColors.GAIN else ScoreChangeColors.LOSS
            WorldPanelRenderer.drawText(
                renderer = textRenderer,
                text = amount,
                x = amountX,
                y = rowY,
                color = amountColor,
                z = TEXT_Z,
                matrices = matrices,
                consumers = consumers,
            )
            rowY += SCORE_CHANGE_ROW_HEIGHT
        }
        indicators.forEach { row ->
            val (text, color) = row.text
            val rowLeft = left + (width - row.width()) / 2f
            val centerY = rowY + row.height() / 2f
            val textY = if (row.tileRange == null) rowY else WorldPanelRenderer.textTopCenteredOn(centerY)
            row.icon?.let { icon -> renderIcon(icon, rowLeft, textY, matrices, consumers) }
            WorldPanelRenderer.drawText(
                renderer = textRenderer,
                text = text,
                x = rowLeft + row.iconWidth(),
                y = textY,
                color = color,
                z = TEXT_Z,
                matrices = matrices,
                consumers = consumers,
            )
            row.tileRange?.let { range ->
                renderTileRange(range, rowLeft + row.iconWidth() + textRenderer.width(text) + ICON_GAP, centerY, color, matrices, consumers)
            }
            rowY += row.height()
        }
        readiness.forEach { row ->
            renderReadiness(row, left + (width - widthOf(row)) / 2f, rowY, matrices, consumers)
            rowY += heightOf(row)
        }
    }

    /**
     * 畫一列關於聽的牌的內容，剩餘張數在各張牌的下方置中。
     *
     * @param row 這一列。
     * @param left 左緣。
     * @param top 上緣。
     * @param matrices 目前的模型矩陣。
     * @param consumers 頂點緩衝。
     */
    private fun renderReadiness(row: HandReadinessRow, left: Float, top: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        when (row) {
            is HandReadinessRow.Status -> WorldPanelRenderer.drawText(textRenderer, row.text, left, top, row.color, TEXT_Z, matrices, consumers)
            is HandReadinessRow.Waits -> row.tiles.forEachIndexed { index, wait ->
                val centerX = left + index * (RANGE_TILE_WIDTH + WAIT_GAP) + RANGE_TILE_WIDTH / 2f
                tileFaces.renderWorldPanel(
                    assetKey = wait.assetKey, centerX = centerX, centerY = top + PORTRAIT_SIZE / 2f, width = RANGE_TILE_WIDTH, height = PORTRAIT_SIZE,
                    alpha = 1f, z = TEXT_Z, matrices = matrices, consumers = consumers,
                )
                wait.count?.let { count ->
                    val textLeft = centerX - textRenderer.width(count) / 2f
                    WorldPanelRenderer.drawText(textRenderer, Component.literal(count), textLeft, top + PORTRAIT_SIZE + RANGE_ROW_PADDING, wait.color, TEXT_Z, matrices, consumers)
                }
            }
        }
    }

    /**
     * @param row 關於聽的牌的一列。
     * @return 這一列的寬度。
     */
    private fun widthOf(row: HandReadinessRow): Float = when (row) {
        is HandReadinessRow.Status -> textRenderer.width(row.text).toFloat()
        is HandReadinessRow.Waits -> row.tiles.size * (RANGE_TILE_WIDTH + WAIT_GAP) - WAIT_GAP
    }

    /**
     * @param row 關於聽的牌的一列。
     * @return 這一列的高度。
     */
    private fun heightOf(row: HandReadinessRow): Float = when (row) {
        is HandReadinessRow.Status -> INDICATOR_ROW_HEIGHT
        is HandReadinessRow.Waits -> PORTRAIT_SIZE + RANGE_ROW_PADDING + if (row.hasCounts) INDICATOR_ROW_HEIGHT else 0f
    }

    /**
     * 畫「第一張牌面 ~ 最後一張牌面」，牌面與玩家頭像同高。
     *
     * @param range 牌面範圍。
     * @param left 左緣。
     * @param centerY 牌面與波浪圖的垂直中心。
     * @param color 波浪圖的 ARGB 顏色，與同列文字相同。
     * @param matrices 目前的模型矩陣。
     * @param consumers 頂點緩衝。
     */
    private fun renderTileRange(range: TileFaceRange, left: Float, centerY: Float, color: Int, matrices: PoseStack, consumers: MultiBufferSource) {
        tileFaces.renderWorldPanel(
            assetKey = range.firstAssetKey, centerX = left + RANGE_TILE_WIDTH / 2f, centerY = centerY, width = RANGE_TILE_WIDTH, height = PORTRAIT_SIZE,
            alpha = 1f, z = TEXT_Z, matrices = matrices, consumers = consumers,
        )
        val separatorLeft = left + RANGE_TILE_WIDTH + ICON_GAP
        TileFaceRangeSeparator.renderWorldPanel(separatorLeft, centerY, color, 1f, TEXT_Z, matrices, consumers)
        val lastLeft = separatorLeft + TileFaceRangeSeparator.WIDTH + ICON_GAP
        tileFaces.renderWorldPanel(
            assetKey = range.lastAssetKey, centerX = lastLeft + RANGE_TILE_WIDTH / 2f, centerY = centerY, width = RANGE_TILE_WIDTH, height = PORTRAIT_SIZE,
            alpha = 1f, z = TEXT_Z, matrices = matrices, consumers = consumers,
        )
    }

    /**
     * @param indicator 公開指示器。
     * @return 這個指示器的一列。
     */
    private fun indicatorRow(indicator: PublicPlayerIndicator): IndicatorRow = IndicatorRow(
        text = indicatorTextResolver.resolve(indicator),
        icon = indicatorIconResolver.resolve(indicator),
        tileRange = indicatorIconResolver.resolveTileRange(indicator),
    )

    /**
     * 像物品欄圖示一樣把物品畫在面板上，左上角在 ([x], [y])。
     *
     * 面板座標往右、往下為正，朝向觀看者的是負 Z；物品模型往右、往上、朝向觀看者為正，所以繞 X 軸轉半圈對應過去。
     */
    private fun renderIcon(icon: ItemStack, x: Float, y: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        matrices.pushPose()
        // 整個圖示留在面板背景前面，不穿進背景。
        matrices.translate(x + ICON_SIZE / 2f, y + ICON_SIZE / 2f - ICON_TEXT_BASELINE_OFFSET, TEXT_Z - ICON_SIZE / 2f)
        matrices.scale(ICON_SIZE, -ICON_SIZE, -ICON_SIZE)
        itemRenderer.renderStatic(icon, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, matrices, consumers, null, 0)
        matrices.popPose()
    }

    /**
     * 一列公開指示器。
     *
     * @property text 文字與顏色。
     * @property icon 文字前面的物品圖示。沒有時為 null。
     * @property tileRange 文字後面的牌面範圍。沒有時為 null。
     */
    private inner class IndicatorRow(val text: Pair<Component, Int>, val icon: ItemStack?, val tileRange: TileFaceRange?) {
        /** 圖示與後面間距佔用的寬度。沒有圖示時為 0。 */
        fun iconWidth(): Float = if (icon == null) 0f else ICON_SIZE + ICON_GAP

        /** 牌面範圍與前面間距佔用的寬度。沒有牌面範圍時為 0。 */
        fun tileRangeWidth(): Float = if (tileRange == null) 0f else ICON_GAP * 3 + RANGE_TILE_WIDTH * 2 + TileFaceRangeSeparator.WIDTH

        /** 整列的寬度。 */
        fun width(): Float = iconWidth() + textRenderer.width(text.first) + tileRangeWidth()

        /** 整列的高度。有牌面範圍時容納與頭像同高的牌面。 */
        fun height(): Float = if (tileRange == null) INDICATOR_ROW_HEIGHT else PORTRAIT_SIZE + RANGE_ROW_PADDING
    }

    /**
     * 分數增減條列的欄位：條列符號、原因名稱，以及靠右對齊的增減。
     *
     * @param lines 要條列的增減。
     * @return 原因名稱的左界與整塊寬度。沒有增減時寬度為 0。
     */
    private fun scoreChangeColumns(lines: List<ScoreChangeLine>): ScoreChangeColumns {
        if (lines.isEmpty()) return ScoreChangeColumns(labelLeft = 0f, width = 0f)
        val labelLeft = textRenderer.width(SCORE_CHANGE_BULLET).toFloat()
        val labelWidth = lines.maxOf { textRenderer.width(it.label.first) }
        val amountWidth = lines.maxOf { textRenderer.width(it.amountText()) }
        return ScoreChangeColumns(labelLeft = labelLeft, width = labelLeft + labelWidth + SCORE_CHANGE_AMOUNT_GAP + amountWidth)
    }

    /**
     * 依名稱、分數與指示器文字量測所有玩家共用的面板寬度。
     *
     * @param players 本桌公開的玩家資訊。
     * @param dealerPlayerId 莊家玩家 ID。若與某位玩家相符，量測時預留莊家標記空間。
     * @param names 同一次繪製已解析的本地名稱。
     * @param shownChanges 各座位正在顯示的分數增減。顯示期間一併預留寬度。
     * @param readiness 各座位關於聽的牌的各列。
     * @return 介於最小與最大寬度之間的共用面板寬度。
     */
    private fun measureSharedWidth(
        players: List<MahjongPlayerInfoEntry>,
        dealerPlayerId: Uuid?,
        names: Map<Uuid, String>,
        shownChanges: Map<Int, List<ScoreChangeLine>>,
        readiness: Map<Int, List<HandReadinessRow>>,
    ): Float {
        var width = MIN_PANEL_WIDTH
        players.forEach { player ->
            val displayName = names.getValue(player.playerId)
            val header = PANEL_PADDING * 2 + PORTRAIT_SIZE + PORTRAIT_GAP +
                textRenderer.width(displayName.take(MAX_NAME_CHARACTERS)) + COLUMN_GAP + textRenderer.width(windText(player.seatWind)) +
                if (player.playerId == dealerPlayerId) textRenderer.width(PlayerInfoStyle.DEALER_MARK) + COLUMN_GAP else 0f
            val score = PANEL_PADDING * 2 + max(textRenderer.width(player.score.toString()).toFloat(), scoreChangeColumns(shownChanges[player.seatIndex].orEmpty()).width)
            val indicator = player.indicators.maxOfOrNull {
                PANEL_PADDING * 2 + indicatorRow(it).width()
            } ?: 0f
            val hand = readiness[player.seatIndex].orEmpty().maxOfOrNull { PANEL_PADDING * 2 + widthOf(it) } ?: 0f
            width = max(width, max(header, max(score, max(indicator, hand))))
        }
        return width.coerceAtMost(MAX_PANEL_WIDTH)
    }

    /**
     * 依桌面朝向將座位側別旋轉指定的四方位步數。
     *
     * @param side 未旋轉的桌面側別。
     * @param steps 順時針索引位移。會依四個方位取餘數。
     * @return 旋轉後的桌面側別。
     */
    private fun rotateSide(side: MahjongTableSide, steps: Int): MahjongTableSide {
        val order = listOf(MahjongTableSide.NORTH, MahjongTableSide.EAST, MahjongTableSide.SOUTH, MahjongTableSide.WEST)
        return order[(order.indexOf(side) + steps).mod(order.size)]
    }

    /**
     * 取得指定側別面板相對桌面中心的水平偏移。
     *
     * @param side 面板所屬桌面側別。
     * @return X、Z 軸偏移量。
     */
    private fun sideOffset(side: MahjongTableSide): Pair<Double, Double> = when (side) {
        MahjongTableSide.NORTH -> 0.0 to -PANEL_DISTANCE
        MahjongTableSide.EAST -> PANEL_DISTANCE to 0.0
        MahjongTableSide.SOUTH -> 0.0 to PANEL_DISTANCE
        MahjongTableSide.WEST -> -PANEL_DISTANCE to 0.0
    }

    private companion object {
        const val TEXT_SCALE = 0.014f
        const val PANEL_HEIGHT = 2.7
        const val PANEL_DISTANCE = 3.1
        const val TEXT_Z = -0.02f
        const val PANEL_PADDING = 7f
        const val PORTRAIT_SIZE = 12f
        const val PORTRAIT_GAP = 5f
        const val COLUMN_GAP = 5f
        const val FIRST_ROW_HEIGHT = 15f
        const val SCORE_ROW_HEIGHT = 12f
        const val INDICATOR_ROW_HEIGHT = 11f
        const val ICON_SIZE = 9f
        const val ICON_GAP = 2f

        /** 牌面範圍中每張牌的寬度，與牌面頭像相同的 3:4 比例。 */
        const val RANGE_TILE_WIDTH = PORTRAIT_SIZE * 3f / 4f

        /** 牌面範圍列在牌面上下多留的空間。 */
        const val RANGE_ROW_PADDING = 2f

        /** 相鄰兩張聽的牌之間的距離。 */
        const val WAIT_GAP = 5f

        /** 圖示比文字頂端略高一點，讓圖示中心對齊文字中央。 */
        const val ICON_TEXT_BASELINE_OFFSET = 0.5f
        const val MIN_PANEL_WIDTH = 104f
        const val MAX_PANEL_WIDTH = 176f
        const val MAX_NAME_CHARACTERS = 16
        const val BACKGROUND = 0xB01A2232.toInt()
        const val NAME_COLOR = 0xFFFFFFFF.toInt()
        const val SCORE_CHANGE_ROW_HEIGHT = 10f
        const val SCORE_CHANGE_AMOUNT_GAP = 20f
        const val OPAQUE = 0xFF000000.toInt()
        val SCORE_CHANGE_BULLET: Component = Component.literal(WorldPanelBreakdownStyle.BULLET)
    }
}

/**
 * 玩家資訊上條列的一項分數增減。
 *
 * @property label 原因名稱與顏色。
 * @property delta 這項原因的增減。
 */
private data class ScoreChangeLine(
    val label: Pair<Component, Int>,
    val delta: Int,
) {
    /** 增減文字，例如「+1000」「−1000」。 */
    fun amountText(): Component = Component.literal(signedScoreText(delta.toLong()))
}

/**
 * 分數增減條列的欄位。
 *
 * @property labelLeft 原因名稱相對整塊左界的位置。
 * @property width 整塊寬度。
 */
private data class ScoreChangeColumns(
    val labelLeft: Float,
    val width: Float,
)
