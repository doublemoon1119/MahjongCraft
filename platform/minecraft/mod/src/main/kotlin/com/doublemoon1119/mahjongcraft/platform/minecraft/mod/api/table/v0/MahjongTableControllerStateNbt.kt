package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.readTableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.writeTableState
import net.minecraft.nbt.CompoundTag

/**
 * 從方塊實體 NBT 還原麻將桌狀態。方塊實體在自己讀取存檔資料的方法中呼叫。
 *
 * - 沒有 MahjongCraft 桌子資料時（例如剛放下的桌子）保留目前的桌子 ID，清除呈現時間軸。
 * - 舊版資料先升級到目前版本再讀取。
 * - 資料存在但讀不懂時（桌子 ID 缺失或無效、較新的版本、升級步驟不完整），原始內容原樣保留並在存檔時寫回，
 *   桌子記為讀不懂，見 [MahjongTableControllerState.isUnreadable]。
 * - 呈現時間軸與呈現場次缺失或無效時當成沒有。
 *
 * @param nbt 方塊實體讀檔時取得的 NBT。
 */
fun MahjongTableControllerState.readNbt(nbt: CompoundTag) {
    readTableState(nbt)
}

/**
 * 把麻將桌狀態寫入方塊實體 NBT 的 MahjongCraft 子區塊。欄位名稱與格式由 MahjongCraft 決定。方塊實體在自己寫入存檔資料的方法中呼叫。
 *
 * 讀檔時讀不懂的桌子寫回當時讀到的原始內容。
 *
 * @param nbt 方塊實體存檔時接收欄位的 NBT。
 */
fun MahjongTableControllerState.writeNbt(nbt: CompoundTag) {
    writeTableState(nbt)
}
