package com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0

/**
 * HUD 預覽情境中的一張動作卡。
 *
 * @property actionId 動作識別碼。卡片名稱取自情境規則為這個動作登記的用語。
 * @property previewTileAssetKeys 卡片上顯示的牌面素材鍵，由左至右。
 * @property claimedTileIndex 被鳴取的牌在 [previewTileAssetKeys] 中的索引。沒有鳴取牌時為 null。
 */
data class HudPreviewAction(
    val actionId: String,
    val previewTileAssetKeys: List<String>,
    val claimedTileIndex: Int? = null,
) {
    init {
        require(actionId.isNotBlank()) { "Preview action ID must not be blank" }
        require(claimedTileIndex == null || claimedTileIndex in previewTileAssetKeys.indices) {
            "Claimed tile index $claimedTileIndex is outside the preview tiles of $actionId"
        }
    }
}
