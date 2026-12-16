package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlin.uuid.Uuid

/**
 * 在 [GameRepository.withExpectedGame] 範圍內對同一局做了第二次權威寫入。
 *
 * 第一次寫入可能已經提交，因此不能重試，也不代表已回滾。
 *
 * @param gameId 被寫入兩次的遊戲。
 * @property basis 違反時第一次寫入留下的對局與版本，作為中止依據：
 *   - 第一次寫入改變了對局時，為那筆交易的後像。對局被移除時後像沒有對局。
 *   - 第一次寫入正常完成但沒有改變對局時，為那筆交易讀到的對局與版本。
 *   - 第一次寫入通過檢查後沒有正常完成（例如規則或儲存失敗）時為 null，這次違反沒有中止依據。
 */
class ExpectedGameWrittenTwiceException internal constructor(
    gameId: Uuid,
    internal val basis: VersionedGame?,
) : IllegalStateException("Game $gameId was written more than once under an expected game") {
    /**
     * 沒有中止依據的違反。
     *
     * @param gameId 被寫入兩次的遊戲。
     */
    constructor(gameId: Uuid) : this(gameId, basis = null)
}
