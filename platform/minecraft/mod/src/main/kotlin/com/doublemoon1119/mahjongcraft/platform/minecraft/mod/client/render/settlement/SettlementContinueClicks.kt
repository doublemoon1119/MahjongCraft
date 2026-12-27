package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.PagedSettlementPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementPageConfirmationDto
import net.minecraft.world.entity.Entity
import java.util.WeakHashMap
import kotlin.uuid.Uuid

/**
 * 滑鼠模式中點擊結算面板的空白處，告訴伺服器這一頁看完了。旁觀的人沒有這項操作。
 *
 * @property json 網路訊息的序列化設定。
 */
class SettlementContinueClicks(private val json: NetworkJson) {
    /** 每個面板看完了哪一頁。面板消失後跟著回收。 */
    private val trackers = WeakHashMap<PagedSettlementPanel, SettlementContinueTracker>()

    /**
     * 本機玩家是否可以點空白處換頁，可以時面板要留位置放提示。
     *
     * @param tableId 面板所屬的牌桌。
     * @return 正以滑鼠模式打這張牌桌的對局時為 true。
     */
    internal fun isOffered(tableId: Uuid?): Boolean = tableId?.let(MouseModeHook::settlementClick)?.playing == true

    /**
     * 處理這一幀的點擊。每次畫面板時呼叫一次。
     *
     * @param P 結算面板實體的型別。
     * @param panel 結算面板。
     * @param elapsed 面板開始後經過的 tick。
     * @param onPlayer 最近一次點在可以查看明細的玩家上。
     * @return 要顯示的提示。沒有時為 null。
     */
    internal fun <P> update(panel: P, elapsed: Double, onPlayer: Boolean): SettlementContinuePrompt? where P : Entity, P : PagedSettlementPanel {
        val click = panel.managedTableId?.let(MouseModeHook::settlementClick)?.takeIf { it.playing } ?: return null
        val tracker = trackers.getOrPut(panel) { SettlementContinueTracker() }
        tracker.update(panel.pages(), elapsed, click.count, onPlayer)?.let { page ->
            MahjongChannels.settlementPageConfirmation.sendToServer(json, SettlementPageConfirmationDto(panelId = panel.uuid.toString(), page = page))
        }
        return tracker.prompt
    }
}
