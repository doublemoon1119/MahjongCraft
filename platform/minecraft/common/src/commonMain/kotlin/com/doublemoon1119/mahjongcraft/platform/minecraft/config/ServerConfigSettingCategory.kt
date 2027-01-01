package com.doublemoon1119.mahjongcraft.platform.minecraft.config

/**
 * 伺服器設定畫面的分類，依畫面上的順序排列。
 *
 * @property translationKey 分類名稱的翻譯鍵。
 */
enum class ServerConfigSettingCategory(val translationKey: String) {
    /** 開新房間、邀請與等待開局時的設定。 */
    ROOM(MinecraftServerConfigScreenKeys.CATEGORY_ROOM),

    /** 進行中對局的設定。 */
    MATCH(MinecraftServerConfigScreenKeys.CATEGORY_MATCH),

    /** 世界中麻將桌與麻將牌的設定。 */
    TABLE(MinecraftServerConfigScreenKeys.CATEGORY_TABLE),

    /** 牌譜的記錄、查詢與保留設定。 */
    HISTORY(MinecraftServerConfigScreenKeys.CATEGORY_HISTORY),

    /** 對局數據的記錄、查詢與分享設定。 */
    STATISTICS(MinecraftServerConfigScreenKeys.CATEGORY_STATISTICS),
}
