package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

/** 一次主題切換的結果。 */
enum class ThemeSwitchResult {
    /** 已換成選擇的主題，並寫入遊戲設定。 */
    APPLIED,

    /** 選擇的主題已經不存在或標記無效，沒有改變任何設定。 */
    UNAVAILABLE,

    /** 主題無法載入，已還原切換前的資源包。 */
    RESTORED,

    /** 主題與切換前的資源包都無法載入，遊戲已關閉玩家選取的全部資源包。 */
    RESTORE_FAILED,
}
