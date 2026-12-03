package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import org.koin.core.Koin
import org.koin.core.module.Module

/**
 * 開發專用模組的進入點，載入器依 [MahjongCraftDevelopmentTools.ENTRYPOINT] 找到它。
 *
 * 只在開發環境呼叫。
 *
 * - 本體啟動 Koin 後先載入 [koinModules]，接著登記擴充，再登記本體的指令回呼，最後呼叫 [initialize]。
 * - 每次開啟存檔時分兩段組裝：先呼叫 [prepareWorld] 建立這次存檔的開發工具狀態並登記內部解析器，本體組裝服務、登記世界事件與封包後，
 *   再呼叫它回傳的 [DevelopmentWorldHook]。
 */
interface MahjongCraftDevelopmentEntrypoint {
    /**
     * 要載入本體 Koin 的模組。擴充登記之前載入，擴充可以取用其中的服務。
     *
     * @return 開發工具的 Koin 模組。
     */
    fun koinModules(): List<Module>

    /**
     * 登記程序層的指令回呼與事件。這裡登記的回呼與事件整個遊戲程序只登記一次；載入器建立指令分派器時
     * （例如首次開服前、`/reload` 建立新的分派器時）會觸發回呼，重建指令樹。
     * 只屬於某個存檔的事件與服務在 [prepareWorld] 與它回傳的 [DevelopmentWorldHook] 登記。
     *
     * @param koin 已載入 [koinModules] 的本體 Koin。
     * @param events 載入器的伺服器事件，用於登記指令回呼與程序層的事件。
     */
    fun initialize(koin: Koin, events: ServerEvents)

    /**
     * 開始組裝一次開啟的存檔：建立這次存檔的開發工具狀態，以它登記內部解析器，並提供給這次存檔的容器。
     *
     * - 只能透過 [preparation] 登記與提供，不能取得任何服務；[preparation] 在這個呼叫結束後失效。
     * - 不得啟動執行緒、開檔或接上外部資源。
     *
     * @param preparation 這次存檔的準備入口。
     * @return 這次存檔的第二段組裝。
     */
    @MahjongCraftInternalApi
    fun prepareWorld(preparation: DevelopmentWorldPreparation): DevelopmentWorldHook
}
