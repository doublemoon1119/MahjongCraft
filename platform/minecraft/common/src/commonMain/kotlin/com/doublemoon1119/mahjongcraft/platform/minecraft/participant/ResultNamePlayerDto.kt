package com.doublemoon1119.mahjongcraft.platform.minecraft.participant

import kotlinx.serialization.Serializable

/**
 * 結果聊天解析一名 AI 名稱所需的角色資料，只含名稱解析用到的欄位，不含外觀與預覽。
 *
 * @property playerId 遊戲成員編號，不是原生實體編號。
 * @property characterId 完整角色識別碼。
 * @property nameKey 角色名稱的翻譯鍵。沒有角色描述時為 null。
 * @property displayName 當場普通名稱，沒有時為 null。
 */
@Serializable
data class ResultNamePlayerDto(
    val playerId: String,
    val characterId: String,
    val nameKey: String?,
    val displayName: String?,
)
