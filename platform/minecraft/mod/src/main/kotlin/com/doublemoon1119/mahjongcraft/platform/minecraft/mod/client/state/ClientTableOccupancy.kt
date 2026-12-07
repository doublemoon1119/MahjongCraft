package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.network.dto.config.GameConfigDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import kotlin.uuid.Uuid

/**
 * 畫面使用的一張麻將桌占用狀態。位置來自開啟回覆，其餘來自目前的觀察者視圖。
 *
 * 畫面以整份相等比較判斷是否需要重建，所以同為對局時成員、AI 順序或設定改變也會不相等。設定以線路內容比較，重新套用內容相同的
 * 對局仍相等。
 *
 * @property tableId 麻將桌 ID。
 * @property kind 桌子目前被什麼佔用。
 * @property location 開啟回覆帶來的桌子位置。
 * @property gamePlayerIds 對局快照的玩家順序。不是對局時為空。
 * @property gameAiPlayerIds 由 AI 操控的玩家，依視圖送來的順序。不是對局時為空。
 * @property gameConfig 目前對局的設定。不是對局時為 null。
 */
data class ClientTableOccupancy(
    val tableId: Uuid,
    val kind: ClientTableOccupancyKind,
    val location: TableLocation,
    val gamePlayerIds: List<Uuid>,
    val gameAiPlayerIds: List<Uuid>,
    val gameConfig: GameConfigDto?,
)
