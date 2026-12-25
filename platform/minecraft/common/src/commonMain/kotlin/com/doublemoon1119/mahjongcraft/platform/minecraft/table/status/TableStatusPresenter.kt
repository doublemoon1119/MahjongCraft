package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/** 將桌面局況面板呈現於 Minecraft 世界的版本 adapter 邊界。每張桌子固定只有一個面板，找不到既有的才生成新的。 */
interface TableStatusPresenter {
    /**
     * 在指定桌面呈現目前的面板內容。找不到這一場的面板時建立一個。
     *
     * @param presentation 已由伺服器決定的面板資料。
     * @return 面板已更新為這份內容時為 true。桌子不存在或生成失敗時為 false。
     */
    fun present(presentation: TableStatusPresentation): Boolean

    /**
     * 清除這一場的面板。別場的面板留給它們自己的擁有者判斷移除。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的面板數量。
     */
    fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int
}
