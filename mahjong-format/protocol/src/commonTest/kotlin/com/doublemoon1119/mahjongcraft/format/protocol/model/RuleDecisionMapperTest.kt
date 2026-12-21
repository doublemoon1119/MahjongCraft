package com.doublemoon1119.mahjongcraft.format.protocol.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證規則選擇的輸入規格、提交與快照轉成網路資料再還原後不變。 */
class RuleDecisionMapperTest {
    /** 選牌的組別限制隨網路資料一起送出並還原。 */
    @Test
    fun `tile selection groups survive the round trip`() {
        val first = Uuid.random()
        val second = Uuid.random()
        val spec = RuleDecisionInputSpec.TileSelection(
            eligibleTileIds = setOf(first, second),
            minCount = 1,
            maxCount = 2,
            groupByTileId = mapOf(first to "m", second to "p"),
        )

        assertEquals(spec, spec.toDto().toDomain())
    }

    /** 確認，以及帶有預覽牌與放棄選項的單選。 */
    @Test
    fun `confirmation and single choice survive the round trip`() {
        val specs = listOf(RuleDecisionInputSpec.Confirmation, CHOICE, RuleDecisionInputSpec.SingleChoice(listOf("example:only")))

        assertEquals(specs, specs.map { it.toDto().toDomain() })
    }

    /** 玩家提交的確認、選項與牌張。 */
    @Test
    fun `every submission survives the round trip`() {
        val submissions = listOf(
            RuleDecisionSubmission.Confirmed,
            RuleDecisionSubmission.Choice("example:first"),
            RuleDecisionSubmission.Tiles(setOf(Uuid.random(), Uuid.random())),
        )

        assertEquals(submissions, submissions.map { it.toDto().toDomain() })
    }

    /** 快照中自己的輸入規格與提交有無都能還原。 */
    @Test
    fun `a snapshot keeps its own input and submission or their absence`() {
        val snapshots = listOf(
            RuleDecisionSnapshot("example:step", 0, null, null),
            RuleDecisionSnapshot("example:step", 1, CHOICE, null),
            RuleDecisionSnapshot("example:step", 2, CHOICE, RuleDecisionSubmission.Choice("example:pass")),
        )

        assertEquals(snapshots, snapshots.map { it.toDto().toDomain() })
    }

    private companion object {
        /** 帶有預覽牌與放棄選項的單選。 */
        val CHOICE = RuleDecisionInputSpec.SingleChoice(
            optionIds = listOf("example:first", "example:pass"),
            previewTileIdsByOptionId = mapOf("example:first" to listOf(Uuid.random())),
            passOptionId = "example:pass",
        )
    }
}
