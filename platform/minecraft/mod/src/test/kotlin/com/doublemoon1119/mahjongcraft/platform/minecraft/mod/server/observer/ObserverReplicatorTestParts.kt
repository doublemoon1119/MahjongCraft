package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSampleSource
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSamples
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionProjector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration

/** 沒有任何計時器的計時樣本來源。 */
internal class NoTimerSampleSource : DecisionTimerSampleSource {
    override val samples = MutableStateFlow(DecisionTimerSamples(clearGeneration = 0L, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L))
}

/** 停在零的時間來源。 */
internal object ZeroMonotonicClock : MonotonicClock {
    override fun now(): Duration = Duration.ZERO
}

/** 不產生提示、規則程式碼失敗時直接拋出的決策投影。 */
internal fun promptlessDecisionProjector(): ObserverDecisionProjector = ObserverDecisionProjector(
    authorityResolver = GameDecisionAuthorityResolver(),
    promptProjector = { _, _, _ -> null },
    failurePolicy = ExtensionFailurePolicy.Default,
    failureListener = { _, _, failure -> throw AssertionError("Unexpected degraded projection", failure) },
)
