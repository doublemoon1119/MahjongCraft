package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command

import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證指令補全只列出符合已輸入文字的候選。 */
class MatchingSuggestionsTest {
    /** 只留下開頭相同的候選，不分大小寫。還沒輸入時全部列出。 */
    @Test
    fun `only candidates starting with the typed text are listed`() {
        assertEquals(listOf("Steve", "\"star two\"", "alex"), suggest("").sortedBy(CANDIDATES::indexOf))
        assertEquals(listOf("Steve"), suggest("st"))
        assertEquals(listOf("\"star two\""), suggest("\"S"))
        assertEquals(emptyList(), suggest("b"))
    }

    /** 需要引號的內容，不論輸入時有沒有加引號、用哪一種引號都能找到，選取後加上引號。 */
    @Test
    fun `quoted text matches with or without the opening quote`() {
        listOf("", "myext", "MYEXT:t", "\"myext:", "'myext").forEach { typed ->
            assertEquals(listOf("\"myext:tile\""), suggestText(typed), typed)
        }
        assertEquals(emptyList(), suggestText("tile"))
        assertEquals(emptyList(), suggestText("\"other"))
    }

    /** 說明會附在候選上。 */
    @Test
    fun `the tooltip is kept`() {
        val suggestion = SuggestionsBuilder("", 0).apply { suggestMatching("1m", Component.literal("one")) }.build().list.single()

        assertEquals("one", suggestion.tooltip.string)
    }

    /**
     * 列出輸入 [typed] 時的候選。
     *
     * @param typed 已經輸入的文字。
     * @return 候選文字。
     */
    private fun suggest(typed: String): List<String> = SuggestionsBuilder(typed, 0).apply { CANDIDATES.forEach { suggestMatching(it) } }.build().list.map { it.text }

    /**
     * 列出字串引數輸入 [typed] 時的候選。
     *
     * @param typed 已經輸入的文字。
     * @return 候選文字。
     */
    private fun suggestText(typed: String): List<String> = SuggestionsBuilder(typed, 0).apply { suggestMatchingText("myext:tile") }.build().list.map { it.text }

    private companion object {
        /** 受測的候選。 */
        val CANDIDATES = listOf("Steve", "\"star two\"", "alex")
    }
}
