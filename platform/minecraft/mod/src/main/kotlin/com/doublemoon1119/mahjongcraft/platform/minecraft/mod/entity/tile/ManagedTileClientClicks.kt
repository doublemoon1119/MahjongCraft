package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

/**
 * 客戶端右鍵受牌局管理的牌、沒有被操作介面先處理時的去處。客戶端啟動時由操作介面設定，見 [MahjongTileEntity.interact]。
 *
 * 伺服器端不使用。
 */
object ManagedTileClientClicks {
    /** 送出點牌的處理。客戶端尚未設定時為 null，點擊不送出。 */
    @Volatile
    var handler: ((MahjongTileEntity) -> Unit)? = null
}
