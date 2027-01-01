package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier

/**
 * 已建立、還沒送出的封包。只能交給建立它的 [PacketTransport.dispatch] 送出一次。
 *
 * @property channelId 頻道識別碼。
 * @property native 建立它的傳輸層產生的封包，型別由該傳輸層決定。
 */
class PreparedPacket(val channelId: Identifier, val native: Any)
