package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame

/** 條件式寫入範圍（見 [runWithExpectation]）比對權威對局的條件。 */
internal sealed interface GameExpectation {
    /**
     * 判斷讀到的權威對局是否仍符合條件。
     *
     * @param current 同一刻讀到的權威對局與版本。
     * @return 符合時為 true。
     */
    fun matches(current: VersionedGame): Boolean

    /**
     * 權威對局的值必須等於 [game]。對局改變後又改回同樣內容，或重新載入同樣的內容，都仍然符合。
     *
     * @property game 預期的權威對局。
     */
    data class SameGame(val game: Game) : GameExpectation {
        override fun matches(current: VersionedGame): Boolean = current.game == game
    }

    /**
     * 權威對局必須仍在等 [reading] 讀到的那一個決策：
     * - 同一個權威狀態來源、同一次載入、同一個場地。
     * - 對局仍在，而且是同一個場次。
     * - 決策修訂相同，見 [Game.decisionRevision]。
     *
     * 同一次載入期間場次不重用，同一場的決策修訂只增不減，因此決策依據改變後即使又改回同樣內容也不再符合。
     * 不影響決策依據的改變（例如立牌排列、計時、活動紀錄）不影響結果。
     *
     * @property reading 決策時的讀取點。
     */
    data class SameDecision(val reading: GameReading) : GameExpectation {
        override fun matches(current: VersionedGame): Boolean {
            val game = current.game ?: return false
            return current.version.isSameGenerationOf(reading.version) &&
                game.matchId == reading.game.matchId &&
                game.decisionRevision == reading.game.decisionRevision
        }
    }
}
