package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ResourcePacksClearedHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.SelectedPack
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.ThemePackOrder
import net.minecraft.network.chat.Component
import net.minecraft.server.packs.resources.ResourceProvider
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * 更換主題，載入失敗時還原。
 *
 * - 主題就是原版清單中的資源包，這裡不另外保存選擇。
 * - 遊戲載入資源包失敗時會關閉玩家選取的全部資源包並存檔，所以切換前先記下完整清單，失敗時還原。
 * - 遊戲接著會自行重新載入一次。一發現清單被清空就先存回原本的清單，這段期間關閉遊戲也不會遺失。
 * - 還原只做一次。還原也失敗時維持遊戲處理後的狀態，並把切換前的清單寫進日誌。
 * - 只在用戶端主執行緒使用。
 *
 * @property packs 遊戲的資源包清單。
 * @property timeSource 計算載入時間的時鐘。
 */
class ThemeSwitcher(
    private val packs: ResourcePackSelection,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /** 記錄每次切換、失敗與還原。 */
    private val logger = mahjongCraftLogger(ThemeSwitcher::class)

    /** 進行中的切換。沒有切換時為 null。 */
    private var step: Step? = null

    /** 是否正在切換或還原。 */
    val isSwitching: Boolean
        get() = step != null

    /**
     * 每個用戶端 tick 檢查進行中的切換，並在載入失敗時存回切換前的清單。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onClientTickEnd { tick() }
        ResourcePacksClearedHook.addListener(::savePrevious)
    }

    /** 是否正在更換主題或載入資源。這時不接受更換，[activeTheme] 也可能是還沒套用完成的主題。 */
    val isBusy: Boolean
        get() = isSwitching || packs.isReloading

    /**
     * 目前生效的主題。
     *
     * @return 主題。使用預設外觀時為 null。
     */
    fun activeTheme(): ThemePack? {
        val themes = packs.selectedThemes()
        val active = ThemePackOrder.active(selectedIds(), themes.map(ThemePack::id).toSet())
        return themes.find { it.id == active }
    }

    /**
     * 重新尋找並列出可以選擇的主題。會打開每個資源包，不要逐幀呼叫。
     *
     * @return 可以使用的主題。
     */
    fun availableThemes(): List<ThemePack> {
        if (!isBusy) packs.refresh()
        return packs.themes()
    }

    /**
     * 找出選用主題後，會蓋住主題外觀的其他資源包。會打開排在主題上面的資源包，不要逐幀呼叫。
     *
     * @param themeId 要選用的主題，不必已經啟用。
     * @return 資源包名稱，最優先的在前面。
     */
    fun coveringPacks(themeId: String): List<Component> {
        val files = packs.appearanceFiles(themeId)
        val order = ThemePackOrder.replace(packs.selected(), packs.themes().map(ThemePack::id).toSet(), themeId)
        return order.takeLastWhile { it != themeId }
            .filter { id -> packs.appearanceFiles(id).any(files::contains) }
            .asReversed()
            .map(packs::title)
    }

    /**
     * 主題提供的外觀檔案。會打開主題的資源包，不要逐幀呼叫。
     *
     * @param themeId 主題，不必已經啟用。
     * @return 檔案位置。
     */
    fun changedFiles(themeId: String): Set<Identifier> = packs.appearanceFiles(themeId)

    /**
     * 讀取選用主題後的資源，不更換主題。其他資源包的疊放順序與實際更換後相同。會打開資源包，不要逐幀呼叫。
     *
     * @param T 讀取結果的型別。
     * @param themeId 要選用的主題，不必已經啟用。null 表示預設外觀。
     * @param read 讀取資源。資源來源只在這段期間有效。
     * @return 讀取結果。
     */
    fun <T> readWith(themeId: String?, read: (ResourceProvider) -> T): T {
        val order = ThemePackOrder.replace(packs.selected(), packs.themes().map(ThemePack::id).toSet(), themeId)
        return packs.read(order, read)
    }

    /**
     * 開始更換主題。資源重新載入期間繼續由 [tick] 處理。
     *
     * @param themeId 要啟用的主題。null 表示預設外觀。
     * @param onFinished 收到結果，只呼叫一次。不需要載入時立即呼叫。
     * @return 接受這次更換時為 true。遊戲正在載入資源或上一次更換還沒完成時為 false，不會呼叫 [onFinished]。
     */
    fun switchTo(themeId: String?, onFinished: (ThemeSwitchResult) -> Unit): Boolean {
        if (isBusy) return false
        packs.refresh()
        val themes = packs.themes().map(ThemePack::id).toSet()
        if (themeId != null && themeId !in themes) {
            logger.warn("Theme {} was not applied: the resource pack is missing or no longer has a valid marker", themeId)
            onFinished(ThemeSwitchResult.UNAVAILABLE)
            return true
        }
        val selected = packs.selected()
        val previous = selected.map(SelectedPack::id)
        val target = ThemePackOrder.replace(selected, themes, themeId)
        if (target == previous) {
            onFinished(ThemeSwitchResult.APPLIED)
            return true
        }
        val request = Request(themeId, previous, onFinished)
        logger.info("Switching the theme from {} to {}", ThemePackOrder.active(previous, themes) ?: DEFAULT, request.name)
        val reload = packs.reload(target)
        step = Step.Applying(request = request, reload = reload, startedAt = timeSource.markNow())
        return true
    }

    /** 檢查重新載入是否完成，並進入下一步。 */
    internal fun tick() {
        when (val current = step) {
            null -> Unit
            is Step.Applying -> checkApplied(current)
            is Step.Restoring -> checkRestored(current)
        }
    }

    /**
     * 載入成功且主題生效時存檔，否則等遊戲自行重新載入完再開始還原。
     *
     * @param current 進行中的切換。
     */
    private fun checkApplied(current: Step.Applying) {
        val request = current.request
        val loaded = current.reload.isFinished()
        if (loaded && activeTheme()?.id == request.themeId) {
            packs.save()
            logger.info("Applied the theme {} in {}", request.name, current.startedAt.elapsedNow())
            finish(request, ThemeSwitchResult.APPLIED)
        } else if (!packs.isReloading) {
            val reason = if (loaded) "the resource pack disappeared while loading" else "the resources could not be loaded, see the error above"
            logger.error("Could not apply the theme {}: {}. Restoring the previous resource packs", request.name, reason)
            step = Step.Restoring(request, packs.reload(request.previous))
            packs.save()
        }
    }

    /** 主題載入失敗，遊戲剛存下空的清單時，立即存回切換前的清單。還原也失敗時保留遊戲的處理，下次啟動才不會又失敗。 */
    internal fun savePrevious() {
        (step as? Step.Applying)?.let { packs.save(it.request.previous) }
    }

    /**
     * 確認切換前的資源包是否載入成功。
     *
     * @param current 進行中的還原。
     */
    private fun checkRestored(current: Step.Restoring) {
        val request = current.request
        if (current.reload.isFinished()) {
            logger.info("Restored the previous resource packs: {}", selectedIds())
            finish(request, ThemeSwitchResult.RESTORED)
        } else if (!packs.isReloading) {
            logger.error("Could not restore the previous resource packs. Select them again in the resource pack screen, from bottom to top: {}", request.previous)
            finish(request, ThemeSwitchResult.RESTORE_FAILED)
        }
    }

    /**
     * 結束切換並交出結果。
     *
     * @param request 要結束的切換。
     * @param result 結果。
     */
    private fun finish(request: Request, result: ThemeSwitchResult) {
        step = null
        request.onFinished(result)
    }

    /**
     * 目前選取的資源包識別碼。
     *
     * @return 由下到上排列的識別碼。
     */
    private fun selectedIds(): List<String> = packs.selected().map(SelectedPack::id)

    /**
     * 一次切換的內容。
     *
     * @property themeId 要啟用的主題。null 表示預設外觀。
     * @property previous 切換前選取的資源包，由下到上。
     * @property onFinished 收到結果。
     */
    private class Request(
        val themeId: String?,
        val previous: List<String>,
        val onFinished: (ThemeSwitchResult) -> Unit,
    ) {
        /** 日誌中的主題名稱。 */
        val name: String
            get() = themeId ?: DEFAULT
    }

    /** 切換進行到哪一步。 */
    private sealed interface Step {
        /**
         * 正在載入新的主題。
         *
         * @property request 切換的內容。
         * @property reload 這次重新載入。
         * @property startedAt 開始載入的時間。
         */
        class Applying(
            val request: Request,
            val reload: ResourceReload,
            val startedAt: TimeMark,
        ) : Step

        /**
         * 正在還原切換前的資源包。
         *
         * @property request 失敗的切換。
         * @property reload 這次重新載入。
         */
        class Restoring(val request: Request, val reload: ResourceReload) : Step
    }

    private companion object {
        /** 日誌中代表預設外觀的文字。 */
        const val DEFAULT = "default"
    }
}
