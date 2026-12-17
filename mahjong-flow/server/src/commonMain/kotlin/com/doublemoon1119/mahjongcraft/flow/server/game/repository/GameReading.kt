package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueGameVersion
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame

/**
 * 同一刻讀到的一局權威對局，以及讀取時它在權威狀態中的位置。
 *
 * 平台依讀到的 [game] 決定要做的事，再把整個讀取點交回流程，作為寫入的條件。比對哪些內容由各入口說明，例如
 * [com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator.dispatchOnBehalf] 與
 * [com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler.abortIfCurrent]。
 * 讀取點只在同一次伺服器執行、同一次權威狀態載入內有意義，不保存。
 *
 * @property game 讀到的對局。
 * @property version 讀到時這一局的版本。
 */
class GameReading internal constructor(
    val game: Game,
    internal val version: VenueGameVersion,
) {
    /** 讀到的對局與版本。 */
    internal val versioned: VersionedGame get() = VersionedGame(game, version)
}
