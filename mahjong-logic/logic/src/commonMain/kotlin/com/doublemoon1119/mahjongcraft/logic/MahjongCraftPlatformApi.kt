package com.doublemoon1119.mahjongcraft.logic

/**
 * 給承載平台（例如 Minecraft 模組）使用的平台 API。
 *
 * - 平台用它組裝 MahjongCraft 的核心：傳輸與存檔格式的編碼、擴充失敗的處理、房間與牌譜記錄的合約等。
 * - 第三方擴充不應使用；擴充需要的東西在各模組的 `api` 套件與受保護的牌局資料套件中。
 * - 0.x 期間可以隨時改變，不列入相容承諾，也不列入 ABI 檢查。
 *
 * 標上的宣告放在各模組的 `platform` 子套件。MahjongCraft 自己的模組由建置設定整個模組同意使用；其他程式需要明確同意。
 */
@RequiresOptIn(
    message = "Platform API for hosts that assemble MahjongCraft; extensions should use the extension API instead.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.TYPEALIAS,
    AnnotationTarget.CONSTRUCTOR,
)
annotation class MahjongCraftPlatformApi
