package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import kotlin.uuid.Uuid

/** [ManagedEntityOwnership] 判斷擁有者時讀取的一個存檔的狀態。 */
interface ManagedEntityWorld {
    /** 已發布的權威狀態。麻將資料無法讀取時為 null。 */
    val publishedState: AuthoritativeStateSnapshot?

    /**
     * @param tableId 場地。
     * @return 場地讀檔後還沒判斷能否接手存檔中的桌面時為 true。
     */
    fun awaitsAdoption(tableId: Uuid): Boolean
}
