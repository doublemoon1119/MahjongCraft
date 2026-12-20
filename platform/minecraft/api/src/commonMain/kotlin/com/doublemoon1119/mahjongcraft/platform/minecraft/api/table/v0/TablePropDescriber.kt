package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 描述一種規則此刻在桌上要擺哪些物件。
 *
 * 只描述、不生成：實際的 entity 由平台的通用執行器依描述建立、保留或移除。每次呼叫都回傳完整清單，
 * 沒列出的物件會被移除。
 */
fun interface TablePropDescriber {
    /**
     * 依目前的權威桌況描述桌上應有的物件。
     *
     * @param tableState 目前的權威桌況。
     * @param tileFaces 查詢桌況中牌張的公開牌面，用來展示牌張副本。
     * @return 桌上應有的全部物件。沒有任何物件時為空清單。
     */
    fun describe(tableState: TableState, tileFaces: TablePropTileFaces): List<TablePropPlacement>
}
