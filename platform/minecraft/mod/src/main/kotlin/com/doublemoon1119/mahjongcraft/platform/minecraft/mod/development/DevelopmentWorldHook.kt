package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldAssembly
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime

/**
 * 開發工具在一次開啟的存檔中的第二段組裝，由 [MahjongCraftDevelopmentEntrypoint.prepareWorld] 回傳。
 *
 * 實作通常持有第一段建立的存檔狀態，讓兩段使用同一份。
 */
@MahjongCraftInternalApi
fun interface DevelopmentWorldHook {
    /**
     * 在本體的世界事件與封包之後，登記開發工具的世界事件、回呼與附件。
     *
     * - 組裝以登記為主。必須取得執行緒、檔案或其他外部資源時，在取得當下以 [WorldRuntime.resources] 登記釋放動作。
     *
     * @param runtime 正在組裝的存檔執行環境，尚未發布。
     * @param assembly 這次存檔的受限取得入口，只在這次組裝期間有效。
     */
    fun initialize(runtime: WorldRuntime, assembly: WorldAssembly)
}
