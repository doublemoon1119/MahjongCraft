package com.doublemoon1119.mahjongcraft.format.protocol.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證規則選擇輸入規格轉成網路資料再還原後不變。 */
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
}
