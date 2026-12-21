package com.doublemoon1119.mahjongcraft.rules.testing

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import kotlin.time.Duration

/**
 * 以 [store] 與 [memberships] 建立測試用的 [ServerSessionAuthority]。
 *
 * 遊戲倉庫以內建規則的組件定義驗證桌況。決策計時、可用狀態同步與離線暫停用不會自行前進的測試零件：時鐘停在零、展示從不忙碌、所有玩家都在線、觀戰同步只記錄。
 * 需要控制這些零件的測試直接組裝 [ServerSessionAuthority]。
 *
 * @param store 測試的權威狀態儲存。
 * @param memberships 測試的玩家成員資格。
 * @param games 測試的對局倉庫，預設為讀寫 [store] 並驗證內建元件的倉庫。
 * @param rooms 測試的房間倉庫，預設為讀寫 [store] 的倉庫。
 * @return 綁定 [store]、[memberships]、[games] 與 [rooms] 的權威狀態入口。
 */
fun testServerSessionAuthority(
    store: AuthoritativeStateStore,
    memberships: PlayerMembershipRepository = PlayerMembershipRepositoryImpl(),
    games: GameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry),
    rooms: RoomRepository = RoomRepositoryImpl(store),
): ServerSessionAuthority {
    val registries = bundledCoreExtensionRegistries()
    val clock = object : MonotonicClock {
        override fun now(): Duration = Duration.ZERO
    }
    val timerManager = GameDecisionTimerManager(
        gameRepository = games,
        authorityResolver = GameDecisionAuthorityResolver(),
        timerFactory = PlayerDecisionTimerFactory(clock),
        clock = clock,
    )
    val offlinePause = OfflineMatchPause(
        gameRepository = games,
        presence = PlayerPresence { true },
        clock = clock,
    )
    return ServerSessionAuthority(
        store = store,
        memberships = memberships,
        games = games,
        rooms = rooms,
        decisionTimerManager = timerManager,
        decisionAvailabilityService = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            offlinePause = offlinePause,
        ),
        offlineMatchPause = offlinePause,
        aiStrategies = RoomAiStrategies(registries.aiStrategyRegistry, registries.moduleRegistry),
    )
}
