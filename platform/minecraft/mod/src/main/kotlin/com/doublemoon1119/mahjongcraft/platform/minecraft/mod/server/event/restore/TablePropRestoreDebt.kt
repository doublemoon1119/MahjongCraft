package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore

import kotlin.uuid.Uuid

/**
 * 一筆桌面物件重擺債務。
 *
 * @property tableId 桌子。
 * @property matchId 欠債的場次。
 */
data class TablePropRestoreDebt(val tableId: Uuid, val matchId: Uuid)
