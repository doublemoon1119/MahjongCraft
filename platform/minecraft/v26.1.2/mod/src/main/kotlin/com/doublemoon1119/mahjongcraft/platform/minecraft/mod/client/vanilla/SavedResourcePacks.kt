package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.gui.screens.packs.PackSelectionModel
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.repository.Pack
import net.minecraft.server.packs.repository.PackRepository

/**
 * 找出遊戲會寫入設定檔的資源包，與原版關閉資源包畫面時寫入的相同。
 *
 * Fabric API 在這個版本不寫入不顯示在資源包畫面的內部資源包，例如各個模組自己的資源。多寫入時清單與遊戲的不一致，
 * 下次關閉資源包畫面會多重新載入一次。
 *
 * @param ids 資源包的識別碼，由下到上。
 * @return 會寫入的資源包，順序不變。不存在、位置固定或不顯示在資源包畫面的資源包不寫入。
 */
internal fun PackRepository.savedPacks(ids: List<String>): List<Pack> {
    val model = PackSelectionModel({}, { MISSING_ICON }, this, {})
    val listed = (model.selected.toList() + model.unselected.toList()).mapTo(mutableSetOf()) { it.id }
    return ids.filter(listed::contains).mapNotNull(::getPack).filterNot(Pack::isFixedPosition)
}

/** 列出資源包時不需要圖示，以這個識別碼代替。 */
private val MISSING_ICON: Identifier = Identifier.withDefaultNamespace("missingno")
