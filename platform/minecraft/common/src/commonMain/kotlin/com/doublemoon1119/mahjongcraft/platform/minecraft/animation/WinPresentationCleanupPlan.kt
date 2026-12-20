package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import kotlin.jvm.JvmName
import kotlin.uuid.Uuid

/**
 * 中途胡牌演出結束後，各張真實牌該收到什麼收尾動畫的純規劃結果。
 *
 * 轉姿態與恢復可見分開記錄，避免把公開副露蓋成牌背，或漏掉演出期間暫時隱藏的牌。
 * 攤牌時翻開的暗槓（規則不公開暗槓時）一律蓋回牌背，回到這一局繼續時的擺法。
 *
 * @property settleTilePoses 要原地轉成指定姿態的牌，例如贏家立牌依規則蓋起來、立回來或維持攤開。
 * @property restoreVisibleTileIds 要恢復可見的牌。
 */
data class WinPresentationCleanupPlan(
    val settleTilePoses: Map<Uuid, TilePose>,
    val restoreVisibleTileIds: Set<Uuid>,
) {
    /** 要蓋成牌背的牌。 */
    val concealTileIds: Set<Uuid> get() = settleTilePoses.filterValues { it == TilePose.FACE_DOWN }.keys

    /** 這次收尾總共會被排入動畫的牌，供呼叫端一次建立「不阻塞全桌」豁免。 */
    val animatedTileIds: Set<Uuid> get() = settleTilePoses.keys + restoreVisibleTileIds

    companion object {
        /**
         * 規劃收尾動畫，贏家的立牌都蓋成牌背。
         *
         * @param winnerHands 本次胡牌的贏家手牌。
         * @param showcaseHiddenTileIds 役滿 showcase **實際**交接給舞台代理、因而被設成隱形的真實牌。
         * 沒播 showcase 時傳空集合。恢復可見刻意只針對這一組，不拿手牌全集去猜。
         * @param flippedClosedKanTileIds 攤牌時翻開的暗槓牌。沒有翻開時傳空集合。
         * @return 收尾規劃。
         */
        fun of(
            winnerHands: Collection<Hand>,
            showcaseHiddenTileIds: Set<Uuid>,
            flippedClosedKanTileIds: Set<Uuid>,
        ): WinPresentationCleanupPlan = of(winnerHands.map { it to TilePose.FACE_DOWN }, showcaseHiddenTileIds, flippedClosedKanTileIds)

        /**
         * 規劃收尾動畫，每位贏家的立牌轉成各自的姿態。
         *
         * @param winnerHandPoses 本次胡牌的贏家手牌與演出之後立牌的姿態。
         * @param showcaseHiddenTileIds 役滿 showcase **實際**交接給舞台代理、因而被設成隱形的真實牌。
         * 沒播 showcase 時傳空集合。恢復可見刻意只針對這一組，不拿手牌全集去猜。
         * @param flippedClosedKanTileIds 攤牌時翻開的暗槓牌。沒有翻開時傳空集合。
         * @return 轉姿態的範圍取贏家的 [Hand.standingTiles] 與翻開的暗槓牌，不含其他副露。恢復可見的範圍沿用指定的隱藏牌集合。
         */
        @JvmName("ofPoses")
        fun of(
            winnerHandPoses: List<Pair<Hand, TilePose>>,
            showcaseHiddenTileIds: Set<Uuid>,
            flippedClosedKanTileIds: Set<Uuid>,
        ): WinPresentationCleanupPlan = WinPresentationCleanupPlan(
            settleTilePoses = winnerHandPoses.flatMap { (hand, pose) -> hand.standingTiles.map { it.id to pose } }.toMap() +
                flippedClosedKanTileIds.associateWith { TilePose.FACE_DOWN },
            restoreVisibleTileIds = showcaseHiddenTileIds,
        )
    }
}
