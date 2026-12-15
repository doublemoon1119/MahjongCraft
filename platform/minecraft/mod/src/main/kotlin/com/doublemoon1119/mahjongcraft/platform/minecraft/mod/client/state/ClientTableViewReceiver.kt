package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.toDomainOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterClientStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.ClientDecisionPromptStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.table.ClientTableSpaceObstructionStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import kotlin.uuid.Uuid

/**
 * 套用觀察者視圖與開啟回覆，並持有桌子被實際移除時清除本機資料的唯一入口。在用戶端主執行緒呼叫。
 *
 * - 一般視圖照同步輪次套用；套用後若有比內容先到的開啟回覆，這時嘗試開啟畫面。
 * - 場地移除不比對同步輪次，直接呼叫 [removeTable]。
 * - 開啟回覆在已有內容時立即嘗試開啟畫面，否則等第一份內容。
 * - 嘗試開啟時，若目前已顯示仍有效的房間畫面或規則目錄，畫面轉接保留目前的畫面，不開啟這個房間。
 *
 * 自動操作的重新同步回覆與操作結果不經這裡，可能在移除前後任一側到達。它們必須對上目前的待回請求：移除清掉該桌的快照、
 * 待回請求與完成回呼後，跨過移除的回覆找不到對象而被忽略。對上請求的重新同步回覆沒有快照、或快照的桌子或場次任一個跟請求不同時，
 * 只以過期結束請求，不安裝快照。手牌排列與結算結果不屬於移除的清除範圍。
 *
 * @property stateStore 桌子的視圖內容與開啟位置。
 * @property characters 公開角色外觀。
 * @property obstructions 桌面空間的阻擋標示。
 * @property tileAppearances 依對局規則解析的牌組外觀快取。
 * @property automaticControl 本人自動操作的快照與待回請求。
 * @property decisionTimers 決策計時。
 * @property decisionPrompts 決策提示。
 * @property screens 開關麻將桌畫面的動作。
 */
class ClientTableViewReceiver(
    private val stateStore: ClientMahjongStateStore,
    private val characters: AiCharacterClientStateStore,
    private val obstructions: ClientTableSpaceObstructionStore,
    private val tileAppearances: ClientTileAppearanceResolver,
    private val automaticControl: ClientAutomaticControlUpdateCoordinator,
    private val decisionTimers: ClientDecisionTimerStateStore,
    private val decisionPrompts: ClientDecisionPromptStore,
    private val screens: ClientTableScreens,
) {
    /** 記錄被忽略的無效資料。 */
    private val logger = mahjongCraftLogger(ClientTableViewReceiver::class)

    /**
     * 套用一份觀察者視圖。
     *
     * @param payload 伺服器送來的視圖。
     */
    fun receive(payload: ObserverViewPayloadDto) {
        if (payload.base == ObserverBaseDto.Removed) {
            removeTable(parseCanonicalUuid(payload.venueId))
            return
        }
        if (!stateStore.apply(payload)) return
        val tableId = parseCanonicalUuid(payload.venueId)
        if (payload.base == ObserverBaseDto.Hidden || payload.base == ObserverBaseDto.Vacant) characters.remove(tableId)
        when (val control = payload.automaticControl) {
            null -> Unit
            ObserverAutomaticControlDto.None -> automaticControl.clearTable(tableId)
            is ObserverAutomaticControlDto.Active -> {
                val snapshot = control.snapshot.toDomainOrNull()
                if (snapshot == null) {
                    logger.warn("Ignored the automatic control state of table {} with an invalid ID", tableId)
                } else {
                    automaticControl.applyViewSnapshot(snapshot)
                }
            }
        }
        if (stateStore.takePendingOpen(tableId)) screens.openRoom(tableId)
    }

    /**
     * 套用一份開啟回覆。
     *
     * @param payload 伺服器送來的開啟回覆。
     */
    fun receive(payload: TableOccupancyPayloadDto) {
        val tableId = parseCanonicalUuidOrNull(payload.tableId) ?: return
        if (stateStore.apply(payload)) screens.openRoom(tableId)
    }

    /**
     * 清除本機以這張桌子為範圍的資料：桌況、開啟位置與待開啟、角色外觀、阻擋標示、牌外觀、自動操作、決策計時與提示，並關閉
     * 屬於它的畫面。本人手牌排列紀錄與結算結果不以桌子為範圍，不清除。
     *
     * @param tableId 桌子 UUID。
     */
    fun removeTable(tableId: Uuid) {
        characters.remove(tableId)
        stateStore.removeTable(tableId)
        obstructions.clearTable(tableId)
        tileAppearances.clear(tableId)
        automaticControl.clearTable(tableId)
        decisionTimers.stop(tableId)
        decisionPrompts.stop(tableId)
        screens.closeFor(tableId)
    }
}
