package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleDecisionDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange

/** 將規則選擇選項的完整 ID 映射到 Minecraft translation key。擴充只透過 [RuleDecisionDisplayNameRegistrar] 登記。 */
interface RuleDecisionDisplayNameRegistry : RuleDecisionDisplayNameRegistrar {

    /**
     * 查詢本地化名稱。未知 ID 回傳 null，呼叫端應顯示完整 ID。
     *
     * @param id 要查詢的 step 或 option 完整 ID。
     * @return 登記的翻譯鍵，或未知 ID 時的 null。
     */
    fun find(id: String): String?

    /**
     * 查詢選項卡片上方展示的牌面範圍。
     *
     * @param id 選項完整 ID。
     * @return 登記的牌面範圍。未登記或沒有指定時為 null。
     */
    fun findPreviewTileRange(id: String): TileFaceRange?

    /**
     * 查詢步驟說明的翻譯鍵。
     *
     * @param id 步驟完整 ID。
     * @return 登記的說明翻譯鍵。未登記或沒有說明時為 null。
     */
    fun findDescription(id: String): String?

    /**
     * 查詢牌譜中步驟自動完成那一筆的完整文字。
     *
     * @param id 步驟完整 ID。
     * @return 登記的翻譯鍵。未登記或沒有指定時為 null，呼叫端使用預設的「（步驟名稱）完成」。
     */
    fun findHistoryCompleted(id: String): String?

    /** 凍結 registry，禁止 runtime 再改變顯示名稱集合。 */
    fun freeze()
}
