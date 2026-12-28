package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation

import kotlin.uuid.Uuid

/**
 * 選擇畫面列出的一位線上玩家。
 *
 * @property id 玩家識別碼。
 * @property name 玩家名稱。
 */
internal data class InvitablePlayer(val id: Uuid, val name: String)

/**
 * 依名稱排序線上玩家，去掉自己，並以名稱篩選。
 *
 * @param players 玩家清單上的玩家。
 * @param selfId 自己。
 * @param query 搜尋文字，不分大小寫，前後空白不計。空白時列出全部。
 * @return 要顯示的玩家。
 */
internal fun filterInvitablePlayers(players: List<InvitablePlayer>, selfId: Uuid?, query: String): List<InvitablePlayer> {
    val text = query.trim()
    return players.filter { it.id != selfId && it.name.contains(text, ignoreCase = true) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, InvitablePlayer::name).thenBy { it.id.toString() })
}
