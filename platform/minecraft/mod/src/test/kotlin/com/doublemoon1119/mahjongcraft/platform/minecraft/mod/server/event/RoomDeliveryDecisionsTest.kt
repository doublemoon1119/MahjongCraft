package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證房間通知依已發布權威狀態決定的交付內容。 */
class RoomDeliveryDecisionsTest {
    /** 房主。 */
    private val host = Uuid.random()

    /** 離開或收件的成員。 */
    private val member = Uuid.random()

    /** 離開後的房間。 */
    private val roomWithoutMember = Room(id = Uuid.random(), hostId = host, gameConfig = GameConfig(RiichiRuleConfig()), playerIds = listOf(host))

    /** 已登記的離開者在同一實例的房間仍沒有他時，交付以目前房間裁切的內容，且是非成員視角。 */
    @Test
    fun `a registered departed member gets the current room of the same instance`() {
        val readied = roomWithoutMember.copy(readyPlayerIds = listOf(host))
        val state = AuthoritativeStateSnapshot(rooms = mapOf(readied.id to readied))

        val view = RoomDeliveryDecisions.departed(state, readied.id, member, roomWithoutMember.admission.instanceId, isRegistered = true)

        val room = assertIs<RoomDeliveryDecisions.DepartedView.InRoom>(view).room
        assertSame(readied, room)
        assertFalse(room.toSnapshot(member).isInRoom)
    }

    /** 同一實例的房間仍在但離開者沒有登記為觀察者時，改送清除，避免之後的解散通知不到他。 */
    @Test
    fun `an unregistered departed member gets a clear`() {
        val state = AuthoritativeStateSnapshot(rooms = mapOf(roomWithoutMember.id to roomWithoutMember))

        assertEquals(
            expected = RoomDeliveryDecisions.DepartedView.Cleared,
            actual = RoomDeliveryDecisions.departed(state, roomWithoutMember.id, member, roomWithoutMember.admission.instanceId, isRegistered = false),
        )
    }

    /** 場地已沒有房間與對局時，離開者改收清除通知。 */
    @Test
    fun `a departed member of a dissolved room gets a clear`() {
        val state = AuthoritativeStateSnapshot()

        assertEquals(RoomDeliveryDecisions.DepartedView.Cleared, RoomDeliveryDecisions.departed(state, roomWithoutMember.id, member, roomWithoutMember.admission.instanceId, isRegistered = true))
    }

    /** 已重新加入、房間已重建或場地已開局時，離開者的最後通知不交付。 */
    @Test
    fun `a departed member gets nothing after rejoining a rebuild or a game`() {
        val rejoined = roomWithoutMember.copy(playerIds = listOf(host, member))
        val rebuilt = Room(id = roomWithoutMember.id, hostId = host, gameConfig = roomWithoutMember.gameConfig, playerIds = listOf(host))
        val game = Game(tableState = FakeTableStateFactory.create(id = roomWithoutMember.id, config = RiichiRuleConfig()), flowConfig = GameFlowConfig())
        val states = listOf(
            AuthoritativeStateSnapshot(rooms = mapOf(rejoined.id to rejoined)),
            AuthoritativeStateSnapshot(rooms = mapOf(rebuilt.id to rebuilt)),
            AuthoritativeStateSnapshot(games = mapOf(game.id to game)),
        )

        states.forEach { state ->
            assertEquals(RoomDeliveryDecisions.DepartedView.Skip, RoomDeliveryDecisions.departed(state, roomWithoutMember.id, member, roomWithoutMember.admission.instanceId, isRegistered = true))
        }
    }

    /** 房間已更新的通知只在已發布的房間仍是同一個實例、收件者仍是成員時交付。 */
    @Test
    fun `an update is delivered only for the same room instance and a current member`() {
        val room = roomWithoutMember.copy(playerIds = listOf(host, member))
        val replaced = room.copy(readyPlayerIds = listOf(member))

        assertTrue(RoomDeliveryDecisions.updated(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)), room, member))
        assertFalse(RoomDeliveryDecisions.updated(AuthoritativeStateSnapshot(rooms = mapOf(room.id to replaced)), room, member))
        assertFalse(RoomDeliveryDecisions.updated(AuthoritativeStateSnapshot(), room, member))
        assertFalse(RoomDeliveryDecisions.updated(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)), room, Uuid.random()))
    }
}
