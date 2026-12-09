package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

/** 受管理實體的擁有者判斷結果，見 [ManagedEntityOwnership]。 */
enum class ManagedOwnership {
    /** 擁有者是場地目前的場次（或目前的等待室），實體保留。 */
    CURRENT,

    /** 擁有者已不是場地目前的場次（或等待室已不存在），實體應移除。 */
    GONE,

    /** 權威資料目前無法判斷（執行環境未就緒或資料無法讀取）。實體保留，但不開始新的互動與演出。 */
    UNKNOWN,
}
