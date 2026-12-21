package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActiveDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSamples
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.VenueDecisionTimers
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 以隨機交錯的權威變更、可見範圍變化、連線更換、初始化、載入替換、場地失效、送出失敗與三個位置的提交注入驅動同步，並檢查：
 *
 * - 每次送出的視圖等於送出當下的樣本與身分投影出的結果，而且送到玩家目前的連線；
 * - 互動回覆送出時，客戶端已持有以回覆樣本投影出的視圖；
 * - 每次送出的決策元件等於送出當下的權威樣本、計時樣本與時間判斷出的結果，而且送到玩家目前的連線；
 * - 停止變動並連跑數輪後，每條已初始化連線的每個場地都等於目前的投影（沒收到等於 [ObserverView.HIDDEN]），
 *   客戶端保存的占用也與視圖一致；客戶端持有的決策等於目前計時中的決策與伺服器時間的剩餘時間，沒有決策時不持有。
 *
 * 權威變更除了隨機寫入，也包含加入與離開房間、踢出成員後立即開局、由房間開局、回到房間、對局收緊旁觀、
 * 以同識別碼的新來源重新載入，以及同一場地換成新的來源或清空。可見範圍另有同一條連線整批換掉追蹤場地（例如換維度）。
 * 計時另有開始、停止與換上新計時器、清除全部計時器、時間前進、場地同步與全域校正、決策送不出去，以及在捕捉場地來源時換上新
 * 計時器。
 */
class ObserverViewReplicatorModelTest {
    /** 以多組固定種子各跑一段隨機動作。失敗訊息帶種子，可重現。 */
    @Test
    fun `random interleavings converge to the current projection`() = runTest {
        val activeDecisionsSent = (0 until SEEDS).sumOf { seed -> Scenario(Random(seed), seed).run() }
        assertTrue(activeDecisionsSent > 0, "The scenarios send active decisions")
    }

    /**
     * 一組種子的情境。
     *
     * @property random 動作來源。
     * @property seed 種子，只用在失敗訊息。
     */
    private class Scenario(private val random: Random, private val seed: Int) {
        /** 場地。 */
        private val venueIds = List(VENUES) { Uuid.random() }

        /** 真人玩家。 */
        private val playerIds = List(PLAYERS) { Uuid.random() }

        /** 權威狀態。 */
        private val store = AuthoritativeStateStore()

        /** 可見範圍、互動資格與連線。 */
        private val audience = FakeAudience()

        /** 實際投影。 */
        private val projector = CountingProjector(defaultProjector())

        /** 用來計算預期結果的投影，不受注入影響。 */
        private val oracle = defaultProjector()

        /** 每條連線的客戶端模型。 */
        private val clients = mutableMapOf<ObserverConnection, ClientModel>()

        /** 已要求初始化的連線。 */
        private val initialized = mutableSetOf<ObserverConnection>()

        /** 檢查每次送出、再交給客戶端模型的送出器。 */
        private val sender = CheckingSender()

        /** 計時樣本。 */
        private val timers = TestTimerSource()

        /** 計算剩餘時間的時間來源。 */
        private val clock = TestMonotonicClock()

        /** 用來計算預期決策的投影。 */
        private val decisionOracle = testDecisionProjector()

        /** 下一個配發給場地計時內容的版本。 */
        private var nextTimerVersion = 1L

        /** 受測的同步。 */
        private val replicator = testReplicator(store = store, projector = projector, audience = audience, sender = sender, timerSource = timers, clock = clock)

        /** 送出過的計時中決策數。 */
        private var activeDecisionsSent = 0

        /**
         * 跑完隨機動作後收斂並檢查。
         *
         * @return 送出過的計時中決策數。
         */
        suspend fun run(): Int {
            repeat(STEPS) { step(it) }
            sender.acceptEpochs = true
            sender.acceptViews = true
            projector.onNextProject = null
            audience.onNextIsTracking = null
            sender.onNextSend = null
            sender.acceptDecisions = true
            sender.onNextCapture = null
            repeat(CONVERGENCE_ROUNDS) { replicator.replicate() }
            replicator.correctAll()
            assertConverged()
            return activeDecisionsSent
        }

        /** 執行一個隨機動作。 */
        private suspend fun step(index: Int) {
            when (random.nextInt(ACTIONS)) {
                0 -> venueIds.random(random).let { store.putRoom(it, randomRoom(it)) }
                1 -> store.putRoom(venueIds.random(random), null)
                2 -> store.putGame(randomGame())
                3 -> audience.track(venueIds.random(random), playerIds.random(random), random.nextBoolean())
                4 -> audience.interact(venueIds.random(random), playerIds.random(random), random.nextBoolean())
                5 -> connect(playerIds.random(random))
                6 -> audience.connections.remove(playerIds.random(random))
                7 -> audience.connections[playerIds.random(random)]?.let { connection ->
                    initialized += connection
                    replicator.requestInitialization(connection)
                }
                8 -> store.load(store.snapshot())
                9 -> sender.acceptEpochs = random.nextInt(4) != 0
                10 -> sender.acceptViews = random.nextInt(4) != 0
                11 -> injectCommit()
                12 -> requestInvalidation()
                13 -> requestInteraction()
                14 -> replicator.requestRefresh(venueIds.random(random))
                15 -> changeMembership()
                16 -> startGameFromRoom(store.snapshot().rooms.values.randomOrNull(random))
                17 -> returnToRoom()
                18 -> replaceSource()
                19 -> tightenSpectating()
                20 -> reloadWithReusedId()
                21 -> kickThenStart()
                22 -> changeDimension(playerIds.random(random))
                23 -> startTimers()
                24 -> stopTimers(venueIds.random(random))
                25 -> timers.samples.value = DecisionTimerSamples(clearGeneration = timers.samples.value.clearGeneration + 1, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L)
                26 -> clock.now += random.nextInt(1, 5).seconds
                27 -> replicator.synchronize(venueIds.random(random), correctDecision = random.nextBoolean())
                28 -> replicator.correctAll()
                29 -> sender.acceptDecisions = random.nextInt(4) != 0
                30 -> sender.onNextCapture = { startTimers() }
                else -> replicator.replicate()
            }
            if (index % 3 == 0) replicator.replicate()
        }

        /** 建立玩家的新連線並要求初始化。 */
        private fun connect(playerId: Uuid) {
            val connection = audience.connect(playerId)
            clients[connection] = ClientModel()
            initialized += connection
            replicator.requestInitialization(connection)
        }

        /** 在投影中、複查可見範圍時或送出時插入一次權威提交。 */
        private fun injectCommit() {
            val commit = { store.commitBlocking { putGame(randomGame()) } }
            when (random.nextInt(3)) {
                0 -> projector.onNextProject = commit
                1 -> audience.onNextIsTracking = commit
                else -> sender.onNextSend = commit
            }
        }

        /** 依目前的權威狀態替一場對局所有要做決策的玩家換上新的計時器。沒有對局或沒有人要做決策時不做事。 */
        private fun startTimers() {
            val published = store.published.value
            val game = published.snapshot.games.values.randomOrNull(random) ?: return
            val started = GameDecisionAuthorityResolver().resolve(game).mapValues { (playerId, decision) ->
                ActiveDecisionTimer(
                    decision = decision,
                    timer = PlayerDecisionTimer(playerId = playerId, startedAt = clock.now, baseDuration = 10.seconds, reserveAtStart = 20.seconds),
                    loadGeneration = published.loadGeneration,
                )
            }
            if (started.isEmpty()) return
            val samples = timers.samples.value
            timers.samples.value = samples.copy(venues = samples.venues + (game.id to VenueDecisionTimers(nextTimerVersion++, started)), removedVersions = samples.removedVersions - game.id)
        }

        /** 移除場地的計時器。 */
        private fun stopTimers(venueId: Uuid) {
            val samples = timers.samples.value
            timers.samples.value = samples.copy(venues = samples.venues - venueId, removedVersions = samples.removedVersions + (venueId to nextTimerVersion++))
        }

        /** 有房間時讓一位真人加入，或讓房主以外的一位成員離開。 */
        private suspend fun changeMembership() {
            val room = store.snapshot().rooms.values.randomOrNull(random) ?: return
            val joiner = playerIds.filter { it !in room.playerIds }.randomOrNull(random)
            val leaver = room.playerIds.filter { it != room.hostId }.randomOrNull(random)
            val playerIds = if (joiner != null && (leaver == null || random.nextBoolean())) room.playerIds + joiner else room.playerIds - setOfNotNull(leaver)
            store.putRoom(room.id, room.copy(playerIds = playerIds))
        }

        /** 房主踢出一位成員後立即以剩下的成員開局，兩次寫入之間不跑同步。 */
        private suspend fun kickThenStart() {
            val room = store.snapshot().rooms.values.randomOrNull(random) ?: return
            val kicked = room.playerIds.filter { it != room.hostId }.randomOrNull(random) ?: return
            val remaining = room.copy(playerIds = room.playerIds - kicked)
            store.putRoom(room.id, remaining)
            startGameFromRoom(remaining)
        }

        /** 同一條連線不再追蹤原本的任何場地，改為追蹤原本沒有追蹤的另一個場地；原本已追蹤所有場地時只清空。 */
        private fun changeDimension(playerId: Uuid) {
            val next = venueIds.filter { playerId !in audience.tracking[it].orEmpty() }.randomOrNull(random)
            venueIds.forEach { audience.track(it, playerId, isTracking = false) }
            next?.let { audience.track(it, playerId) }
        }

        /** 以 [room] 的成員在同一場地開局；只有房主一位真人時由 AI 補位。沒有房間時不做事。 */
        private suspend fun startGameFromRoom(room: Room?) {
            room ?: return
            val second = room.humanPlayerIds.filter { it != room.hostId }.randomOrNull(random)
            store.putGame(testGame(id = room.id, hostId = room.hostId, secondId = second ?: Uuid.random(), secondIsAi = second == null))
        }

        /** 對局結束後同一批真人回到同一場地的房間。 */
        private suspend fun returnToRoom() {
            val game = store.snapshot().games.values.randomOrNull(random) ?: return
            store.putRoom(game.id, testRoom(id = game.id, hostId = game.hostId, members = game.humanPlayerIds.filter { it != game.hostId }))
        }

        /**
         * 舊來源移除後登記失效，接著場地可能由同識別碼的新來源寫入新的房間。
         *
         * 和平台一樣，交付時場地仍沒有任何權威內容，失效才有效；新來源已寫入時丟棄失效，場地照一般規則同步。
         */
        private suspend fun replaceSource() {
            val venueId = venueIds.random(random)
            store.putRoom(venueId, null)
            replicator.requestVenueInvalidation(
                id = venueId,
                capturedConnections = audience.connections.values.toSet(),
                requestId = Uuid.random(),
                isStillValid = { store.state.value.let { venueId !in it.rooms && venueId !in it.games } },
                qualifiedConnections = { emptySet() },
            )
            if (random.nextBoolean()) store.putRoom(venueId, randomRoom(venueId))
        }

        /** 進行中的對局切換旁觀設定：關閉旁觀，或只讓旁觀者看到和牌者的手牌。 */
        private suspend fun tightenSpectating() {
            val game = store.snapshot().games.values.randomOrNull(random) ?: return
            val flowConfig = if (random.nextBoolean()) {
                game.flowConfig.copy(spectatingPolicy = SpectatingPolicy.DISABLED)
            } else {
                game.flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN)
            }
            store.putGame(game.copy(flowConfig = flowConfig))
        }

        /** 重新載入權威狀態，其中一個場地換成同識別碼的新來源。 */
        private suspend fun reloadWithReusedId() {
            val venueId = venueIds.random(random)
            val snapshot = store.snapshot()
            store.load(snapshot.copy(rooms = snapshot.rooms + (venueId to randomRoom(venueId)), games = snapshot.games - venueId))
        }

        /** 登記一筆場地失效，可能已不再有效。 */
        private fun requestInvalidation() {
            val stillValid = random.nextBoolean()
            replicator.requestVenueInvalidation(
                id = venueIds.random(random),
                capturedConnections = audience.connections.values.toSet(),
                requestId = Uuid.random(),
                isStillValid = { stillValid },
                qualifiedConnections = { emptySet() },
            )
        }

        /** 登記一次互動；回覆送出時檢查客戶端已持有同一份樣本的視圖。 */
        private fun requestInteraction() {
            val playerId = playerIds.random(random)
            val connection = audience.connections[playerId] ?: return
            val venueId = venueIds.random(random)
            val result = ObserverInteractionReply.Result.entries.random(random)
            replicator.requestInteraction(
                connection = connection,
                venueId = venueId,
                reply = testReply(supersedesPending = random.nextBoolean()) { replyConnection, replyVenueId, sample ->
                    assertSame(connection, replyConnection, "seed $seed: reply goes to the requesting connection")
                    val client = assertNotNull(clients[connection], "seed $seed: reply to an unknown connection")
                    assertEquals(
                        expected = expectedView(sample, replyVenueId, playerId),
                        actual = client.views[replyVenueId] ?: ObserverView.HIDDEN,
                        message = "seed $seed: the client holds the venue view of the reply sample",
                    )
                    if (result == ObserverInteractionReply.Result.DELIVERED) {
                        client.applyOccupancy(replyVenueId, occupancyOf(sample, replyVenueId))
                        assertEquals(occupancyOf(sample, replyVenueId), client.occupancy[replyVenueId], "seed $seed: a delivered reply stores the occupancy")
                    }
                    result
                },
            )
        }

        /** 停止變動後，每條已初始化的目前連線都持有每個場地的目前投影。 */
        private fun assertConverged() {
            val sample = store.published.value.snapshot
            audience.connections.values.filter { it in initialized }.forEach { connection ->
                val client = assertNotNull(clients[connection])
                assertTrue(client.epoch != null, "seed $seed: an initialized connection has an epoch")
                venueIds.forEach { venueId ->
                    val expected = expectedView(sample, venueId, connection.observerId)
                    assertEquals(
                        expected = expected,
                        actual = client.views[venueId] ?: ObserverView.HIDDEN,
                        message = "seed $seed: venue view after convergence",
                    )
                    val occupancy = client.occupancy[venueId]
                    if (expected == ObserverView.HIDDEN) {
                        assertEquals(null, occupancy, "seed $seed: a hidden venue keeps no occupancy")
                    } else if (occupancy != null) {
                        assertEquals(Occupancy.of(expected.base), occupancy, "seed $seed: the stored occupancy follows the view")
                    }
                    val held = client.decisions[venueId]
                    when (val resolution = resolveDecision(venueId, connection.observerId, held)) {
                        DecisionResolution.Unsettled -> Unit
                        DecisionResolution.None -> assertEquals(null, held, "seed $seed: no decision is held without a current timer")
                        is DecisionResolution.Active -> assertEquals(
                            expected = HeldDecision(resolution.timer.decision, deliveryOf(resolution)),
                            actual = held,
                            message = "seed $seed: the held decision is the current one with the server time left",
                        )
                    }
                }
            }
        }

        /** 依樣本與目前的可見範圍、互動資格計算玩家在場地應持有的視圖。 */
        private fun expectedView(sample: AuthoritativeStateSnapshot, venueId: Uuid, observerId: Uuid): ObserverView {
            val venue: Any? = sample.games[venueId] ?: sample.rooms[venueId]
            val role = ObserverRole.roleOf(
                venue = venue,
                observerId = observerId,
                isTracking = observerId in audience.tracking[venueId].orEmpty(),
                isInteracting = observerId in audience.interacting[venueId].orEmpty(),
            )
            return oracle.project(venue, sample.gameRevisions[venueId], observerId, role)
        }

        /** 以目前的權威樣本與計時樣本判斷玩家在場地的決策；[held] 是客戶端持有的決策。 */
        private fun resolveDecision(venueId: Uuid, observerId: Uuid, held: HeldDecision?): DecisionResolution {
            val published = store.published.value
            val game = published.snapshot.games[venueId]
            return decisionOracle.resolve(game, observerId, timers.samples.value.timersOf(venueId), published.loadGeneration, held?.identity)
        }

        /** 計時中的決策在目前時間送出的內容。 */
        private fun deliveryOf(resolution: DecisionResolution.Active): ObserverDecisionDelivery.Active = ObserverDecisionDelivery.Active(
            phase = resolution.timer.decision.phase,
            remaining = resolution.timer.timer.statusAt(clock.now),
            prompt = TestDecisionPrompt,
        )

        /** 樣本中場地的占用種類。 */
        private fun occupancyOf(sample: AuthoritativeStateSnapshot, venueId: Uuid): Occupancy = when {
            venueId in sample.games -> Occupancy.GAME
            venueId in sample.rooms -> Occupancy.ROOM
            else -> Occupancy.VACANT
        }

        /** 隨機房間：房主與部分其他真人。 */
        private fun randomRoom(venueId: Uuid): Room {
            val hostId = playerIds.random(random)
            return testRoom(id = venueId, hostId = hostId, members = playerIds.filter { it != hostId && random.nextBoolean() })
        }

        /** 隨機對局：一位真人與一位真人或 AI；一半是東家已摸牌、等他出牌的對局。 */
        private fun randomGame(): Game {
            val hostId = playerIds.random(random)
            val secondIsAi = random.nextBoolean()
            val secondId = if (secondIsAi) Uuid.random() else playerIds.filter { it != hostId }.random(random)
            val id = venueIds.random(random)
            val game = testGame(id = id, hostId = hostId, secondId = secondId, secondIsAi = secondIsAi)
            return if (random.nextBoolean()) game.copy(tableState = timedGame(id, hostId, secondId).tableState) else game
        }

        /** 檢查送出內容後交給客戶端模型的送出器。 */
        private inner class CheckingSender : ObserverViewSender {
            /** 同步輪次通知是否送得出。 */
            var acceptEpochs = true

            /** 視圖是否送得出。 */
            var acceptViews = true

            /** 下一次 [send] 開始時執行一次的動作。 */
            var onNextSend: (() -> Unit)? = null

            /** 決策元件是否送得出。 */
            var acceptDecisions = true

            /** 下一次 [captureSource] 開始時執行一次的動作。 */
            var onNextCapture: (() -> Unit)? = null

            override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean {
                if (!acceptEpochs) return false
                clients.getOrPut(connection) { ClientModel() }.beginEpoch(epoch)
                return true
            }

            override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, update: ObserverViewUpdate, source: Any?): Boolean {
                assertSame(audience.connections[connection.observerId], connection, "seed $seed: views go to the current connection")
                assertEquals(
                    expected = expectedView(store.published.value.snapshot, venueId, connection.observerId),
                    actual = update.view,
                    message = "seed $seed: a sent view equals the projection of the checked sample",
                )
                onNextSend?.let { action ->
                    onNextSend = null
                    action()
                }
                if (!acceptViews) return false
                clients.getOrPut(connection) { ClientModel() }.apply(epoch, venueId, update)
                return true
            }

            override fun captureSource(venueId: Uuid): ObserverVenueSource {
                onNextCapture?.let { action ->
                    onNextCapture = null
                    action()
                }
                return TestVenueSource(venueId)
            }

            override fun sendDecision(
                connection: ObserverConnection,
                venueId: Uuid,
                epoch: Long,
                decision: ObserverDecisionDelivery,
                source: ObserverVenueSource,
            ): Boolean {
                assertSame(audience.connections[connection.observerId], connection, "seed $seed: decisions go to the current connection")
                val client = clients.getOrPut(connection) { ClientModel() }
                val held = client.decisions[venueId]?.takeIf { epoch == client.epoch }
                val next = when (val resolution = resolveDecision(venueId, connection.observerId, held)) {
                    DecisionResolution.Unsettled -> fail("seed $seed: an unsettled decision is not sent")
                    DecisionResolution.None -> null
                    is DecisionResolution.Active -> HeldDecision(resolution.timer.decision, deliveryOf(resolution))
                }
                assertEquals(
                    expected = next?.delivery ?: ObserverDecisionDelivery.None,
                    actual = decision,
                    message = "seed $seed: a sent decision equals the current authority, timer and time",
                )
                if (!acceptDecisions) return false
                if (next != null) activeDecisionsSent++
                client.applyDecision(epoch, venueId, next)
                return true
            }

            override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
                connections.forEach { connection ->
                    val client = clients[connection] ?: fail("seed $seed: invalidation to an unknown connection")
                    client.removeVenueWithDecision(venueId)
                }
                return true
            }
        }
    }

    /**
     * 客戶端：只接受遞增的同步輪次，換輪次時清掉所有場地；輪次不符的視圖丟棄。
     *
     * 占用只由互動回覆建立；之後的視圖更新已保存的占用，看不到或移除場地時連同占用一起清掉。
     */
    private class ClientModel {
        /** 目前的同步輪次。 */
        var epoch: Long? = null

        /** 以場地索引的視圖。沒有紀錄等於 [ObserverView.HIDDEN]。 */
        val views = mutableMapOf<Uuid, ObserverView>()

        /** 以場地索引的占用種類。 */
        val occupancy = mutableMapOf<Uuid, Occupancy>()

        /** 以場地索引、持有的決策提示與倒數。 */
        val decisions = mutableMapOf<Uuid, HeldDecision>()

        /** 開始新的同步輪次。 */
        fun beginEpoch(newEpoch: Long) {
            val current = epoch
            if (current != null && newEpoch <= current) return
            epoch = newEpoch
            views.clear()
            occupancy.clear()
            decisions.clear()
        }

        /** 套用一份決策元件。輪次不符時丟棄；[decision] 為 null 時清除。 */
        fun applyDecision(decisionEpoch: Long, venueId: Uuid, decision: HeldDecision?) {
            if (decisionEpoch != epoch) return
            if (decision == null) decisions.remove(venueId) else decisions[venueId] = decision
        }

        /** 套用一份視圖更新。沒有帶來的元件沿用已持有的內容。 */
        fun apply(viewEpoch: Long, venueId: Uuid, update: ObserverViewUpdate) {
            if (viewEpoch != epoch) return
            if (update.view == ObserverView.HIDDEN) {
                removeVenue(venueId)
                return
            }
            val held = views[venueId] ?: ObserverView.HIDDEN
            val view = ObserverView(
                base = if (update.includesBase) update.view.base else held.base,
                automaticControl = if (update.includesAutomaticControl) update.view.automaticControl else held.automaticControl,
            )
            views[venueId] = view
            if (venueId in occupancy) occupancy[venueId] = Occupancy.of(view.base)
        }

        /** 保存互動回覆帶來的占用。 */
        fun applyOccupancy(venueId: Uuid, kind: Occupancy) {
            occupancy[venueId] = kind
        }

        /** 移除場地的視圖與占用。 */
        fun removeVenue(venueId: Uuid) {
            views.remove(venueId)
            occupancy.remove(venueId)
        }

        /** 場地被移除：連同決策一起清掉。 */
        fun removeVenueWithDecision(venueId: Uuid) {
            removeVenue(venueId)
            decisions.remove(venueId)
        }
    }

    /**
     * 客戶端持有的決策。
     *
     * @property identity 送出時伺服器判斷的決策。
     * @property delivery 收到的提示與倒數。
     */
    private data class HeldDecision(val identity: PlayerDecisionIdentity, val delivery: ObserverDecisionDelivery.Active)

    /** 客戶端保存的占用種類。 */
    private enum class Occupancy {
        /** 空桌。 */
        VACANT,

        /** 等待中的房間。 */
        ROOM,

        /** 進行中的對局。 */
        GAME,

        ;

        /** [of] 所在的伴生物件。 */
        companion object {
            /** 視圖內容對應的占用種類。看不到的場地沒有占用，不應呼叫。 */
            fun of(base: ObserverBase): Occupancy = when (base) {
                is ObserverBase.Game -> GAME
                is ObserverBase.Room -> ROOM
                ObserverBase.Vacant -> VACANT
                ObserverBase.Hidden -> fail("a hidden venue has no occupancy")
            }
        }
    }

    /** [SEEDS] 等常數所在的伴生物件。 */
    private companion object {
        /** 種子數。 */
        const val SEEDS = 40

        /** 隨機動作的種類數。 */
        const val ACTIONS = 32

        /** 每組種子的動作數。 */
        const val STEPS = 150

        /** 收斂時連跑的輪數。 */
        const val CONVERGENCE_ROUNDS = 3

        /** 場地數。 */
        const val VENUES = 3

        /** 真人玩家數。 */
        const val PLAYERS = 3
    }
}
