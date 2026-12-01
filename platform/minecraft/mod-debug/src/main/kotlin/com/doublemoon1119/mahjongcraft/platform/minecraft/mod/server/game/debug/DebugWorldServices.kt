@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.HistoryGenerationController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeAttachmentKey

/**
 * 開發工具在一個存檔中使用的伺服器端服務，附加在 [WorldRuntime] 上。
 *
 * 每次開啟存檔時，以 [KEY] 附加根 Koin 容器提供的同一組物件。
 *
 * @property historyGeneration 隔離的牌譜生成。
 * @property debugCommand debug 指令與它的世界事件。
 */
internal class DebugWorldServices(
    val historyGeneration: HistoryGenerationController,
    val debugCommand: DebugCommand,
) {
    /** 附加在 [WorldRuntime] 上的鍵。 */
    companion object {
        /** 開發工具服務組的鍵。 */
        val KEY: WorldRuntimeAttachmentKey<DebugWorldServices> = WorldRuntimeAttachmentKey("mahjongcraft:debug")
    }
}
