package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.emptyAiStrategyServices
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證房間用例提交後的快照寫入、離開與解散清理，以及事件只發給寫入快照的成員。 */
class RoomPublicationTest {
    /** 一般離開：剩餘成員即使沒有快照也收到新名冊，非成員觀察者只更新快照，離開者成為觀察者，之後只更新他的快照、不發事件給他。 */
    @Test
    fun `a member leaving updates the rest and keeps the leaver as an observer`() = runTest {
        val fixtures = Fixtures()
        val (host, guest, leaver) = List(3) { Uuid.random() }
        val spectator = Uuid.random()
        val room = fixtures.room(host, guest, leaver)
        fixtures.snapshots.setSnapshot(spectator, room.toSnapshot(spectator))

        assertIs<Outcome.Success<Unit>>(fixtures.leave(room.id, leaver))

        assertEquals(listOf(FakeRoomEventPublisher.Departure(room.id, leaver, room.admission.instanceId, LeaveReason.Voluntary)), fixtures.events.departures)
        assertEquals(false, fixtures.snapshots.getSnapshot(room.id, leaver)?.isInRoom)
        assertNull(fixtures.events.getLeaveReason(room.id, leaver, leaver))
        listOf(host, guest).forEach { member ->
            assertEquals(listOf(host, guest), assertNotNull(fixtures.snapshots.getSnapshot(room.id, member)).playerIds)
            assertEquals(LeaveReason.Voluntary, fixtures.events.getLeaveReason(room.id, member, leaver))
        }
        assertEquals(listOf(host, guest), assertNotNull(fixtures.snapshots.getSnapshot(room.id, spectator)).playerIds)
        assertNull(fixtures.events.getLeaveReason(room.id, spectator, leaver))
        assertNull(fixtures.memberships.getVenueId(leaver))

        fixtures.ready(room.id, guest)

        assertEquals(listOf(guest), assertNotNull(fixtures.snapshots.getSnapshot(room.id, leaver)).readyPlayerIds)
        assertNull(fixtures.events.getReadyStatus(room.id, leaver, guest))
    }

    /** 離開者成為觀察者後，房主之後解散房間時他也收到解散通知，快照被清除。 */
    @Test
    fun `a leaver is notified when the room is dissolved later`() = runTest {
        val fixtures = Fixtures()
        val (host, leaver) = List(2) { Uuid.random() }
        val room = fixtures.room(host, leaver)

        fixtures.leave(room.id, leaver)
        fixtures.leave(room.id, host)

        assertTrue(room.id to leaver in fixtures.events.dissolvedNotifications)
        assertNull(fixtures.snapshots.getSnapshot(room.id, leaver))
    }

    /** 離開者的快照寫入前房間已被同一實例的其他變更取代：以目前的房間登記他，之後的解散仍通知到他。 */
    @Test
    fun `a leaver is registered from the current room when the write is superseded`() = runTest {
        lateinit var supersede: suspend () -> Unit
        val fixtures = Fixtures(beforeWrite = { supersede() })
        val (host, guest, leaver) = List(3) { Uuid.random() }
        val room = fixtures.room(host, guest, leaver)
        var superseded = false
        supersede = {
            if (!superseded) {
                superseded = true
                fixtures.ready(room.id, guest)
            }
        }

        fixtures.leave(room.id, leaver)

        val registered = assertNotNull(fixtures.snapshots.getSnapshot(room.id, leaver))
        assertFalse(registered.isInRoom)
        assertEquals(listOf(guest), registered.readyPlayerIds)

        fixtures.leave(room.id, host)

        assertTrue(room.id to leaver in fixtures.events.dissolvedNotifications)
    }

    /** 離開者的快照寫入前房間已解散：不登記他，只請求交付最後一次通知，由交付端改送清除。 */
    @Test
    fun `a leaver is not registered when the room is gone before the write`() = runTest {
        lateinit var dissolve: suspend () -> Unit
        val fixtures = Fixtures(beforeWrite = { dissolve() })
        val (host, leaver) = List(2) { Uuid.random() }
        val room = fixtures.room(host, leaver)
        var dissolved = false
        dissolve = {
            if (!dissolved) {
                dissolved = true
                fixtures.rooms.removeRoom(room.id)
            }
        }

        fixtures.leave(room.id, leaver)

        assertNull(fixtures.snapshots.getSnapshot(room.id, leaver))
        assertEquals(LeaveReason.Voluntary, fixtures.events.departures.single().reason)
    }

    /** 被移出的成員同樣請求最後一次通知，並以非成員身分保留快照。 */
    @Test
    fun `a kicked member gets a final view and stays an observer`() = runTest {
        val fixtures = Fixtures()
        val (host, target) = List(2) { Uuid.random() }
        val room = fixtures.room(host, target)
        fixtures.snapshots.setSnapshot(target, room.toSnapshot(target))

        assertIs<Outcome.Success<Unit>>(fixtures.kick(room.id, host, target))

        assertEquals(LeaveReason.Kicked, fixtures.events.departures.single().reason)
        assertEquals(false, fixtures.snapshots.getSnapshot(room.id, target)?.isInRoom)
        assertEquals(LeaveReason.Kicked, fixtures.events.getLeaveReason(room.id, host, target))
    }

    /** 不在名冊中的玩家離開時拒絕，不發任何通知。 */
    @Test
    fun `a non-member leaving is rejected without notifications`() = runTest {
        val fixtures = Fixtures()
        val host = Uuid.random()
        val room = fixtures.room(host)
        val outsider = Uuid.random()

        assertEquals(Outcome.Error(RoomError.PlayerNotInRoom(outsider, room.id)), fixtures.leave(room.id, outsider))

        assertTrue(fixtures.events.departures.isEmpty())
        assertNull(fixtures.snapshots.getSnapshot(room.id, host))
    }

    /** 解散時通知「原成員 ∪ 有快照的觀察者」各一次，原本沒有快照的成員也收到，所有快照與歸屬都清除。 */
    @Test
    fun `dissolving notifies every member and observer once and clears them`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val spectator = Uuid.random()
        val room = fixtures.room(host, guest)
        fixtures.snapshots.setSnapshot(host, room.toSnapshot(host))
        fixtures.snapshots.setSnapshot(spectator, room.toSnapshot(spectator))

        assertIs<Outcome.Success<Unit>>(fixtures.leave(room.id, host))

        assertEquals(listOf(room.id to host, room.id to guest, room.id to spectator), fixtures.events.dissolvedNotifications)
        assertEquals(emptySet(), fixtures.snapshots.getAllObservers(room.id))
        assertNull(fixtures.memberships.getVenueId(host))
        assertNull(fixtures.memberships.getVenueId(guest))
    }

    /** 解散清理前同一場地已重建房間：保留新房間觀察者的快照，不送解散通知。 */
    @Test
    fun `dissolving keeps snapshots when the venue is rebuilt before cleanup`() = runTest {
        lateinit var rebuild: suspend () -> Unit
        val fixtures = Fixtures(beforeRemoval = { rebuild() })
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)
        fixtures.snapshots.setSnapshot(guest, room.toSnapshot(guest))
        var rebuilt = false
        rebuild = {
            if (!rebuilt) {
                rebuilt = true
                fixtures.rooms.setRoom(Room(id = room.id, hostId = guest, gameConfig = room.gameConfig, playerIds = listOf(guest)))
            }
        }

        fixtures.leave(room.id, host)

        assertNotNull(fixtures.snapshots.getSnapshot(room.id, guest))
        assertTrue(fixtures.events.dissolvedNotifications.isEmpty())
    }

    /** 離開者在快照寫入前重新加入：保留加入寫入的成員快照，不以非成員身分登記。 */
    @Test
    fun `a leaver who rejoins before the write keeps the member snapshot`() = runTest {
        lateinit var rejoin: suspend () -> Unit
        val fixtures = Fixtures(beforeWrite = { rejoin() })
        val (host, leaver) = List(2) { Uuid.random() }
        val room = fixtures.room(host, leaver)
        var rejoined = false
        rejoin = {
            if (!rejoined) {
                rejoined = true
                assertIs<Outcome.Success<Unit>>(fixtures.join(room.id, leaver))
            }
        }

        fixtures.leave(room.id, leaver)

        assertTrue(assertNotNull(fixtures.snapshots.getSnapshot(room.id, leaver)).isInRoom)
        assertEquals(room.id, fixtures.memberships.getVenueId(leaver))
    }

    /** 離開者在釋放歸屬前已重新加入：保留他的場地歸屬與成員快照，不送最後內容。 */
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

        assertEquals(room.id, fixtures.memberships.getVenueId(leaver))
        assertNull(fixtures.snapshots.getSnapshot(room.id, leaver))
    }

    /** 解散清理前場地已開始對局：保留快照，不送解散通知。 */
    @Test
    fun `dissolving keeps snapshots when the venue starts a game before cleanup`() = runTest {
        lateinit var startGame: suspend () -> Unit
        val fixtures = Fixtures(beforeRemoval = { startGame() })
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)
        fixtures.snapshots.setSnapshot(guest, room.toSnapshot(guest))
        var started = false
        startGame = {
            if (!started) {
                started = true
                val game = Game(tableState = FakeTableStateFactory.create(id = room.id, config = RiichiRuleConfig()), flowConfig = GameFlowConfig())
                fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (room.id to game)), Unit) }
            }
        }

        fixtures.leave(room.id, host)

        assertNotNull(fixtures.snapshots.getSnapshot(room.id, guest))
        assertTrue(fixtures.events.dissolvedNotifications.isEmpty())
    }

    /** 解散通知送出時，所有收件者的快照都已清除。 */
    @Test
    fun `dissolving clears every snapshot before notifying`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)
        fixtures.snapshots.setSnapshot(host, room.toSnapshot(host))
        fixtures.snapshots.setSnapshot(guest, room.toSnapshot(guest))
        val observersWhenNotified = mutableListOf<Set<Uuid>>()
        val events = object : RoomEventPublisher by fixtures.events {
            override suspend fun publishDissolved(roomId: Uuid, targetPlayerId: Uuid) {
                observersWhenNotified += fixtures.snapshots.getAllObservers(roomId)
                fixtures.events.publishDissolved(roomId, targetPlayerId)
            }
        }

        LeaveRoomUseCase(fixtures.rooms, fixtures.memberships, fixtures.snapshots, events)(room.id, host)

        assertEquals(listOf(emptySet<Uuid>(), emptySet()), observersWhenNotified)
    }

    /** 建立房間時先寫入房主的快照，再發送建立通知。 */
    @Test
    fun `creating a room writes the host snapshot before the created notification`() = runTest {
        val fixtures = Fixtures()
        val host = Uuid.random()
        val roomId = Uuid.random()
        var snapshotWhenNotified: Boolean? = null
        val events = object : RoomEventPublisher by fixtures.events {
            override suspend fun publishJoin(roomId: Uuid, targetPlayerId: Uuid, joinedPlayerId: Uuid, reason: JoinReason) {
                snapshotWhenNotified = fixtures.snapshots.getSnapshot(roomId, targetPlayerId)?.isInRoom
                fixtures.events.publishJoin(roomId, targetPlayerId, joinedPlayerId, reason)
            }
        }

        CreateRoomUseCase(fixtures.store, fixtures.memberships, fixtures.snapshots, events)(roomId, host, GameConfig(FakeMahjongRuleConfig()))

        assertEquals(true, snapshotWhenNotified)
        assertEquals(JoinReason.Created, fixtures.events.getJoinReason(roomId, host, host))
    }

    /** 準備狀態改變時，原本沒有快照的成員也寫入快照並收到通知。 */
    @Test
    fun `a ready change fills a missing member snapshot`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val room = fixtures.room(host, guest)

        fixtures.ready(room.id, guest)

        assertEquals(listOf(guest), assertNotNull(fixtures.snapshots.getSnapshot(room.id, host)).readyPlayerIds)
        assertEquals(true, fixtures.events.getReadyStatus(room.id, host, guest))
    }

    /** 房間已滿而被拒絕的加入不建立快照。 */
    @Test
    fun `a join rejected by a full room leaves no snapshot`() = runTest {
        val fixtures = Fixtures()
        val members = List(FakeMahjongRuleConfig().maxPlayers) { Uuid.random() }
        val room = fixtures.room(*members.toTypedArray())
        val joiner = Uuid.random()

        assertEquals(Outcome.Error(RoomError.RoomIsFull(room.id)), fixtures.join(room.id, joiner))

        assertNull(fixtures.snapshots.getSnapshot(room.id, joiner))
        assertNull(fixtures.memberships.getVenueId(joiner))
    }

    /** 加入者不需要事先同步快照，也會收到成員視角的快照與加入通知。被拒絕的加入不建立快照。 */
    @Test
    fun `a joiner gets a member snapshot without a prior sync and a rejected join leaves none`() = runTest {
        val fixtures = Fixtures()
        val host = Uuid.random()
        val room = fixtures.room(host)
        val joiner = Uuid.random()

        assertIs<Outcome.Success<Unit>>(fixtures.join(room.id, joiner))

        assertTrue(assertNotNull(fixtures.snapshots.getSnapshot(room.id, joiner)).isInRoom)
        assertEquals(JoinReason.Joined, fixtures.events.getJoinReason(room.id, joiner, joiner))
        assertEquals(JoinReason.Joined, fixtures.events.getJoinReason(room.id, host, joiner))

        val missingRoom = Uuid.random()
        assertIs<Outcome.Error<RoomError>>(fixtures.join(missingRoom, Uuid.random()))
        assertEquals(emptySet(), fixtures.snapshots.getAllObservers(missingRoom))
    }

    /** 已被後來的變更取代的房間不寫入快照，也不回報任何寫入的成員。 */
    @Test
    fun `a replaced room writes no snapshots`() = runTest {
        val fixtures = Fixtures()
        val host = Uuid.random()
        val room = fixtures.room(host)
        fixtures.rooms.setRoom(room.copy(readyPlayerIds = listOf(host)))

        val written = RoomSnapshotPublication.write(room, fixtures.snapshots, fixtures.rooms::getPublishedRoom)

        assertEquals(emptySet(), written)
        assertNull(fixtures.snapshots.getSnapshot(room.id, host))
    }

    /** 換策略時所有成員收到房間更新，快照帶新策略。換成相同策略與失敗的操作不寫入也不通知。 */
    @Test
    fun `changing a strategy updates every member and an unchanged one does not`() = runTest {
        val fixtures = Fixtures()
        val (host, guest, ai) = List(3) { Uuid.random() }
        val room = fixtures.room(host, guest, ai, aiStrategies = mapOf(ai to BuiltInAiStrategyKeys.BEGINNER))

        assertEquals(Outcome.Success(BuiltInAiStrategyKeys.BEGINNER), fixtures.changeStrategy(room.id, host, ai, OTHER_STRATEGY))

        assertEquals(listOf(room.id to host, room.id to guest, room.id to ai), fixtures.events.updatedNotifications)
        assertEquals(OTHER_STRATEGY, assertNotNull(fixtures.snapshots.getSnapshot(room.id, guest)).aiPlayerStrategyKeys[ai])

        fixtures.events.updatedNotifications.clear()
        fixtures.changeStrategy(room.id, host, ai, OTHER_STRATEGY)
        fixtures.changeStrategy(room.id, guest, ai, BuiltInAiStrategyKeys.BEGINNER)

        assertTrue(fixtures.events.updatedNotifications.isEmpty())
    }

    /** 非房主不能解除排除；房主解除全部時通知成員，名單已空時再解除全部不通知。 */
    @Test
    fun `allowing everyone notifies once and a non-host is rejected`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val excluded = Uuid.random()
        val room = fixtures.room(host, guest, admission = RoomAdmissionState(excludedParticipants = mapOf(RoomParticipantIdentity.player(excluded) to excluded)))

        assertEquals(Outcome.Error(RoomError.NotHost(guest)), fixtures.allow(room.id, guest, null))
        assertTrue(fixtures.events.updatedNotifications.isEmpty())

        assertIs<Outcome.Success<Unit>>(fixtures.allow(room.id, host, null))
        assertEquals(listOf(room.id to host, room.id to guest), fixtures.events.updatedNotifications)

        fixtures.events.updatedNotifications.clear()
        fixtures.allow(room.id, host, null)
        assertTrue(fixtures.events.updatedNotifications.isEmpty())
    }

    /** 解除排除時所有成員收到房間更新，排除名單只出現在房主的快照中。解除不存在的記錄不通知。 */
    @Test
    fun `allowing a participant updates members and keeps the list for the host`() = runTest {
        val fixtures = Fixtures()
        val (host, guest) = List(2) { Uuid.random() }
        val excluded = List(2) { Uuid.random() }
        val room = fixtures.room(
            host,
            guest,
            admission = RoomAdmissionState(excludedParticipants = excluded.associateBy { RoomParticipantIdentity.player(it) }),
        )

        assertIs<Outcome.Success<Unit>>(fixtures.allow(room.id, host, excluded.first()))

        assertEquals(listOf(room.id to host, room.id to guest), fixtures.events.updatedNotifications)
        assertEquals(listOf(excluded.last()), assertNotNull(fixtures.snapshots.getSnapshot(room.id, host)).excludedPlayerIds)
        assertEquals(emptyList(), assertNotNull(fixtures.snapshots.getSnapshot(room.id, guest)).excludedPlayerIds)

        fixtures.events.updatedNotifications.clear()
        fixtures.allow(room.id, host, Uuid.random())

        assertTrue(fixtures.events.updatedNotifications.isEmpty())
    }

    /**
     * 使用正式權威儲存、快照與歸屬 repository 的房間用例組合。
     *
     * @param beforeRemoval 條件移除快照前執行，用來插入其他提交。
     * @param beforeRelease 條件釋放場地歸屬前執行，用來插入其他提交。
     * @param beforeWrite 條件批次寫入快照前執行，用來插入其他提交。
     */
    private class Fixtures(
        beforeRemoval: suspend () -> Unit = {},
        beforeRelease: suspend () -> Unit = {},
        beforeWrite: suspend () -> Unit = {},
    ) {
        val store = AuthoritativeStateStore()
        val rooms = RoomRepositoryImpl(store)
        val snapshots = HookedSnapshots(RoomSnapshotRepositoryImpl(), beforeRemoval, beforeWrite)
        val memberships = HookedReleaseMemberships(PlayerMembershipRepositoryImpl(), beforeRelease)
        val events = FakeRoomEventPublisher()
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

        suspend fun leave(roomId: Uuid, playerId: Uuid) = LeaveRoomUseCase(rooms, memberships, snapshots, events)(roomId, playerId)

        suspend fun kick(roomId: Uuid, operatorId: Uuid, targetId: Uuid) = KickPlayerUseCase(rooms, memberships, snapshots, events)(roomId, operatorId, targetId)

        suspend fun join(roomId: Uuid, playerId: Uuid) = JoinRoomUseCase(rooms, memberships, snapshots, events)(roomId, playerId)

        suspend fun ready(roomId: Uuid, playerId: Uuid) = ToggleReadyUseCase(rooms, snapshots, events)(roomId, playerId)

        suspend fun changeStrategy(roomId: Uuid, operatorId: Uuid, aiId: Uuid, key: String) = ChangeAiStrategyUseCase(rooms, strategies, snapshots, events)(roomId, operatorId, aiId, key)

        suspend fun allow(roomId: Uuid, operatorId: Uuid, previousPlayerId: Uuid?) = AllowRoomParticipantUseCase(rooms, snapshots, events)(roomId, operatorId, previousPlayerId)
    }

    /**
     * 條件移除與條件批次寫入前先執行對應的動作，其餘照 [delegate] 處理。
     *
     * @property delegate 實際保存快照的 repository。
     * @property beforeRemoval 條件移除前執行的動作。
     * @property beforeWrite 條件批次寫入前執行的動作。
     */
    private class HookedSnapshots(
        private val delegate: RoomSnapshotRepository,
        private val beforeRemoval: suspend () -> Unit,
        private val beforeWrite: suspend () -> Unit,
    ) : RoomSnapshotRepository by delegate {
        override suspend fun removeSnapshotIf(roomId: Uuid, observerId: Uuid, isStillValid: () -> Boolean): Boolean {
            beforeRemoval()
            return delegate.removeSnapshotIf(roomId, observerId, isStillValid)
        }

        override suspend fun setRoomSnapshotsIf(
            roomId: Uuid,
            recipientIds: Collection<Uuid>,
            snapshotFor: (Uuid) -> RoomSnapshot,
            isStillValid: () -> Boolean,
        ): Set<Uuid> {
            beforeWrite()
            return delegate.setRoomSnapshotsIf(roomId, recipientIds, snapshotFor, isStillValid)
        }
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
