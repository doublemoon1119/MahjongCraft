package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import kotlinx.serialization.Serializable

/**
 * 一場對局的終局結果，伺服器在終局之後送給該場有收件資格的真人參與者連線。名次由伺服器在終局提交時決定，客戶端原樣顯示。
 *
 * 場次編號與所屬載入代數放在封包的固定欄位，不在這裡重複。
 *
 * @property gameId 對局所在的場地 UUID 字串。
 * @property players 依最終名次排列的玩家。
 */
@Serializable
data class MatchResultPayloadDto(
    val gameId: String,
    val players: List<MatchResultPlayerDto>,
) {
    /** 線路上限。 */
    companion object {
        /** 終局結果正文的 UTF-8 位元組上限。內容只有名次清單，遠小於這個上限。 */
        const val MAX_BYTES: Int = 64 * 1024
    }
}
