package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 判斷一個存檔的執行環境是否仍發布中而且就緒。
 *
 * 用途：
 * - 提交會改變狀態的結果之前重驗，例如設定重載在權威 store 鎖內的提交點。
 * - 送出延後的回覆之前重驗，例如指令與封包的結果。
 */
@MahjongCraftInternalApi
fun interface WorldOpenCheck {
    /** @return 原本的執行環境仍發布中而且就緒時為 `true`。 */
    fun isOpen(): Boolean
}
