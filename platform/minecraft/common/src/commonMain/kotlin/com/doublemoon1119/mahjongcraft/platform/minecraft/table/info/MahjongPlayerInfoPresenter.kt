package com.doublemoon1119.mahjongcraft.platform.minecraft.table.info

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/** Minecraft loader 實作的一桌一 entity 玩家資訊邊界。 */
interface MahjongPlayerInfoPresenter {
    /**
     * 建立或更新桌面的玩家公開資訊 entity。
     *
     * @param presentation 玩家資訊快照。
     * @param tableLocation 麻將桌 controller 位置。
     * @param tableFacing 麻將桌世界朝向。
     * @return entity 呈現結果。
     */
    fun present(
        presentation: MahjongPlayerInfoPresentation,
        tableLocation: TableLocation,
        tableFacing: MahjongTableFacing,
    ): MahjongPlayerInfoPresentationResult

    /**
     * 延長玩家公開資訊的隱藏期限。找不到 entity 時安全忽略。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 資訊所屬場次。只處理這一場的 entity。
     * @param tableLocation 麻將桌目前位置。
     * @param gameTime 隱藏期限的絕對遊戲時間。
     */
    fun hideUntil(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation, gameTime: Long)

    /**
     * 在玩家資訊上短暫顯示分數增減。已結束顯示的舊紀錄一併移除。找不到 entity 時安全忽略。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 資訊所屬場次。只處理這一場的 entity。
     * @param tableLocation 麻將桌目前位置。
     * @param changes 要加入顯示的增減。
     */
    fun showScoreChanges(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation, changes: List<MahjongPlayerScoreChange>)

    /**
     * 清除這一場的玩家公開資訊。
     *
     * 只移除擁有者是 [matchId] 的 entity；別場的 entity 留給它們自己的擁有者判斷移除。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int

    /**
     * 清除這張桌子的全部玩家公開資訊。
     *
     * 不分場次移除這張桌子的全部 entity。只在桌子本身確定被拆除或替換時使用。
     *
     * @param tableId 麻將桌 UUID。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int
}
