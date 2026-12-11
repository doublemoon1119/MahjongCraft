package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.emptyAiStrategyServices
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 權威儲存要求寫入證明時，房間的成員、準備、AI、設定與排除操作都經場地寫入提交成功。 */
class RoomUseCaseVenueWriteProofTest {
    /** 依序加入、離開、準備、加入 AI、換 AI 策略、改設定、踢出、解除排除，最後房主離開解散房間；每一步都改變權威房間。 */
    @Test
    fun `every room use case commits under enforced venue write proofs`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val rooms = RoomRepositoryImpl(store)
        val memberships = PlayerMembershipRepositoryImpl()
        val strategies = MahjongAiStrategyRegistryImpl(defaultKey = BuiltInAiStrategyKeys.BEGINNER, services = emptyAiStrategyServices()).apply {
            setOf(BuiltInAiStrategyKeys.BEGINNER, "mymod:hard").forEach { key ->
                register(MahjongAiStrategyDefinition(key) { error("Strategies are not created in this test") })
            }
            freeze()
        }
        val roomId = Uuid.random()
        val hostId = Uuid.random()
        val guestId = Uuid.random()
        val leaverId = Uuid.random()
        assertIs<Outcome.Success<*>>(CreateRoomUseCase(store, memberships)(roomId, hostId, GameConfig(FakeMahjongRuleConfig())))
        suspend fun room() = assertNotNull(store.getRoom(roomId))

        assertEquals(Outcome.Success(Unit), JoinRoomUseCase(rooms, memberships)(roomId, guestId))
        assertEquals(Outcome.Success(Unit), JoinRoomUseCase(rooms, memberships)(roomId, leaverId))
        assertEquals(listOf(hostId, guestId, leaverId), room().playerIds)

        assertEquals(Outcome.Success(Unit), LeaveRoomUseCase(rooms, memberships)(roomId, leaverId))
        assertEquals(listOf(hostId, guestId), room().playerIds)

        assertEquals(Outcome.Success(true), ToggleReadyUseCase(rooms)(roomId, guestId))
        assertTrue(guestId in room().readyPlayerIds)

        val aiId = assertIs<Outcome.Success<AddAiPlayerResult>>(AddAiPlayerUseCase(rooms, strategies)(roomId, hostId)).value.aiId
        assertEquals(Outcome.Success(BuiltInAiStrategyKeys.BEGINNER), ChangeAiStrategyUseCase(rooms, strategies)(roomId, hostId, aiId, "mymod:hard"))
        assertEquals("mymod:hard", room().aiPlayerStrategyKeys[aiId])

        val newConfig = GameConfig(FakeMahjongRuleConfig(), GameFlowConfig(timeControl = ActionTimeControl.Long))
        assertEquals(Outcome.Success(newConfig), UpdateConfigUseCase(rooms)(roomId, hostId, newConfig))
        assertEquals(newConfig, room().gameConfig)

        assertEquals(Outcome.Success(Unit), KickPlayerUseCase(rooms, memberships)(roomId, hostId, guestId))
        assertEquals(listOf(hostId, aiId), room().playerIds)
        assertTrue(room().admission.excludedParticipants.isNotEmpty())

        assertEquals(Outcome.Success(Unit), AllowRoomParticipantUseCase(rooms)(roomId, hostId, previousPlayerId = null))
        assertTrue(room().admission.excludedParticipants.isEmpty())

        assertEquals(Outcome.Success(Unit), LeaveRoomUseCase(rooms, memberships)(roomId, hostId))
        assertNull(store.getRoom(roomId))
    }
}
