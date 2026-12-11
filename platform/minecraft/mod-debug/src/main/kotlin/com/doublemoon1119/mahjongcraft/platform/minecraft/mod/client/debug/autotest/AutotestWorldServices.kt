@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import net.minecraft.client.Minecraft
import net.minecraft.server.MinecraftServer
import org.koin.core.context.GlobalContext

/**
 * 客戶端自動測試取得目前整合伺服器所屬存檔的伺服器端物件。
 *
 * - 每次使用時查找，不保存結果：重新進入世界後取到的是新的那一次。
 * - 只在單人遊戲（整合伺服器）使用。
 * - 在伺服器執行緒排程的工作，使用排程時捕捉的伺服器（[runtime] 與 [services] 的伺服器多載），不重新讀取客戶端目前的整合伺服器。
 */
internal object AutotestWorldServices {
    /**
     * 取得整合伺服器所屬存檔的執行環境。
     *
     * @return 執行環境。沒有開啟中的單人世界，或它的執行環境尚未就緒或已開始停止時丟例外。
     */
    fun runtime(): WorldRuntime {
        val server = checkNotNull(Minecraft.getInstance().singleplayerServer) { "No singleplayer server is running" }
        return runtime(server)
    }

    /**
     * 取得整合伺服器所屬存檔的伺服器端服務。
     *
     * @return 伺服器端服務。沒有開啟中的單人世界，或它的執行環境尚未就緒或已開始停止時丟例外。
     */
    fun services(): WorldEntryServices = runtime().services

    /**
     * 以排程時捕捉的伺服器呼叫 [WorldRuntimeHolder.find]，取得收業務入口的執行環境。
     *
     * @param server 排程時捕捉的伺服器。
     * @return 執行環境。沒有開啟、尚未就緒或已開始停止時丟例外。
     */
    fun runtime(server: MinecraftServer): WorldRuntime = checkNotNull(GlobalContext.get().get<WorldRuntimeHolder>().find(server, WorldEntryKind.BUSINESS)) { "No world runtime is open" }

    /**
     * 取得 [runtime] 以同一個伺服器查到的執行環境的伺服器端服務。
     *
     * @param server 排程時捕捉的伺服器。
     * @return 伺服器端服務。沒有開啟、尚未就緒或已開始停止時丟例外。
     */
    fun services(server: MinecraftServer): WorldEntryServices = runtime(server).services

    /**
     * 取得整合伺服器所屬存檔的 debug 服務。
     *
     * @return debug 服務。沒有開啟中的單人世界，或它沒有 debug 服務時丟例外。
     */
    fun debug(): DebugWorldServices = checkNotNull(runtime().attachment(DebugWorldServices.KEY)) { "The open world has no debug services" }

    /**
     * 取得 [runtime] 以同一個伺服器查到的執行環境的 debug 服務。
     *
     * @param server 排程時捕捉的伺服器。
     * @return debug 服務。沒有開啟、尚未就緒、已開始停止或沒有 debug 服務時丟例外。
     */
    fun debug(server: MinecraftServer): DebugWorldServices = checkNotNull(runtime(server).attachment(DebugWorldServices.KEY)) { "The open world has no debug services" }
}
