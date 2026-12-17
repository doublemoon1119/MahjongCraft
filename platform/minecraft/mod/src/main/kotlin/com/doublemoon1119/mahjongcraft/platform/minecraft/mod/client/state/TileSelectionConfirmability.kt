package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

/** 多選選牌目前能否送出。由決策 HUD 提供，選牌確認面板依此決定文字顏色。 */
object TileSelectionConfirmability {
    /** 目前的提供者。決策 HUD 初始化前為 null。 */
    @Volatile
    private var source: (() -> Boolean?)? = null

    /**
     * 設定提供者。整個客戶端只有一個提供者，重複設定時以最後一次為準。
     *
     * @param source 回傳目前選牌能否送出；沒有進行中的多選時回傳 null。
     */
    fun install(source: () -> Boolean?) {
        this.source = source
    }

    /** @return 目前選牌能否送出；沒有提供者或沒有進行中的多選時為 null。 */
    fun current(): Boolean? = source?.invoke()
}
