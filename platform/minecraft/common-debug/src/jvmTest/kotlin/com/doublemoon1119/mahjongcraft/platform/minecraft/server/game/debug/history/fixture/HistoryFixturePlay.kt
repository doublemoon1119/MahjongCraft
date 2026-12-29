package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRunner
import com.doublemoon1119.mahjongcraft.rules.testing.aiStrategyServices
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries

/**
 * 照腳本打完整場，確認腳本全部執行完。
 *
 * @param fixture 測試牌譜。
 * @return 整場依序產生的歷史事件。
 */
internal suspend fun playFixtureEvents(fixture: HistoryFixture): List<HistoryOutboxEvent> {
    val core = bundledCoreExtensionRegistries()
    val runtime = HistoryFixtureRuntime.create(
        fixture = fixture,
        registries = bundledHeadlessFlowRegistries(core),
        aiStrategyServices = core.aiStrategyServices(),
        failurePolicy = ExtensionFailurePolicy.Default,
    )
    val events = mutableListOf<HistoryOutboxEvent>()
    HeadlessHistoryMatchRunner(runtime).events().collect { progress ->
        runtime.store.acknowledgeHistoryEvents(progress.events.mapTo(mutableSetOf()) { it.matchId to it.sequence })
        events += progress.events
    }
    runtime.verify()
    return events
}
