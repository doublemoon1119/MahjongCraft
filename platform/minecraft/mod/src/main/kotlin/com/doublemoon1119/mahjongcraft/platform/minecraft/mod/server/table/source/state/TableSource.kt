package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry

/** 一張桌子在這次執行期的來源狀態，見 [TableSourceRegistry]。 */
sealed interface TableSource {
    /** 這個狀態對應的位置項目。 */
    val entry: TableLocationEntry

    /**
     * 桌子在 [entry] 可用，桌面以 [activation] 這次重建為準。
     *
     * @property entry 桌子的位置項目。
     * @property activation 這次重建配發的識別碼。
     */
    data class Ready(override val entry: TableLocationEntry, val activation: Long) : TableSource

    /**
     * 桌子已在 [entry] 登記，等待重建。
     *
     * @property entry 桌子的位置項目。
     * @property attempt 這次等待的識別碼；同一張桌子再次登記或消失時換新。
     */
    data class Pending(override val entry: TableLocationEntry, val attempt: Long) : TableSource

    /**
     * 桌子在 [entry] 確認消失。
     *
     * @property entry 消失時的位置項目。
     * @property loss 這次消失的識別碼。
     */
    data class Missing(override val entry: TableLocationEntry, val loss: Long) : TableSource
}
