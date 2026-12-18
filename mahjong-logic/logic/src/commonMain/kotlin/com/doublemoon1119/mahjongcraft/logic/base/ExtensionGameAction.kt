package com.doublemoon1119.mahjongcraft.logic.base

import kotlin.uuid.Uuid

/** 規則模組可擴充的強型別遊戲動作。同一種動作的不同參數共用一個穩定 ID。 */
interface ExtensionGameAction {
    /** 供保存與跨模組識別使用的穩定 namespaced ID。保存登記及動作用語使用同一個 ID。 */
    val id: String

    /**
     * 這個動作用到的牌，依動作中的順序排列，例如用手上的牌換回別家副露裡的某張牌時，換出與換入的牌。
     *
     * - 同一種動作有好幾種做法時，各做法用到的牌不同，可以藉此區分。
     * - 預設為空，代表動作不直接用到特定的牌。
     */
    val involvedTileIds: List<Uuid> get() = emptyList()
}
