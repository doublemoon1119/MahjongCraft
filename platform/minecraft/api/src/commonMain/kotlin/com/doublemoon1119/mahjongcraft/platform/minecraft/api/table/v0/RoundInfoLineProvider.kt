package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

import com.doublemoon1119.mahjongcraft.logic.table.TableState

/** 依目前規則狀態建立桌面局況顯示行。 */
fun interface RoundInfoLineProvider {
    /**
     * 依目前權威桌況建立局況顯示行。
     *
     * @param tableState 目前的權威桌況。
     * @return 依顯示順序排列的局況行。
     */
    fun buildLines(tableState: TableState): List<RoundInfoLine>

    /**
     * 依目前權威桌況建立桌面局況面板中央的文字行。沒有覆寫時與 [buildLines] 相同。
     *
     * - 桌面面板的空間比浮空面板小，文字太長時會縮小或捲動，所以適合提供較短的文字。
     * - [BuiltInRoundInfoLineKeys.WALL_REMAINING] 固定顯示在面板下方，只顯示張數。
     * - 其他行依順序每兩行為一頁，玩家右鍵面板切換。
     *
     * @param tableState 目前的權威桌況。
     * @return 依顯示順序排列的文字行。
     */
    fun buildTableLines(tableState: TableState): List<RoundInfoLine> = buildLines(tableState)

    /**
     * 這一局牌牆中最多會翻開幾張牌，例如日麻的寶牌指示牌最多五張。
     *
     * 滑鼠模式左上角列出牌牆中翻開的牌，還沒翻開的以牌背補到這個張數。沒有覆寫時為 0，只列出已經翻開的牌。
     *
     * - 結果會傳給看得到牌桌的所有玩家，只能依規則設定與公開的局況決定，不能依還沒公開的牌改變。
     * - 牌背最多補到 16 張。已經翻開的牌一律列出。
     *
     * @param tableState 目前的權威桌況。
     * @return 張數，包含已經翻開的牌。
     */
    fun maximumFaceUpWallTiles(tableState: TableState): Int = 0
}
