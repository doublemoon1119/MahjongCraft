package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.remainingTileCountColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import net.minecraft.network.chat.Component

/**
 * 把一家聽的牌排成資訊框中的各列。
 *
 * @property texts 解析規則的狀態文字，例如日麻的振聽。
 * @property tileAssets 將牌轉為牌面。
 */
class MouseModeWaitRows(private val texts: DecisionTextResolver, private val tileAssets: MinecraftTileAssetRegistry) {
    /**
     * 排出一家聽的牌：先是整副手牌的狀態，再來是沒有限制的牌，最後是各種有限制的牌，限制寫在牌的上方。
     *
     * @param readiness 這一家的手牌分析。
     * @return 由上往下的各列。
     */
    internal fun rows(readiness: HandReadinessSnapshot): List<MouseModeInfoPanels.Row> = buildList {
        readiness.analysis.statusIndicatorId?.let { add(statusRow(readiness.ruleModuleId, it)) }
        groupWaits(readiness.analysis.waitingTiles).forEach { (availability, waits) ->
            if (availability != WaitingTileAvailabilityIds.WIN_AVAILABLE) add(statusRow(readiness.ruleModuleId, availability))
            waits.chunked(MouseModeInfoPanels.WAIT_COLUMNS).forEach { line ->
                add(MouseModeInfoPanels.Row(label = Component.empty(), color = STATUS_COLOR, waits = line.map(::cell)))
            }
        }
    }

    /** 一行狀態文字。 */
    private fun statusRow(ruleModuleId: String, statusId: String): MouseModeInfoPanels.Row = MouseModeInfoPanels.Row(label = texts.statusText(ruleModuleId, statusId), color = STATUS_COLOR)

    /** 一張聽的牌與剩餘張數。 */
    private fun cell(waiting: WaitingTileAvailability): MouseModeInfoPanels.WaitCell = MouseModeInfoPanels.WaitCell(
        assetKey = waiting.tile.toAssetKey(tileAssets),
        count = waiting.remainingCount.toString(),
        color = OPAQUE or remainingTileCountColor(waiting.remainingCount),
    )

    internal companion object {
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
