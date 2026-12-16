package com.doublemoon1119.mahjongcraft.flow.server.game.command

/**
 * 命令怎麼完成真人玩家的決策。
 *
 * @property timedOut 是否因逾時由伺服器代打。否則是玩家自己或自己開啟的自動操作完成。
 * @property releasesForcedAutoPlay 採用時是否解除強制自動操作。
 */
internal enum class DecisionCompletion(val timedOut: Boolean, val releasesForcedAutoPlay: Boolean) {
    /** 玩家自己或自己開啟的自動操作完成。 */
    ACTIVE(timedOut = false, releasesForcedAutoPlay = false),

    /** 逾時後由伺服器代打完成，同時解除強制自動操作。 */
    TIMED_OUT(timedOut = true, releasesForcedAutoPlay = true),
}
