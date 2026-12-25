package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import kotlin.uuid.Uuid

/** 桌面局況面板每個 tick 讀取的即時資料。只在伺服器主執行緒使用。 */
interface TableStatusSource {
    /**
     * 已提交的桌況是否仍輪到 [seat]，而且對局沒有因為全員離線而暫停。
     *
     * 面板的內容在動畫播完後才更新，胡牌與等待其他家反應時不一定會更新，所以輪到誰的提示要另外與已提交的桌況比對。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 面板所屬場次。
     * @param seat 面板上輪到的座位。
     * @return 仍輪到這一家時為 true。
     */
    fun isTurnOf(tableId: Uuid, matchId: Uuid, seat: Int): Boolean

    /**
     * 目前放在桌子中央的牌與規則物件。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 面板所屬場次。
     * @return 以牌或物件的穩定識別對應實體 UUID。同一個物件重新生成時識別不變。
     */
    fun centerEntities(tableId: Uuid, matchId: Uuid): Map<String, Uuid>
}
