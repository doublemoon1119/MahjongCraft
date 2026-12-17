package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SelectableRulesTest {
    /** 沒有設定時所有可選的規則都開放。 */
    @Test
    fun `an empty list opens every selectable rule`() {
        val rules = SelectableRules.resolve(configured = emptyList(), selectable = listOf(RIICHI, TAIWAN))

        assertEquals(listOf(RIICHI, TAIWAN), rules.openRuleModuleIds)
        assertEquals(emptyList(), rules.ignoredRuleModuleIds)
    }

    /** 有設定時只開放列出的規則，依設定的順序，重複的 ID 只算一次。 */
    @Test
    fun `listed rules open in the configured order`() {
        val rules = SelectableRules.resolve(configured = listOf(TAIWAN, TAIWAN, RIICHI), selectable = listOf(RIICHI, TAIWAN, THREE_PLAYER))

        assertEquals(listOf(TAIWAN, RIICHI), rules.openRuleModuleIds)
        assertTrue(rules.isOpen(TAIWAN))
        assertFalse(rules.isOpen(THREE_PLAYER))
    }

    /** 不認識或不可選的 ID 被忽略並回報，其他列出的規則照常開放。 */
    @Test
    fun `unknown ids are ignored and reported`() {
        val rules = SelectableRules.resolve(configured = listOf("example:missing", TAIWAN), selectable = listOf(RIICHI, TAIWAN))

        assertEquals(listOf(TAIWAN), rules.openRuleModuleIds)
        assertEquals(listOf("example:missing"), rules.ignoredRuleModuleIds)
    }

    /** 列出的規則全都不認識時視同沒有設定，伺服器仍能開房。 */
    @Test
    fun `a list without known rules opens every rule`() {
        val rules = SelectableRules.resolve(configured = listOf("example:missing"), selectable = listOf(RIICHI, TAIWAN))

        assertEquals(listOf(RIICHI, TAIWAN), rules.openRuleModuleIds)
        assertEquals(listOf("example:missing"), rules.ignoredRuleModuleIds)
    }

    private companion object {
        /** 日麻。 */
        const val RIICHI = "mahjongcraft:riichi"

        /** 台麻。 */
        const val TAIWAN = "mahjongcraft:taiwan"

        /** 三麻。 */
        const val THREE_PLAYER = "mahjongcraft:three_player_riichi"
    }
}
