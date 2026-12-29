package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import kotlin.uuid.Uuid

/**
 * 步驟開始前已中止對局、回到房間的共用牌桌。
 *
 * @property tableId 牌桌識別碼。
 * @property settings 房間原本的設定，步驟結束時用來還原。
 */
internal data class AutotestFreedRoom(val tableId: Uuid, val settings: GameConfig)

/**
 * 中止共用牌桌上的對局，讓它回到房間，並記下房間原本的設定。
 *
 * @param reasonId 中止原因。
 * @param diagnostic 中止的診斷說明。
 * @return 回到房間的牌桌。沒有牌桌、沒有回到房間或讀不到設定時為 null，失敗已記為檢查。
 */
internal suspend fun AutotestContext.freeSharedTable(reasonId: String, diagnostic: String): AutotestFreedRoom? {
    val tableId = AutotestTable.tableId
    if (!check("The table is set up", tableId != null) || tableId == null) return null
    if (!check("The table is a room before the step", endMatchAt(tableId, reasonId = reasonId, diagnostic = diagnostic))) return null
    val settings = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
    if (!check("The room has settings", settings != null) || settings == null) return null
    return AutotestFreedRoom(tableId, settings)
}

/**
 * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。結果已記為檢查。
 *
 * @param tableId 牌桌識別碼。
 * @param original 房間原本的設定。
 * @param reasonId 中止原因。
 * @param diagnostic 中止的診斷說明。
 */
internal suspend fun AutotestContext.restoreSharedTable(tableId: Uuid, original: GameConfig, reasonId: String, diagnostic: String) {
    if (!check("The table is a room at the end of the step", endMatchAt(tableId, reasonId = reasonId, diagnostic = diagnostic))) return
    val name = "The room uses its original settings"
    if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig == original) {
        check(name, passed = true)
    } else {
        applyRoomSettings(tableId, original, name)
    }
}
