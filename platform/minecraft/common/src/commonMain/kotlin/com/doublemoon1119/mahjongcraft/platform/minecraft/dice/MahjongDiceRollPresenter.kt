package com.doublemoon1119.mahjongcraft.platform.minecraft.dice

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/**
 * 將權威擲骰結果呈現於 Minecraft 世界的版本 adapter 邊界。
 *
 * 呼叫端提供點數、動畫 seed、投入側、序號、投擲識別碼與實體識別碼。entity、開始時間、舊骰替換及版本 API 均由實作處理。
 */
interface MahjongDiceRollPresenter {
    /**
     * 在指定桌面呈現兩顆或三顆正式骰子。
     *
     * @param presentation 擲骰者、位置與伺服器決定的骰子資料。
     * @return 呈現成功或失敗的結果。
     */
    fun present(presentation: MahjongDiceRollPresentation): MahjongDiceRollPresentationResult

    /**
     * 清除指定桌子目前的正式桌面骰子及聚合結果舞台。回傳實際移除的 entity 數量。
     *
     * @param tableId 桌子的穩定 UUID。
     * @param tableLocation 桌子 controller 的世界位置。
     * @return 實際移除的 entity 數量。
     */
    fun clear(tableId: Uuid, tableLocation: TableLocation): Int

    /**
     * 以識別碼移除桌子所在世界中已載入的骰子與結果舞台，不做範圍搜尋。沒有載入的實體不受影響。
     *
     * @param tableLocation 桌子 controller 的世界位置，決定在哪個世界移除。
     * @param entityIds 要移除的實體識別碼。
     * @return 實際移除的 entity 數量。
     */
    fun discard(tableLocation: TableLocation, entityIds: Collection<Uuid>): Int
}
