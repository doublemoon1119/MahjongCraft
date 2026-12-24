package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces

/**
 * 計算手牌在牌型上聽幾種牌，用來判斷邊張、坎張與單釣將。
 *
 * 自己已經用完四張的牌仍算一種，因此不能用限制每種四張的一般拆牌函式。
 */
internal object GuobiaoWaitCounter {
    /**
     * 計算聽牌的種類數。
     *
     * 只檢查四副牌加雀頭、組合龍與七對。十三么與不靠的牌型不計邊張、坎張與單釣將，不需要計算。
     *
     * @param standingTiles 不含和牌張與副露的手牌。
     * @param exposedGroupCount 已宣告的副露數，包含暗槓。
     * @return 加入後可以完成牌型的牌面種類數。
     */
    fun count(standingTiles: List<Tile>, exposedGroupCount: Int): Int {
        val counts = IntArray(GuobiaoTileFaces.ALL.size)
        standingTiles.forEach { counts[GuobiaoTileFaces.indexOf(it)]++ }
        return counts.indices.count { index ->
            counts[index]++
            val isComplete = isComplete(counts, exposedGroupCount)
            counts[index]--
            isComplete
        }
    }

    /**
     * 判斷一組牌是否為完整牌型。
     *
     * @param counts 各牌面的張數。
     * @param exposedGroupCount 已宣告的副露數。
     * @return 牌型完整時為 true。
     */
    private fun isComplete(counts: IntArray, exposedGroupCount: Int): Boolean {
        if (exposedGroupCount == 0 && counts.all { it % 2 == 0 }) return true
        if (hasPairAndGroups(counts)) return true
        if (exposedGroupCount > 1) return false
        return GuobiaoTileFaces.KNITTED_STRAIGHTS.any { straight ->
            val rest = counts.copyOf()
            straight.forEach { rest[GuobiaoTileFaces.indexOf(it)]-- }
            rest.none { it < 0 } && hasPairAndGroups(rest)
        }
    }

    /**
     * 判斷牌能否正好拆成一組雀頭與若干副順子、刻子。
     *
     * @param counts 各牌面的張數。
     * @return 能拆完時為 true。
     */
    private fun hasPairAndGroups(counts: IntArray): Boolean = counts.indices.any { index ->
        counts[index] >= 2 && hasOnlyGroups(counts.copyOf().also { it[index] -= 2 })
    }

    /**
     * 判斷牌能否正好拆成若干副順子與刻子。
     *
     * @param counts 各牌面的張數。
     * @return 能拆完或沒有牌時為 true。
     */
    private fun hasOnlyGroups(counts: IntArray): Boolean {
        val index = counts.indexOfFirst { it > 0 }
        if (index == -1) return true
        if (counts[index] >= 3 && hasOnlyGroups(counts.copyOf().also { it[index] -= 3 })) return true
        val face = GuobiaoTileFaces.ALL[index]
        if (face !is Tile.Numeric || face.value > 7 || counts[index + 1] == 0 || counts[index + 2] == 0) return false
        val rest = counts.copyOf()
        for (offset in 0..2) rest[index + offset]--
        return hasOnlyGroups(rest)
    }
}
