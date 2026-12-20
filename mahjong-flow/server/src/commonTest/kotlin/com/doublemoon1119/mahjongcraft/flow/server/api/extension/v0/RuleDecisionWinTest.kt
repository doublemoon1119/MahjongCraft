package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** [RuleDecisionWin] 的展示理由檢查。 */
class RuleDecisionWinTest {
    /** 贏家。 */
    private val winnerId = Uuid.random()

    /**
     * 建立只帶指定展示理由的規則判定和牌。
     *
     * @param cueIds 贏家的展示理由。
     * @return 規則判定和牌。
     */
    private fun win(cueIds: List<String>) = RuleDecisionWin(
        outcome = RuleDecisionWinOutcome(
            outcomeId = "test:outcome",
            winnerPlayerIds = setOf(winnerId),
            responsiblePlayerIds = emptySet(),
            winningTileId = Uuid.random(),
            revealsWinnerHands = true,
        ),
        scoreDeltas = emptyMap(),
        extensionDetail = null,
        celebrationCueIds = mapOf(winnerId to cueIds),
    )

    /** 合格的展示理由原樣保留，即使沒有對應的展示。 */
    @Test
    fun `keeps well formed cue ids`() {
        assertEquals(listOf("test:cue"), win(listOf("test:cue")).celebrationCueIds.getValue(winnerId))
    }

    /** 格式錯誤或重複的展示理由是規則寫錯，建立時就拒絕。 */
    @Test
    fun `rejects malformed or repeated cue ids`() {
        assertFailsWith<IllegalArgumentException> { win(listOf("seven_flowers")) }
        assertFailsWith<IllegalArgumentException> { win(listOf(" ")) }
        assertFailsWith<IllegalArgumentException> { win(listOf("test:cue", "test:cue")) }
    }
}
