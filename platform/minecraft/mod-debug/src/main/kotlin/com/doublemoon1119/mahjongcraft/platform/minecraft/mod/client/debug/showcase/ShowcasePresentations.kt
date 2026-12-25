package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongPresentationVisibilityConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import org.koin.core.context.GlobalContext

/**
 * 宣傳截圖時本 mod 的面板與提示要不要顯示：場景圖全部關掉，介面圖使用玩家第一次安裝時的預設值。
 */
internal object ShowcasePresentations {
    /** 記錄設定失敗的 logger。 */
    private val logger = mahjongCraftLogger(ShowcasePresentations::class)

    /** 關掉全部可由玩家關閉的面板、高亮與提示。 */
    private val HIDDEN = MahjongPresentationVisibilityConfig(
        roundInfoEnabled = false,
        tableStatusEnabled = false,
        playerInfoEnabled = false,
        lobbyInfoEnabled = false,
        diceResultEnabled = false,
        compactPromptEnabled = false,
        discardAnalysisEnabled = false,
        winSettlementEnabled = false,
        drawSettlementEnabled = false,
        matchSettlementEnabled = false,
        matchingTileHighlightEnabled = false,
        latestDiscardHighlightEnabled = false,
        discardSourceEnabled = false,
        discardPopupEnabled = false,
        meldPopupEnabled = false,
        automaticControlStatusEnabled = false,
    )

    /** 關掉全部面板與提示，拍場景圖時使用。 */
    fun hide() = apply(HIDDEN)

    /** 恢復預設的面板與提示，拍介面圖時使用。 */
    fun show() = apply(MahjongPresentationVisibilityConfig())

    /**
     * 套用面板的顯示設定，並關掉牌面角落的輔助標籤。
     *
     * @param visibility 要套用的設定。
     */
    private fun apply(visibility: MahjongPresentationVisibilityConfig) {
        val store = GlobalContext.get().get<MahjongClientConfigStore>()
        val result = store.save(store.current.copy(tileLabelsEnabled = false, presentationVisibility = visibility))
        if (result is MahjongClientConfigUpdateResult.Failure) logger.error("Showcase could not change the presentations: {}", result.message)
    }
}
