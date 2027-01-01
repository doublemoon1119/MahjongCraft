package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig

/** 修改伺服器設定的結果。除了 [Applied] 以外都沒有改變設定。 */
internal sealed interface ServerConfigChangeResult {
    /**
     * 已寫入設定檔並生效。
     *
     * @property before 修改前的設定。
     * @property after 修改後的設定。值原本就相同時與 [before] 相同。
     */
    data class Applied(val before: MinecraftServerConfig, val after: MinecraftServerConfig) : ServerConfigChangeResult

    /** 生效的設定在要求根據的值之後改變過。 */
    data object Stale : ServerConfigChangeResult

    /** 設定檔改過但還沒重新載入。 */
    data object FileChanged : ServerConfigChangeResult

    /**
     * 修改有無法復原的後果，需要先確認。
     *
     * @property warningKeys 說明後果的翻譯鍵。
     */
    data class ConfirmationRequired(val warningKeys: List<String>) : ServerConfigChangeResult

    /**
     * 無法讀取、寫入或套用。
     *
     * @property message 提供給管理員的原因。
     */
    data class Failed(val message: String) : ServerConfigChangeResult
}
