package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import kotlinx.coroutines.flow.StateFlow

/** 提供目前所有場地的決策計時器。 */
interface DecisionTimerSampleSource {
    /** 目前所有場地的計時器。每次換上計時器後發布新值；沒有改變的場地沿用同一個項目。 */
    val samples: StateFlow<DecisionTimerSamples>
}
