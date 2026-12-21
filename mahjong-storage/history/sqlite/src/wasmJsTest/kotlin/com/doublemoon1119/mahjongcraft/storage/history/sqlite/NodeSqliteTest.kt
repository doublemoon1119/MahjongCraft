package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 Node 版本的判斷。 */
class NodeSqliteTest {
    /** 22 版從 22.16 起可以使用，23 版都不行，24 版起都可以；讀不懂的版本視為不支援。 */
    @Test
    fun `supported node versions`() {
        val expected = mapOf(
            "20.19.0" to false,
            "22.15.1" to false,
            "22.16.0" to true,
            "22.21.3" to true,
            "23.11.0" to false,
            "24.0.0" to true,
            "26.2.0" to true,
            "" to false,
            "next" to false,
        )

        assertEquals(expected, expected.mapValues { (version, _) -> isSupportedNodeVersion(version) })
    }
}
