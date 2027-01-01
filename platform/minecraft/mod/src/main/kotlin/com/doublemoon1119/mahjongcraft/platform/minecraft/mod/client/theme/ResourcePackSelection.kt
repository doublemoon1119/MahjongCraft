package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack
import net.minecraft.network.chat.Component
import net.minecraft.server.packs.resources.ResourceProvider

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

    /**
     * 目前選取的主題。只讀取選取的資源包，比 [themes] 快。
     *
     * @return 選取的資源包中標記有效的主題。
     */
    fun selectedThemes(): List<ThemePack>

    /**
     * 資源包的名稱。
     *
     * @param id 資源包的識別碼。
     * @return 名稱。資源包不存在時為識別碼。
     */
    fun title(id: String): Component

    /**
     * 資源包提供的外觀檔案，包含圖片、模型與方塊狀態，不含文字與音效。也包含對原版與其他模組外觀的更換。
     *
     * @param id 資源包的識別碼。
     * @return 檔案位置。資源包不存在時為空。
     */
    fun appearanceFiles(id: String): Set<Identifier>

    /**
     * 依指定的順序疊放資源包並讀取資源，不改變選取的資源包，也不重新載入資源。
     *
     * @param T 讀取結果的型別。
     * @param ids 要疊放的資源包，由下到上。不存在的資源包略過。
     * @param read 讀取資源。資源來源只在這段期間有效。
     * @return 讀取結果。
     */
    fun <T> read(ids: List<String>, read: (ResourceProvider) -> T): T

    /** 重新尋找可用的資源包，不改變選取的資源包，也不重新載入資源。 */
    fun refresh()

    /**
     * 選取資源包並開始重新載入資源，不寫入遊戲的設定檔。
     *
     * @param ids 要選取的資源包，由下到上。
     * @return 這次重新載入。
     */
    fun reload(ids: List<String>): ResourceReload

    /**
     * 把資源包清單寫入遊戲的設定檔，下次啟動時使用。不改變目前選取的資源包，也不重新載入資源。
     *
     * @param ids 要寫入的資源包，由下到上。省略時為目前選取的資源包。
     */
    fun save(ids: List<String> = selected().map(SelectedPack::id))
}
