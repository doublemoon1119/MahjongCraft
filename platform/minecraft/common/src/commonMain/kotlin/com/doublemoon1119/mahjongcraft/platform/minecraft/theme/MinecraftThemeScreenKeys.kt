package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

/** 主題畫面的翻譯鍵。 */
object MinecraftThemeScreenKeys {
    /** 設定畫面中開啟主題畫面的按鈕。 */
    const val OPEN: String = "mahjongcraft.theme.screen.open"

    /** 開啟主題畫面的說明。 */
    const val OPEN_DESCRIPTION: String = "mahjongcraft.theme.screen.open.description"

    /** 畫面標題。 */
    const val TITLE: String = "mahjongcraft.theme.screen.title"

    /** 換到上一個主題。 */
    const val PREVIOUS: String = "mahjongcraft.theme.screen.previous"

    /** 換到下一個主題。 */
    const val NEXT: String = "mahjongcraft.theme.screen.next"

    /** 不使用主題的選項。 */
    const val DEFAULT: String = "mahjongcraft.theme.screen.default"

    /** 套用後會重新載入資源包時的提醒。 */
    const val RELOAD_WARNING: String = "mahjongcraft.theme.screen.reload_warning"

    /** 所選主題就是目前的外觀。 */
    const val IN_USE: String = "mahjongcraft.theme.screen.in_use"

    /** 所選主題還沒套用，以及套用時會重新載入資源包。 */
    const val NOT_APPLIED: String = "mahjongcraft.theme.screen.not_applied"

    /** 主題的圖片被其他資源包蓋住，參數為資源包名稱。 */
    const val COVERED: String = "mahjongcraft.theme.screen.covered"

    /** 開啟遊戲的資源包頁面。 */
    const val OPEN_RESOURCE_PACKS: String = "mahjongcraft.theme.screen.open_resource_packs"

    /** 搭配其他資源包的方式，顯示在開啟資源包頁面按鈕的提示框。 */
    const val OPEN_RESOURCE_PACKS_DESCRIPTION: String = "mahjongcraft.theme.screen.open_resource_packs.description"

    /** 預覽框的上一頁。 */
    const val PREVIOUS_PAGE: String = "mahjongcraft.theme.screen.preview.previous"

    /** 預覽框的下一頁。 */
    const val NEXT_PAGE: String = "mahjongcraft.theme.screen.preview.next"

    /** 預覽介面的頁籤。 */
    const val PREVIEW_INTERFACE: String = "mahjongcraft.theme.screen.preview.interface"

    /** 主題沒有更換目前預覽的介面。 */
    const val PREVIEW_INTERFACE_UNCHANGED: String = "mahjongcraft.theme.screen.preview.interface.unchanged"

    /** 預覽選單與按鈕的一頁。 */
    const val PREVIEW_MENUS: String = "mahjongcraft.theme.screen.preview.interface.menus"

    /** 預覽對局中提示的一頁。 */
    const val PREVIEW_HUD: String = "mahjongcraft.theme.screen.preview.interface.hud"

    /** 預覽滑鼠模式的一頁。 */
    const val PREVIEW_MOUSE_MODE: String = "mahjongcraft.theme.screen.preview.interface.mouse_mode"

    /** 預覽分類：方塊。 */
    const val PREVIEW_BLOCKS: String = "mahjongcraft.theme.screen.preview.blocks"

    /** 說明主題沒有更換目前預覽的方塊。 */
    const val PREVIEW_BLOCKS_UNCHANGED: String = "mahjongcraft.theme.screen.preview.blocks.unchanged"

    /** 說明套用後才看得到方塊的新外觀。 */
    const val PREVIEW_BLOCKS_AFTER_APPLY: String = "mahjongcraft.theme.screen.preview.blocks.after_apply"

    /** 預覽分類：實體。 */
    const val PREVIEW_ENTITIES: String = "mahjongcraft.theme.screen.preview.entities"

    /** 頁名：每種牌各一張的整副麻將牌。 */
    const val PREVIEW_ENTITIES_TILE_SET: String = "mahjongcraft.theme.screen.preview.entities.tile_set"

    /** 說明主題沒有更換目前預覽的實體。 */
    const val PREVIEW_ENTITIES_UNCHANGED: String = "mahjongcraft.theme.screen.preview.entities.unchanged"

    /** 說明套用後才看得到實體的新外觀。 */
    const val PREVIEW_ENTITIES_AFTER_APPLY: String = "mahjongcraft.theme.screen.preview.entities.after_apply"

    /** 預覽分類：物品。 */
    const val PREVIEW_ITEMS: String = "mahjongcraft.theme.screen.preview.items"

    /** 說明主題沒有更換目前預覽的物品。 */
    const val PREVIEW_ITEMS_UNCHANGED: String = "mahjongcraft.theme.screen.preview.items.unchanged"

    /** 說明套用後才看得到物品的新外觀。 */
    const val PREVIEW_ITEMS_AFTER_APPLY: String = "mahjongcraft.theme.screen.preview.items.after_apply"

    /** 預覽分類：場景。 */
    const val PREVIEW_SCENES: String = "mahjongcraft.theme.screen.preview.scenes"

    /** 說明主題沒有更換目前預覽的場景。 */
    const val PREVIEW_SCENES_UNCHANGED: String = "mahjongcraft.theme.screen.preview.scenes.unchanged"

    /** 說明套用後才看得到場景的新外觀。 */
    const val PREVIEW_SCENES_AFTER_APPLY: String = "mahjongcraft.theme.screen.preview.scenes.after_apply"

    /** 預覽一般麻將牌物品的頁面。 */
    const val PREVIEW_ITEMS_TILES: String = "mahjongcraft.theme.screen.preview.items.tiles"

    /** 預覽透明牌等其他樣式麻將牌物品的頁面。 */
    const val PREVIEW_ITEMS_OTHER_TILES: String = "mahjongcraft.theme.screen.preview.items.other_tiles"

    /** 預覽麻將牌以外物品的頁面。 */
    const val PREVIEW_ITEMS_OTHER: String = "mahjongcraft.theme.screen.preview.items.other"

    /** 預覽剛開局的牌桌。 */
    const val PREVIEW_SCENES_START: String = "mahjongcraft.theme.screen.preview.scenes.start"

    /** 預覽對局中的牌桌。 */
    const val PREVIEW_SCENES_PLAYING: String = "mahjongcraft.theme.screen.preview.scenes.playing"

    /** 更換主題失敗的通知標題。 */
    const val FAILED: String = "mahjongcraft.theme.screen.failed"

    /** 選擇的主題已經不能使用。 */
    const val UNAVAILABLE: String = "mahjongcraft.theme.screen.unavailable"

    /** 主題載入失敗，已還原原本的外觀。 */
    const val RESTORED: String = "mahjongcraft.theme.screen.restored"

    /** 主題載入失敗，而且無法還原原本的資源包。 */
    const val RESTORE_FAILED: String = "mahjongcraft.theme.screen.restore_failed"
}
