package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import kotlin.uuid.Uuid

/**
 * 送出對局數據要求的玩家，內容在收到要求時由伺服器決定。
 *
 * @property playerId 玩家 UUID。
 * @property name 玩家名稱。
 * @property isAdmin 是否有管理員權限。
 * @property worldIsShared 這個世界是否開放給其他玩家。沒有開放的單人世界為 false。
 */
internal data class StatisticsViewer(
    val playerId: Uuid,
    val name: String,
    val isAdmin: Boolean,
    val worldIsShared: Boolean,
)
