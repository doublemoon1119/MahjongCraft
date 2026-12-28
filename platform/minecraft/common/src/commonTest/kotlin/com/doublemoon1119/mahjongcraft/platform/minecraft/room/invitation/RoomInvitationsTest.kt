package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證房間邀請的有效時間、使用資格與再次邀請的間隔。 */
class RoomInvitationsTest {
    /** 邀請在有效時間內可以使用，時間一到就失效。 */
    @Test
    fun `an invitation is valid until its time is up`() {
        val invitation = assertNotNull(issue())

        clock.now = RoomInvitations.VALID_FOR - 1.milliseconds
        assertEquals(invitation, invitations.find(invitation.id, invited))

        clock.now = RoomInvitations.VALID_FOR
        assertNull(invitations.find(invitation.id, invited))
    }

    /** 其他玩家拿到識別碼也不能使用。 */
    @Test
    fun `only the invited player can use an invitation`() {
        val invitation = assertNotNull(issue())

        assertNull(invitations.find(invitation.id, Uuid.random()))
        assertNull(invitations.find(Uuid.random(), invited))
    }

    /** 成功加入後失效。 */
    @Test
    fun `a consumed invitation is gone`() {
        val invitation = assertNotNull(issue())

        invitations.consume(invitation.id)

        assertNull(invitations.find(invitation.id, invited))
    }

    /** 間隔內不能再邀請同一位玩家，但可以邀請別人，其他房主也不受影響。 */
    @Test
    fun `the same player cannot be invited again at once`() {
        assertNotNull(issue())
        clock.now = RoomInvitations.REPEAT_INTERVAL - 1.milliseconds

        assertTrue(invitations.wasInvitedRecently(host, invited))
        assertNull(issue())
        assertNotNull(issue(invitedPlayerId = Uuid.random()))
        assertNotNull(issue(hostId = Uuid.random()))
    }

    /** 使用過的邀請仍計算間隔。 */
    @Test
    fun `using an invitation does not shorten the interval`() {
        invitations.consume(assertNotNull(issue()).id)

        assertNull(issue())
    }

    /** 間隔過後再次邀請會沿用識別碼並重新計時。 */
    @Test
    fun `inviting again extends the earlier invitation`() {
        val first = assertNotNull(issue())
        clock.now = RoomInvitations.REPEAT_INTERVAL
        assertFalse(invitations.wasInvitedRecently(host, invited))

        val second = assertNotNull(issue())

        assertEquals(first.id, second.id)
        clock.now = RoomInvitations.VALID_FOR
        assertEquals(second, invitations.find(first.id, invited))
    }

    /** 房間重開後的邀請是另一份，舊的邀請維持指向舊的房間實例。 */
    @Test
    fun `another room at the same table gets its own invitation`() {
        val first = assertNotNull(issue())
        clock.now = RoomInvitations.REPEAT_INTERVAL

        val second = assertNotNull(issue(roomInstanceId = Uuid.random()))

        assertNotEquals(first.id, second.id)
        assertEquals(first, invitations.find(first.id, invited))
    }

    /** 還沒收到設定的玩家視為接收，之後以最後一次設定為準。 */
    @Test
    fun `players accept invitations until they say otherwise`() {
        val preferences = RoomInvitationPreferences()
        assertTrue(preferences.accepts(invited))

        preferences.set(invited, accepts = false)
        assertFalse(preferences.accepts(invited))
        assertTrue(preferences.accepts(host))

        preferences.set(invited, accepts = true)
        assertTrue(preferences.accepts(invited))
    }

    /** 可控制的時鐘。 */
    private val clock = ManualClock()

    /** 受測的邀請。 */
    private val invitations = RoomInvitations(clock)

    /** 房主。 */
    private val host = Uuid.random()

    /** 被邀請的玩家。 */
    private val invited = Uuid.random()

    /** 房間所在的麻將桌。 */
    private val table = Uuid.random()

    /** 房間實例。 */
    private val instance = Uuid.random()

    /**
     * 發出邀請。
     *
     * @param hostId 房主。
     * @param invitedPlayerId 被邀請的玩家。
     * @param roomInstanceId 房間實例。
     * @return 發出的邀請，不能邀請時為 null。
     */
    private fun issue(hostId: Uuid = host, invitedPlayerId: Uuid = invited, roomInstanceId: Uuid = instance): RoomInvitation? = invitations.issue(hostId, invitedPlayerId, table, roomInstanceId)

    /**
     * 由測試設定時間的時鐘。
     *
     * @property now 目前時間。
     */
    private class ManualClock(var now: Duration = Duration.ZERO) : MonotonicClock {
        override fun now(): Duration = now
    }
}
