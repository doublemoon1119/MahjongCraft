package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.HandReadinessRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey

/**
 * 把一家聽的牌排成玩家資訊中的各列。
 *
 * @property texts 解析規則的狀態文字，例如日麻的振聽。
 * @property tileAssets 將牌轉為牌面。
 */
class HandReadinessRows(private val texts: DecisionTextResolver, private val tileAssets: MinecraftTileAssetRegistry) {
    /**
     * 排出一家聽的牌：先是整副手牌的狀態，再來是沒有限制的牌，最後是各種有限制的牌，限制寫在牌的上方。
     *
     * @param readiness 這一家的手牌分析。
     * @return 由上往下的各列。
     */
    fun rows(readiness: HandReadinessSnapshot): List<HandReadinessRow> = rows(readiness.ruleModuleId, readiness.analysis)

    /**
     * 排出一家聽的牌：先是整副手牌的狀態，再來是沒有限制的牌，最後是各種有限制的牌，限制寫在牌的上方。
     *
     * @param ruleModuleId 對局採用的規則。
     * @param analysis 這一家的手牌分析。
     * @return 由上往下的各列。
     */
    fun rows(ruleModuleId: String, analysis: HandReadinessAnalysis): List<HandReadinessRow> = buildList {
        analysis.statusIndicatorId?.let { add(statusRow(ruleModuleId, it)) }
        groupWaits(analysis.waitingTiles).forEach { (availability, waits) ->
            if (availability != WaitingTileAvailabilityIds.WIN_AVAILABLE) add(statusRow(ruleModuleId, availability))
            addAll(waitRows(waits.map(::cell)))
        }
    }

    /**
     * 排出一家聽的牌，不知道剩餘張數與狀態。
     *
     * @param waits 聽的牌。
     * @return 由上往下的各列。
     */
    fun rowsWithoutCounts(waits: List<Tile>): List<HandReadinessRow> = waitRows(waits.map { HandReadinessRow.Tile(assetKey = it.toAssetKey(tileAssets), count = null, color = 0) })

    /** 把聽的牌分成幾列。 */
    private fun waitRows(tiles: List<HandReadinessRow.Tile>): List<HandReadinessRow> = tiles.chunked(COLUMNS).map(HandReadinessRow::Waits)

    /** 一行狀態文字。 */
    private fun statusRow(ruleModuleId: String, statusId: String): HandReadinessRow = HandReadinessRow.Status(text = texts.statusText(ruleModuleId, statusId), color = STATUS_COLOR)

    /** 一張聽的牌與剩餘張數。 */
    private fun cell(waiting: WaitingTileAvailability): HandReadinessRow.Tile = HandReadinessRow.Tile(
        assetKey = waiting.tile.toAssetKey(tileAssets),
        count = waiting.remainingCount.toString(),
        color = OPAQUE or remainingTileCountColor(waiting.remainingCount),
    )

    internal companion object {
        /** 聽的牌一列最多幾張。 */
        const val COLUMNS: Int = 8

        /** 狀態文字的顏色。 */
        private const val STATUS_COLOR: Int = 0xFFFFB74D.toInt()

        /** 顏色中的不透明部分。 */
        private const val OPAQUE: Int = 0xFF000000.toInt()

        /**
         * 依和牌資格分組，沒有限制的牌排在最前面，其他依第一次出現的順序。
         *
         * @param waits 聽的牌。
         * @return 和牌資格識別碼與各自的牌。
         */
        fun groupWaits(waits: List<WaitingTileAvailability>): List<Pair<String, List<WaitingTileAvailability>>> = waits.groupBy { it.winAvailability }.toList()
            .sortedByDescending { (availability, _) -> availability == WaitingTileAvailabilityIds.WIN_AVAILABLE }
    }
}
