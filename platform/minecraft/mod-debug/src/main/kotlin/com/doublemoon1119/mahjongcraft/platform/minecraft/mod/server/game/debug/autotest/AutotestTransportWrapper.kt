package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport

/**
 * 自動測試換上的封包收送方式：包住換上前的收送方式，把封包轉交給它。
 *
 * - 結束後仍照常轉交經它建立的封包，但不再回到最上層：任何一層換回時都略過已結束的，見 [restoreSlot]。
 * - [retired] 在呼叫 [restoreSlot] 之前設定。
 */
internal interface AutotestTransportWrapper : PacketTransport {
    /** 是否已結束。 */
    val retired: Boolean

    /** 轉交的收送方式。還沒換上時為 null。 */
    val forwardTo: PacketTransport?
}

/**
 * 自己仍在最上層時，換成往下第一個沒有結束的收送方式。不在最上層時沒有作用，之後上層換回時會略過自己。
 *
 * 讀取各層是否結束與替換在 [ModPackets] 的同一個鎖內進行，所以和其他層同時換回時，結束的一層不會被換回最上層。
 */
internal fun AutotestTransportWrapper.restoreSlot() {
    synchronized(ModPackets) {
        var target = checkNotNull(forwardTo)
        while (target is AutotestTransportWrapper && target.retired) target = checkNotNull(target.forwardTo)
        ModPackets.replace(this, target)
    }
}
