package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.emptyAiStrategyServices
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證房間用例提交後的場地歸屬釋放，以及提交後房間的修改與回傳值。 */
class RoomDepartureMembershipsTest {
    /** 一般離開：只釋放離開者的歸屬，其餘成員仍歸屬這張桌子。 */
    @Test
    fun `a member leaving releases only the leaver`() = runTest {
        val fixtures = Fixtures()
        val (host, guest, leaver) = List(3) { Uuid.random() }
        val room = fixtures.room(host, guest, leaver)

        assertIs<Outcome.Success<Unit>>(fixtures.leave(room.id, leaver))

        assertNull(fixtures.memberships.getVenueId(leaver))
        assertEquals(room.id, fixtures.memberships.getVenueId(host))
        assertEquals(room.id, fixtures.memberships.getVenueId(guest))
        assertEquals(listOf(host, guest), assertNotNull(fixtures.rooms.getRoom(room.id)).playerIds)
    }

    /** 被踢出的成員釋放歸屬，房主不受影響。 */
    @Test
    fun `a kicked member is released`() = runTest {
        val fixtures = Fixtures()
        val (host, target) = List(2) { Uuid.random() }
        val room = fixtures.room(host, target)

        assertIs<Outcome.Success<Unit>>(fixtures.kick(room.id, host, target))

        assertNull(fixtures.memberships.getVenueId(target))
        assertEquals(room.id, fixtures.memberships.getVenueId(host))
    }

    /** 不是成員的玩家離開會被拒絕，不釋放任何歸屬。 */
    @Test
    fun `a non-member leaving is rejected without releasing anyone`() = runTest {
        val fixtures = Fixtures()
        val host = Uuid.random()
        val room = fixtures.room(host)

        assertIs<Outcome.Error<RoomError>>(fixtures.leave(room.id, Uuid.random()))

        assertEquals(room.id, fixtures.memberships.getVenueId(host))
    }

    /** 房主離開解散房間時，所有成員的歸屬都被釋放。 */
    @Test
    fun `dissolving releases every member`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)

        assertIs<Outcome.Success<Unit>>(fixtures.leave(room.id, host))

        assertNull(fixtures.rooms.getRoom(room.id))
        assertNull(fixtures.memberships.getVenueId(host))
        assertNull(fixtures.memberships.getVenueId(guest))
    }

    /** 離開者在釋放歸屬前已重新加入：保留他的場地歸屬。 */
    @Test
    fun `a leaver who rejoins before the release keeps the membership`() = runTest {
        lateinit var rejoin: suspend () -> Unit
        val fixtures = Fixtures(beforeRelease = { rejoin() })
        val (host, leaver) = List(2) { Uuid.random() }
        val room = fixtures.room(host, leaver)
        var rejoined = false
        rejoin = {
            if (!rejoined) {
                rejoined = true
                fixtures.rooms.update(room.id) { current -> checkNotNull(current).copy(playerIds = current.playerIds + leaver) to Unit }
            }
        }

        fixtures.leave(room.id, leaver)

        assertTrue(rejoined)
        assertEquals(room.id, fixtures.memberships.getVenueId(leaver))
    }

    /** 解散釋放歸屬前同一場地已重建房間：保留新房間成員的歸屬。 */
    @Test
    fun `dissolving keeps members of a room rebuilt before the release`() = runTest {
        lateinit var rebuild: suspend () -> Unit
        val fixtures = Fixtures(beforeRelease = { rebuild() })
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)
        var rebuilt = false
        rebuild = {
            if (!rebuilt) {
                rebuilt = true
                fixtures.rooms.setRoom(Room(id = room.id, hostId = guest, gameConfig = room.gameConfig, playerIds = listOf(guest)))
            }
        }

        fixtures.leave(room.id, host)

        assertTrue(rebuilt)
        assertNull(fixtures.memberships.getVenueId(host))
        assertEquals(room.id, fixtures.memberships.getVenueId(guest))
    }

    /** 解散釋放歸屬前場地已開始對局：保留對局參與者的歸屬。 */
    @Test
    fun `dissolving keeps participants of a game started before the release`() = runTest {
        lateinit var startGame: suspend () -> Unit
        val fixtures = Fixtures(beforeRelease = { startGame() })
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)
        var started = false
        startGame = {
            if (!started) {
                started = true
                val players = listOf(FakeMahjongPlayerFactory.create(Wind.EAST, id = guest), FakeMahjongPlayerFactory.create(Wind.SOUTH))
                val game = Game(tableState = FakeRiichiTableStateFactory.create(id = room.id, players = players, config = RiichiRuleConfig()), flowConfig = GameFlowConfig())
                fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (room.id to game)), Unit) }
            }
        }

        fixtures.leave(room.id, host)

        assertTrue(started)
        assertNull(fixtures.memberships.getVenueId(host))
        assertEquals(room.id, fixtures.memberships.getVenueId(guest))
    }

    /** 房間已滿而被拒絕的加入不建立歸屬。 */
    @Test
    fun `a join rejected by a full room claims nothing`() = runTest {
        val fixtures = Fixtures()
        val members = List(FakeMahjongRuleConfig().maxPlayers) { Uuid.random() }
        val room = fixtures.room(*members.toTypedArray())
        val joiner = Uuid.random()

        assertEquals(Outcome.Error(RoomError.RoomIsFull(room.id)), fixtures.join(room.id, joiner))

        assertNull(fixtures.memberships.getVenueId(joiner))
    }

    /** 準備狀態改變時回傳新的準備狀態，房主不能切換準備。 */
    @Test
    fun `toggling ready reports the new state`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)

        assertEquals(Outcome.Success(true), fixtures.ready(room.id, guest))
        assertEquals(listOf(guest), assertNotNull(fixtures.rooms.getRoom(room.id)).readyPlayerIds)
        assertEquals(Outcome.Success(false), fixtures.ready(room.id, guest))
        assertEquals(emptyList(), assertNotNull(fixtures.rooms.getRoom(room.id)).readyPlayerIds)
    }

    /** 換策略時回傳原本的策略並寫入新策略。換成相同策略時房間不變，非房主的變更被拒絕。 */
    @Test
    fun `changing a strategy reports the previous one`() = runTest {
        val fixtures = Fixtures()
        val (host, guest, ai) = List(3) { Uuid.random() }
        val room = fixtures.room(host, guest, ai, aiStrategies = mapOf(ai to BuiltInAiStrategyKeys.BEGINNER))

        assertEquals(Outcome.Success(BuiltInAiStrategyKeys.BEGINNER), fixtures.changeStrategy(room.id, host, ai, OTHER_STRATEGY))
        val changed = assertNotNull(fixtures.rooms.getRoom(room.id))
        assertEquals(OTHER_STRATEGY, changed.aiPlayerStrategyKeys[ai])

        assertEquals(Outcome.Success(OTHER_STRATEGY), fixtures.changeStrategy(room.id, host, ai, OTHER_STRATEGY))
        assertEquals(changed, fixtures.rooms.getRoom(room.id))
        assertIs<Outcome.Error<RoomError>>(fixtures.changeStrategy(room.id, guest, ai, BuiltInAiStrategyKeys.BEGINNER))
        assertEquals(changed, fixtures.rooms.getRoom(room.id))
    }

    /** 非房主不能解除排除；房主解除全部時清空排除名單。 */
    @Test
    fun `allowing everyone clears the list and a non-host is rejected`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val excluded = Uuid.random()
        val room = fixtures.room(host, guest, admission = RoomAdmissionState(excludedParticipants = mapOf(RoomParticipantIdentity.player(excluded) to excluded)))

        assertEquals(Outcome.Error(RoomError.NotHost(guest)), fixtures.allow(room.id, guest, null))
        assertEquals(room, fixtures.rooms.getRoom(room.id))

        assertIs<Outcome.Success<Unit>>(fixtures.allow(room.id, host, null))
        assertTrue(assertNotNull(fixtures.rooms.getRoom(room.id)).admission.excludedParticipants.isEmpty())
    }

    /** 解除單一排除時只移除該記錄。解除不存在的記錄時房間不變。 */
    @Test
    fun `allowing a participant removes only that entry`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val excluded = List(2) { Uuid.random() }
        val room = fixtures.room(
            host,
            guest,
            admission = RoomAdmissionState(excludedParticipants = excluded.associateBy { RoomParticipantIdentity.player(it) }),
        )

        assertIs<Outcome.Success<Unit>>(fixtures.allow(room.id, host, excluded.first()))

        val allowed = assertNotNull(fixtures.rooms.getRoom(room.id))
        assertEquals(listOf(excluded.last()), allowed.admission.excludedParticipants.values.toList())

        fixtures.allow(room.id, host, Uuid.random())

        assertEquals(allowed, fixtures.rooms.getRoom(room.id))
    }

    /**
     * 使用正式權威儲存與歸屬 repository 的房間用例組合。
     *
     * @param beforeRelease 條件釋放場地歸屬前執行，用來插入其他提交。
     */
    private class Fixtures(beforeRelease: suspend () -> Unit = {}) {
        val store = AuthoritativeStateStore()
        val rooms = RoomRepositoryImpl(store)
        val memberships = HookedReleaseMemberships(PlayerMembershipRepositoryImpl(), beforeRelease)
        private val strategies: MahjongAiStrategyRegistry = MahjongAiStrategyRegistryImpl(
            defaultKey = BuiltInAiStrategyKeys.BEGINNER,
            services = emptyAiStrategyServices(),
        ).apply {
            setOf(BuiltInAiStrategyKeys.BEGINNER, OTHER_STRATEGY).forEach { key ->
                register(MahjongAiStrategyDefinition(key) { error("Strategies are not created in this test") })
            }
            freeze()
        }

        /** 建立房間並讓真人成員占用場地。 */
        suspend fun room(
            vararg playerIds: Uuid,
            aiStrategies: Map<Uuid, String> = emptyMap(),
            admission: RoomAdmissionState = RoomAdmissionState(),
        ): Room {
            val room = Room(
                id = Uuid.random(),
                hostId = playerIds.first(),
                gameConfig = GameConfig(FakeMahjongRuleConfig()),
                playerIds = playerIds.toList(),
                aiPlayerStrategyKeys = aiStrategies,
                admission = admission,
            )
            rooms.setRoom(room)
            playerIds.filterNot { it in aiStrategies }.forEach { memberships.claim(it, room.id) }
            return checkNotNull(rooms.getRoom(room.id))
        }

        suspend fun leave(roomId: Uuid, playerId: Uuid) = LeaveRoomUseCase(rooms, memberships)(roomId, playerId)

        suspend fun kick(roomId: Uuid, operatorId: Uuid, targetId: Uuid) = KickPlayerUseCase(rooms, memberships)(roomId, operatorId, targetId)

        suspend fun join(roomId: Uuid, playerId: Uuid) = JoinRoomUseCase(rooms, memberships)(roomId, playerId)

        suspend fun ready(roomId: Uuid, playerId: Uuid) = ToggleReadyUseCase(rooms)(roomId, playerId)

        suspend fun changeStrategy(roomId: Uuid, operatorId: Uuid, aiId: Uuid, key: String) = ChangeAiStrategyUseCase(rooms, strategies)(roomId, operatorId, aiId, key)

        suspend fun allow(roomId: Uuid, operatorId: Uuid, previousPlayerId: Uuid?) = AllowRoomParticipantUseCase(rooms)(roomId, operatorId, previousPlayerId)
    }

    /**
     * 條件釋放歸屬前先執行 [beforeRelease]，其餘照 [delegate] 處理。
     *
     * @property delegate 實際保存歸屬的 repository。
     * @property beforeRelease 條件釋放前執行的動作。
     */
    private class HookedReleaseMemberships(
        private val delegate: PlayerMembershipRepository,
        private val beforeRelease: suspend () -> Unit,
    ) : PlayerMembershipRepository by delegate {
        override suspend fun releaseIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): Boolean {
            beforeRelease()
            return delegate.releaseIf(playerId, venueId, isStillValid)
        }
    }

    private companion object {
        /** 測試用的第二個已登記策略。 */
        const val OTHER_STRATEGY = "mymod:hard"
    }
}
