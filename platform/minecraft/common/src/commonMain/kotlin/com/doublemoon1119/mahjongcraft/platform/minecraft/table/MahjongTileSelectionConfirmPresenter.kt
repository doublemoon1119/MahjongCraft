package com.doublemoon1119.mahjongcraft.platform.minecraft.table

import kotlin.uuid.Uuid

/**
 * 將多選選牌確認面板呈現於 Minecraft 世界的版本 adapter 邊界。
 *
 * 每位正在多選選牌的玩家最多同時存在一個確認面板，找不到既有的才生成新的，比照
 * [MahjongRoundInfoPresenter] 的「找到、更新」慣例。
 */
interface MahjongTileSelectionConfirmPresenter {
    /**
     * 在指定桌面、指定玩家座位上方呈現確認面板。找不到既有 entity 時建立一個。
     *
     * @param presentation 已由伺服器決定的選牌確認面板資料。
     * @return 確認面板呈現結果。
     */
    fun present(presentation: MahjongTileSelectionConfirmPresentation): MahjongTileSelectionConfirmPresentationResult

    /**
     * 清除指定玩家的確認面板（選牌送出或情境失效時使用）。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 面板所屬場次。只清這一場的面板。
     * @param tableLocation 麻將桌位置。
     * @param holderId 確認面板持有者的玩家 UUID。
     * @return 實際移除的 entity 數量。
     */
    fun clearForPlayer(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation, holderId: Uuid): Int

    /**
     * 清除這一場（任何持有者）的確認面板。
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
     * 清除這張桌子（任何持有者、任何場次）的確認面板。
     *
     * 不分場次移除這張桌子的全部 entity。只在桌子本身確定被拆除或替換時使用。
     *
     * @param tableId 麻將桌 UUID。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int
}
