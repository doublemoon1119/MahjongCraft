package com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring

/**
 * 非役滿和牌的滿貫以上級距。
 *
 * @property basicPoint 這個級距固定的基本點。
 * @property minimumHan 達到這個級距的最低翻數。滿貫也可以由較低的翻數配合符數達到。
 */
enum class RiichiHandLimit(val basicPoint: Int, val minimumHan: Int) {
    /** 滿貫。 */
    MANGAN(basicPoint = 2000, minimumHan = 5),

    /** 跳滿。 */
    HANEMAN(basicPoint = 3000, minimumHan = 6),

    /** 倍滿。 */
    BAIMAN(basicPoint = 4000, minimumHan = 8),

    /** 三倍滿。 */
    SANBAIMAN(basicPoint = 6000, minimumHan = 11),

    /** 累計役滿。 */
    COUNTED_YAKUMAN(basicPoint = 8000, minimumHan = 13),
    ;

    companion object {
        /**
         * 判斷翻數與符數達到的級距。
         *
         * @param han 總翻數。
         * @param fu 總符數。
         * @return 達到的最高級距。不到滿貫時為 null。
         */
        fun of(han: Int, fu: Int): RiichiHandLimit? = entries.lastOrNull { han >= it.minimumHan } ?: MANGAN.takeIf { uncappedBasicPoint(han, fu) >= it.basicPoint }

        /**
         * 以公式計算不到滿貫時的基本點：符數 × 2^(翻數 + 2)。
         *
         * @param han 總翻數。
         * @param fu 總符數。
         * @return 沒有封頂的基本點。
         */
        internal fun uncappedBasicPoint(han: Int, fu: Int): Int = fu shl (han + 2)
    }
}
