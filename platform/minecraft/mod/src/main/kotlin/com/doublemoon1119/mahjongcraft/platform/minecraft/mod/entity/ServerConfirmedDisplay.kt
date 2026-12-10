package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ClientDisplayConfirmationObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import net.minecraft.world.entity.Entity
import org.koin.core.context.GlobalContext

/**
 * 只在伺服器確認仍有效後才顯示的實體：遊戲管理的骰子、點數面板與一次性的桌上表演。
 *
 * - 生成時由生成者確認；從存檔或卸載區塊載入、或伺服器停止追蹤後再追蹤時是未確認，由實體自己的伺服器 tick 確認或移除。
 * - 客戶端不繪製未確認的實體。
 */
internal interface ServerConfirmedDisplayEntity {
    /** 伺服器停止追蹤這個實體時把它設回未確認。只標記同步資料，不會立即送給仍在觀看的玩家。 */
    fun resetDisplayConfirmation()
}

/** 一個需要伺服器確認的實體在這次伺服器 tick 的處理。 */
internal enum class DisplayVerdict {
    /** 仍有效、未到截止時間：確認並照常推進。 */
    Confirm,

    /** 已無效、已到截止時間或資料不完整：移除，不推進。 */
    Discard,

    /** 世界執行期間的服務無法取得：不確認也不推進，等之後的 tick。 */
    Wait,
}

/** 需要伺服器確認的實體共用的處理。 */
internal object ServerConfirmedDisplay {
    /**
     * 以程序層級的監聽在伺服器停止追蹤實體時重設確認，不經世界範圍的事件與准入，所以不依賴世界服務是否可用。
     *
     * @param events 載入器的伺服器事件。
     */
    fun installTrackingReset(events: ServerEvents) {
        events.onEntityUnload { entity, _ -> (entity as? ServerConfirmedDisplayEntity)?.resetDisplayConfirmation() }
    }

    /**
     * 客戶端套用確認狀態後通知登記的 [ClientDisplayConfirmationObservers]。伺服器端與沒有登記時什麼都不做。
     *
     * @param entity 套用同步資料的實體。
     * @param confirmed 套用後是否已確認。
     */
    fun confirmationSynced(entity: Entity, confirmed: Boolean) {
        if (!entity.level().isClientSide) return
        GlobalContext.getOrNull()?.getOrNull<ClientDisplayConfirmationObservers>()?.confirmationApplied(entity.uuid, confirmed)
    }
}
