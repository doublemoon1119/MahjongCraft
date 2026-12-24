package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack

/** 遊戲的資源包清單與重新載入。只在用戶端主執行緒使用。 */
interface ResourcePackSelection {
    /** 是否正在顯示載入畫面，包括載入失敗後遊戲自行重新載入的期間。 */
    val isReloading: Boolean

    /**
     * 目前選取的資源包。
     *
     * @return 由下到上排列的資源包，上面的優先。
     */
    fun selected(): List<SelectedPack>

    /**
     * 目前可以使用的主題。
     *
     * @return 標記有效的主題資源包。
     */
    fun themes(): List<ThemePack>

    /** 重新尋找可用的資源包，不改變選取的資源包，也不重新載入資源。 */
    fun refresh()

    /**
     * 選取資源包並開始重新載入資源，不寫入遊戲的設定檔。
     *
     * @param ids 要選取的資源包，由下到上。
     * @return 這次重新載入。
     */
    fun reload(ids: List<String>): ResourceReload

    /** 把目前選取的資源包寫入遊戲的設定檔。 */
    fun save()
}
