package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.RemovedMatchClearListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.LoadedManagedEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid

/**
 * 清除一場被移除的對局留下的資源。只在伺服器主執行緒、場地的效果區段內使用。
 *
 * - 每一項只作用於這一場：表演識別碼、和牌慶祝排程、忙碌標記、開局控制（見 [OpeningControls.retireMatch]）、
 *   呈現結果與桌面物件的記憶體紀錄。場地之後開的新場不受影響，晚到也安全。
 * - 最後立即重新判斷場地上已載入的受管理實體，不屬於場地目前場次的移除，包括開局退休時留下的；
 *   沒有載入的在載入時判斷，見 [LoadedManagedEntities]。
 * - 每一項各自執行，一項失敗只記錄，不影響其他項。
 * - 全部執行之後通知 [clearListeners]。
 *
 * @property presentationCleaner 讓這一場的表演識別碼無效。
 * @property effectScheduler 取消這一場的和牌慶祝效果。
 * @property busyTracker 清除這一場的忙碌標記。
 * @property openingControls 退休這一場的開局。
 * @property presentedTables 移除這一場的呈現結果。
 * @property tablePropPresenter 忘記這一場的桌面物件場景。
 * @property loadedManagedEntities 重新判斷場地上已載入的受管理實體。
 * @property clearListeners 清除之後通知的開發工具監聽。
 */
class RemovedMatchCleanup(
    private val presentationCleaner: TablePresentationCleaner,
    private val effectScheduler: WinCelebrationEffectScheduler,
    private val busyTracker: TablePresentationBusyTracker,
    private val openingControls: OpeningControls,
    private val presentedTables: PresentedTables,
    private val tablePropPresenter: TablePropPresenter,
    private val loadedManagedEntities: LoadedManagedEntities,
    private val clearListeners: RemovedMatchClearListeners,
) {
    /** 記錄失敗的清除項目。 */
    private val logger = mahjongCraftLogger(RemovedMatchCleanup::class)

    /**
     * 依序清除 [matchId] 這一場留下的資源。
     *
     * @param venueId 場地。
     * @param matchId 被移除的場次。
     */
    fun clear(venueId: Uuid, matchId: Uuid) {
        step(venueId, "presentation key") { presentationCleaner.invalidateMatch(venueId, matchId) }
        step(venueId, "win effects") { effectScheduler.cancel(venueId, matchId) }
        step(venueId, "busy tracker") { busyTracker.clear(venueId, matchId) }
        step(venueId, "opening") { openingControls.retireMatch(venueId, matchId) }
        step(venueId, "presentation cache") { presentedTables.removeMatch(venueId, matchId) }
        step(venueId, "table props") { tablePropPresenter.forgetMatch(venueId, matchId) }
        step(venueId, "loaded entities") { loadedManagedEntities.recheckVenue(venueId) }
        step(venueId, "clear listeners") { clearListeners.cleared(venueId, matchId) }
    }

    /**
     * 執行一項清除。失敗時記錄警告，不影響其他項。
     *
     * @param venueId 場地。
     * @param name 清除項目名稱。
     * @param block 清除工作。
     */
    private inline fun step(venueId: Uuid, name: String, block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Failed to clear a removed match of venue {} (step: {})", venueId, name, cause)
        }
    }
}
