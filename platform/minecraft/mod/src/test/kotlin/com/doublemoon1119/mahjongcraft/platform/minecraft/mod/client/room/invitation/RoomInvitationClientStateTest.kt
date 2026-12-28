package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.invitation

import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstaclesDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證選擇畫面的玩家清單、伺服器回覆的保存，以及接收邀請設定的同步。 */
class RoomInvitationClientStateTest {
    /** 清單去掉自己並依名稱排序，搜尋不分大小寫。 */
    @Test
    fun `online players are sorted and searched without the local player`() {
        val self = InvitablePlayer(Uuid.random(), "Me")
        val players = listOf(self, InvitablePlayer(Uuid.random(), "bob"), InvitablePlayer(Uuid.random(), "Alice"), InvitablePlayer(Uuid.random(), "Carol"))

        assertEquals(listOf("Alice", "bob", "Carol"), filterInvitablePlayers(players, self.id, "").map { it.name })
        assertEquals(listOf("bob"), filterInvitablePlayers(players, self.id, " BO ").map { it.name })
        assertEquals(emptyList(), filterInvitablePlayers(players, self.id, "me"))
    }

    /** 只回答目前這張桌子的回覆，清除後視為還沒收到。 */
    @Test
    fun `replies are kept for their own table`() {
        val store = ClientRoomInvitationStore()
        val table = Uuid.random()
        val player = Uuid.random()
        assertNull(store.obstaclesAt(table))

        store.receive(
            payload = RoomInvitationObstaclesDto(
                tableId = table.toString(),
                invitedPlayerId = null,
                obstacles = mapOf(player.toString() to RoomInvitationObstacle.AT_ANOTHER_TABLE, "broken" to RoomInvitationObstacle.IN_THIS_ROOM),
            ),
        )

        assertEquals(mapOf(player to RoomInvitationObstacle.AT_ANOTHER_TABLE), store.obstaclesAt(table))
        assertNull(store.obstaclesAt(Uuid.random()))
        store.clear()
        assertNull(store.obstaclesAt(table))
    }

    /** 定期查詢的回覆不算邀請的回覆，只有處理完那位玩家的邀請才算。 */
    @Test
    fun `only the answer to an invitation counts for its player`() {
        val store = ClientRoomInvitationStore()
        val table = Uuid.random().toString()
        val invited = Uuid.random()

        store.receive(RoomInvitationObstaclesDto(table, invitedPlayerId = null, obstacles = emptyMap()))
        store.receive(RoomInvitationObstaclesDto(table, invitedPlayerId = Uuid.random().toString(), obstacles = emptyMap()))
        assertEquals(0, store.invitationReplies(invited))

        store.receive(RoomInvitationObstaclesDto(table, invitedPlayerId = invited.toString(), obstacles = emptyMap()))
        assertEquals(1, store.invitationReplies(invited))
    }

    /** 加入世界後送出一次，之後只在改變時送出，重新加入時再送一次。 */
    @Test
    fun `the preference is sent on joining and when it changes`() {
        var accepts = true
        val sent = mutableListOf<Boolean>()
        val sync = ClientRoomInvitationPreferenceSync(accepts = { accepts }, send = sent::add)

        sync.tick()
        assertEquals(emptyList(), sent)
        sync.begin()
        repeat(3) { sync.tick() }
        assertEquals(listOf(true), sent)
        accepts = false
        repeat(3) { sync.tick() }
        assertEquals(listOf(true, false), sent)
        sync.end()
        accepts = true
        sync.tick()
        assertEquals(listOf(true, false), sent)
        sync.begin()
        sync.tick()
        assertEquals(listOf(true, false, true), sent)
    }
}
