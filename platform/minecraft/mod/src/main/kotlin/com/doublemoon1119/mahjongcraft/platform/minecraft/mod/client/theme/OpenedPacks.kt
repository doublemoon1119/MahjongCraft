package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import net.minecraft.server.packs.PackResources

/** 找出清單中的資源包對應到遊戲已經打開的哪一份內容。 */
internal object OpenedPacks {
    /**
     * 以清單上的識別碼索引已經打開的資源包。
     *
     * - 遊戲依清單順序打開資源包，數量相同時依位置對應。內容自己的識別碼可能與清單不同，例如 Forge 的模組資源包以檔名為識別碼。
     * - 清單在載入後變動過而數量不同時，改以內容自己的識別碼對應，對應不到的不列入。
     *
     * @param selected 選取的資源包識別碼，由下往上。
     * @param opened 遊戲已經打開的資源包，由下往上。
     * @return 清單上的識別碼與已經打開的內容。
     */
    fun byId(selected: List<String>, opened: List<PackResources>): Map<String, PackResources> = if (selected.size == opened.size) selected.zip(opened).toMap() else opened.associateBy(PackResources::packId).filterKeys(selected::contains)
}
