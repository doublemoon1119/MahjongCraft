package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 一般入口與事件監聽器的種類，決定存檔在哪些 [WorldAdmission] 階段收到它。
 *
 * - [COLLECT]：載入類事件，只記錄、不改權威狀態、不發送結果。早期與就緒時收到。
 * - [BUSINESS]：玩家請求、會改權威狀態或發送結果的處理、呈現更新。只在就緒時收到。
 * - [CLEANUP]：只釋放或收斂記憶體內資源，不起新的交易、不發送結果。就緒與停止時收到。
 */
@MahjongCraftInternalApi
enum class WorldEntryKind {
    /** 載入類事件的記錄。 */
    COLLECT,

    /** 玩家請求與會改變狀態或發送結果的處理。 */
    BUSINESS,

    /** 只釋放記憶體內資源的處理。 */
    CLEANUP,
}
