package com.doublemoon1119.mahjongcraft.rules.riichi.logic.config

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/**
 * 立直麻將和局原因。
 */
sealed class RiichiExhaustiveDrawReason : ExhaustiveDrawReason {

    /**
     * 一般流局：牌山摸盡且無人和牌。
     */
    data object Normal : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/normal")
    }

    /**
     * 九種九牌：玩家在第一巡摸牌後，手牌中有 9 種以上不同的么九牌（1、9 數牌與字牌）。
     */
    data object KyuushuKyuuhai : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/kyuushu_kyuuhai")

        /** 預覽手牌中觸發九種九牌資格的全部么九牌。 */
        override fun previewTiles(hand: Hand): List<Tile> = hand.tiles.map { it.tile }.filter { it.isTerminal || it.isHonor }
    }

    /**
     * 四風連打：第一巡中，四名玩家連續打出同一種風牌（東、南、西、北）。
     */
    data object SuufonRenda : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/suufon_renda")
    }

    /**
     * 四槓散了：全場玩家合計槓了 4 次，明槓、暗槓、加槓都算。
     *
     * 4 個槓都由同一個人槓出時不流局，因為該玩家可能正在做四槓子役滿。
     */
    data object SuukanNagare : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/suukan_nagare")
    }

    /**
     * 四家立直：四位玩家全部宣告立直。
     */
    data object SuuchaRiichi : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/suucha_riichi")
    }

    /**
     * 三家和了（トリロン）：同一張牌有三家宣告榮和，且 [MultiRonPolicy.tripleRonResolution] 設定為流局
     * （[RonResolution.ABORTIVE_DRAW]）。
     *
     * 這張牌可以是一般捨牌，也可以是被搶槓或搶移出手牌的牌（[PendingRobbingReaction]）。
     * 結果為本局流局、不結算點數，莊家去留由規則的局間轉換決定。
     */
    data object SanchaHou : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/sancha_hou")
    }

    /**
     * 雙響流局：同一張牌有兩家宣告榮和，且 [MultiRonPolicy.doubleRonResolution] 設定為流局
     * （[RonResolution.ABORTIVE_DRAW]）。牌的來源與結果同 [SanchaHou]。
     */
    data object DoubleRonAbort : RiichiExhaustiveDrawReason() {
        override val id: String = MahjongCraftMetadata.id("riichi/exhaustive_draw/double_ron_abort")
    }

    companion object {
        /**
         * 取得多家宣告榮和而流局時的原因。
         *
         * @param declaredPlayerCount 宣告榮和的人數，至少 2。
         * @return 三家以上為 [SanchaHou]，兩家為 [DoubleRonAbort]。
         */
        fun forMultiRonAbort(declaredPlayerCount: Int): RiichiExhaustiveDrawReason {
            require(declaredPlayerCount >= 2) { "A multi-ron abort needs at least two declarations" }
            return if (declaredPlayerCount >= 3) SanchaHou else DoubleRonAbort
        }
    }
}
