package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import kotlin.test.Test
import kotlin.test.assertEquals

class RuleSelectorCandidatesTest {
    /** 只列伺服器開放、客戶端認得的規則，依伺服器的順序。 */
    @Test
    fun `only open rules known to the client are listed`() {
        assertEquals(
            expected = listOf(TAIWAN),
            actual = RuleSelectorCandidates.of(known = listOf(RIICHI, TAIWAN), open = listOf(TAIWAN, "example:server_only"), current = TAIWAN),
        )
    }

    /** 房間目前的規則被關掉時仍列在最後，讓玩家看得到。 */
    @Test
    fun `the current rule stays listed after it is closed`() {
        assertEquals(listOf(TAIWAN, RIICHI), RuleSelectorCandidates.of(known = listOf(RIICHI, TAIWAN), open = listOf(TAIWAN), current = RIICHI))
    }

    /** 還沒收到開放清單時列出客戶端所有的規則。 */
    @Test
    fun `every known rule is listed before the server sends the open list`() {
        assertEquals(listOf(RIICHI, TAIWAN), RuleSelectorCandidates.of(known = listOf(RIICHI, TAIWAN), open = null, current = RIICHI))
    }

    private companion object {
        /** 日麻。 */
        const val RIICHI = "mahjongcraft:riichi"

        /** 台麻。 */
        const val TAIWAN = "mahjongcraft:taiwan"
    }
}
