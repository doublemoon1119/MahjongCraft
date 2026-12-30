package com.doublemoon1119.mahjongcraft.flow.api.registration.v0

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition

/** 擴充登記玩家統計項目時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
interface PlayerStatisticsItemRegistrar {
    /** 目前已登記規則模組 ID 的快照。 */
    val registrationKeys: Set<String>

    /** 是否已禁止後續註冊。 */
    val isFrozen: Boolean

    /**
     * 登記指定規則模組的玩家統計項目。
     *
     * @param definition 規則模組識別碼與項目。
     * @throws IllegalStateException registry 已凍結時拋出。
     * @throws IllegalArgumentException 規則識別碼無效或已登記，或項目 ID 重複、與所有規則共同的項目相同時拋出。
     */
    fun register(definition: PlayerStatisticsItemsDefinition)
}
