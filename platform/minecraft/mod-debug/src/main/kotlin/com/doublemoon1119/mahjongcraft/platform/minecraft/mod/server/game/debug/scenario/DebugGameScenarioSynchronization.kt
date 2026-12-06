package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

/** [DebugGameScenarioPresentationSynchronizer.synchronize] 的結果。 */
enum class DebugGameScenarioSynchronization {
    /** 已清除既有呈現並發布情境桌況。 */
    PRESENTED,

    /** 場地目前的對局已不是這次載入的場次與開局，沒有清除也沒有發布。 */
    SUPERSEDED,
}
