package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.server.packs.repository.Pack
import net.minecraft.server.packs.repository.PackRepository

/**
 * 找出遊戲會寫入設定檔的資源包，與原版關閉資源包畫面時寫入的相同。
 *
 * @param ids 資源包的識別碼，由下到上。
 * @return 會寫入的資源包，順序不變。不存在或位置固定的資源包不寫入。
 */
internal fun PackRepository.savedPacks(ids: List<String>): List<Pack> = ids.mapNotNull(::getPack).filterNot(Pack::isFixedPosition)
