package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import kotlinx.serialization.Serializable

/**
 * 以新的內容取代自己釘選的徽章的 C2S 要求。玩家身分取自連線。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property pinnedIds 釘選的進度識別碼，依顯示順序排列。
 */
@Serializable
data class StatisticsBadgePinsRequest(
    val requestId: String,
    val pinnedIds: List<String>,
) {
    /** 內容是否沒有重複並在上限內。 */
    fun isValid(): Boolean = pinnedIds.size <= StatisticsBadgesPayload.MAX_PINNED &&
        pinnedIds.toSet().size == pinnedIds.size &&
        pinnedIds.all { it.isNotBlank() && it.length <= StatisticsBadgesPayload.MAX_ID_LENGTH }

    /** 要求的大小限制。 */
    companion object {
        /** 包含 JSON 包裝的線路大小上限。 */
        const val MAX_BYTES: Int = 16 * 1024
    }
}
