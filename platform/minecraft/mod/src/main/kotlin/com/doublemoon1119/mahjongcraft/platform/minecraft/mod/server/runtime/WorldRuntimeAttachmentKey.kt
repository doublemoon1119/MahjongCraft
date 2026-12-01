package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 附加在 [WorldRuntime] 上的服務組的鍵。以鍵物件本身比對身分，不以名稱比對。
 *
 * @param T 附加的服務組型別。
 * @property name 診斷用的名稱。
 */
@MahjongCraftInternalApi
class WorldRuntimeAttachmentKey<T : Any>(val name: String) {
    override fun toString(): String = "WorldRuntimeAttachmentKey($name)"
}
