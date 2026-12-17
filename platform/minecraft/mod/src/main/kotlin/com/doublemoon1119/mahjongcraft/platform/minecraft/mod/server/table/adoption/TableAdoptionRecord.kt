package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import kotlin.uuid.Uuid

/**
 * 存檔時一張桌子的桌面紀錄：讀檔後桌子回到同一個位置與朝向、桌上的實體與對局一致時，接手存檔中的實體而不重建。
 *
 * 只在存檔當下這張桌子可用而且已安定時寫入，見 [TableAdoptionCapture]。
 *
 * @property entry 存檔時的位置項目，包含 revision。
 * @property facing 存檔時桌子的朝向。桌子在原地轉向後擺放方向不同，不接手。
 * @property stamp 存檔時場地的重建標記，見 [com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations.stamp]。
 * @property cohort 存檔時桌子搜尋範圍內、帶 [stamp] 的受管理實體 UUID。接手時這些實體都要在，範圍內其他帶舊標記的實體照舊移除。
 * @property presented 存檔時場地的對局最後呈現到桌上的內容。場地沒有對局時為 null。
 */
data class TableAdoptionRecord(
    val entry: TableLocationEntry,
    val facing: MahjongTableFacing,
    val stamp: String,
    val cohort: Set<Uuid>,
    val presented: PresentedTableRecord?,
)
