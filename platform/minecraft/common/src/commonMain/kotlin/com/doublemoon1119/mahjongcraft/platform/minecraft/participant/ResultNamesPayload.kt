package com.doublemoon1119.mahjongcraft.platform.minecraft.participant

import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncPayload
import kotlinx.serialization.Serializable

/**
 * 解析一場對局的局結算與終局聊天名稱所需的資料，在該場第一筆結果之前送出。
 *
 * 場次編號與所屬載入代數放在封包的固定欄位，不在這裡重複。
 *
 * @property aiPlayerIds 該場 AI 的座位順序，與送給玩家的房間資料中的 AI 順序相同。沒有自訂名稱的 AI 依這個順序編號。
 * @property players 該場 AI 已授權角色的名稱資料。沒有角色描述的 AI 不列出。
 */
@Serializable
data class ResultNamesPayload(
    val aiPlayerIds: List<String>,
    val players: List<ResultNamePlayerDto>,
) {
    /** 線路上限。 */
    companion object {
        /** 名稱正文的 UTF-8 位元組上限，與角色同步封包相同。 */
        const val MAX_BYTES: Int = AiCharacterSyncPayload.MAX_BYTES
    }
}
