package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeInfoPanels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.covers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.player.resolvedPlayerNameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.HandReadinessRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 牌譜回放選某一家的視角時，固定在畫面上的本局資訊與各家資訊。樣子與位置和滑鼠模式旁觀時相同。
 *
 * @property roundInfo 提供本局資訊的文字。
 * @property panels 畫出本局資訊與各家資訊。
 */
internal class HistoryReplaySeatPanels(
    private val roundInfo: RoundInfoPanelRenderer,
    private val panels: MouseModeInfoPanels,
) {
    /**
     * 要畫的內容。
     *
     * @property lines 本局資訊的資料列。不顯示時為空。
     * @property wallTiles 牌牆中翻開的牌與補在後面的牌背的牌面資源鍵。
     * @property players 各家的公開資訊，依座位順序。
     * @property shownSeats 要畫出資訊的座位 index。
     * @property ownSeat 從哪個座位 index 看。
     * @property dealerSeat 莊家的座位 index。
     * @property turnSeat 輪到的座位 index。沒有輪到特定一家時為 null。
     * @property readiness 各座位 index 關於聽的牌的各列。
     */
    data class Content(
        val lines: List<RoundInfoLine>,
        val wallTiles: List<String>,
        val players: List<MahjongPlayerInfoEntry>,
        val shownSeats: Set<Int>,
        val ownSeat: Int,
        val dealerSeat: Int,
        val turnSeat: Int?,
        val readiness: Map<Int, List<HandReadinessRow>>,
    )

    /** 最近一幀各家資訊的範圍，以座位 index 為鍵。 */
    private var playerAreas: Map<Int, ScreenRectangle> = emptyMap()

    /** 最近一幀本局資訊的範圍。沒有畫出時為 null。 */
    private var roundArea: ScreenRectangle? = null

    /** 這一幀沒有要畫的內容，例如自由視角。 */
    fun clear() {
        playerAreas = emptyMap()
        roundArea = null
    }

    /**
     * 畫出這一幀的資訊。
     *
     * @param context 繪製上下文。
     * @param content 要畫的內容。
     * @param bounds 場景在畫面上的範圍。
     * @param occupied 場景上的按鈕等，資訊讓開它們。
     */
    fun render(context: GuiGraphics, content: Content, bounds: ScreenRectangle, occupied: List<ScreenRectangle>) {
        clear()
        roundArea = content.lines.takeIf { it.isNotEmpty() }?.let { lines ->
            panels.drawRound(
                context = context,
                round = MouseModeInfoPanels.Round(texts = roundInfo.texts(lines, offlinePaused = false), tiles = content.wallTiles),
                bounds = bounds,
                appearance = BuiltInMinecraftTileAppearances.DEFAULT,
                occupied = occupied,
            )
        }
        playerAreas = panels.drawPlayers(
            context = context,
            boxes = content.players.filter { it.seatIndex in content.shownSeats }.map { player ->
                panels.box(
                    player = player,
                    name = resolvedPlayerNameText(player.playerName).string,
                    isDealer = player.seatIndex == content.dealerSeat,
                    readiness = content.readiness[player.seatIndex].orEmpty(),
                )
            },
            playerCount = content.players.size,
            ownSeat = content.ownSeat,
            bounds = bounds,
            occupied = occupied + listOfNotNull(roundArea),
            turnSeat = content.turnSeat,
            drawsIcons = true,
            ownScore = null,
            movesUp = true,
        ).associate { it.seatIndex to it.area }
    }

    /**
     * 游標在哪一家的資訊上。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 座位 index。不在各家的資訊上時為 null。
     */
    fun playerAt(mouseX: Double, mouseY: Double): Int? = playerAreas.entries.firstOrNull { (_, area) -> area.covers(mouseX, mouseY) }?.key

    /**
     * 游標是否在任何一個資訊上，這時不會指到後面的牌。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 在資訊上時為 true。
     */
    fun covers(mouseX: Double, mouseY: Double): Boolean = roundArea?.covers(mouseX, mouseY) == true || playerAt(mouseX, mouseY) != null

    /**
     * 一家資訊的中心。
     *
     * @param seat 座位 index。
     * @return 水平與垂直座標。沒有畫出時為 null。
     */
    fun playerCenter(seat: Int): Pair<Double, Double>? = playerAreas[seat]?.let { (it.left() + it.right()) / 2.0 to (it.top() + it.bottom()) / 2.0 }
}
