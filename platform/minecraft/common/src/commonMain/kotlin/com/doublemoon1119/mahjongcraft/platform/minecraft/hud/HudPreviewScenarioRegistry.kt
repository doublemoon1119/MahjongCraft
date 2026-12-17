package com.doublemoon1119.mahjongcraft.platform.minecraft.hud

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HudPreviewScenarioRegistrar

/** 擴充登記的 HUD 預覽情境。不含 MahjongCraft 內建的中立情境。 */
interface HudPreviewScenarioRegistry : HudPreviewScenarioRegistrar {
    /** 依登記順序排列的全部情境。擴充依載入順序登記，所以同一擴充的情境相鄰。 */
    val scenarios: List<HudPreviewScenarioDefinition>

    override val registrationKeys: Set<String> get() = scenarios.mapTo(linkedSetOf()) { it.id }

    /** 停止接受新的情境。 */
    fun freeze()

    /**
     * 第一個帶有宣告選牌動作的情境。
     *
     * @return 依登記順序第一個設定 [HudPreviewScenarioDefinition.declarationTileChoiceActionId] 的情境；沒有時為 null。
     */
    fun firstDeclarationTileChoiceScenario(): HudPreviewScenarioDefinition? = scenarios.firstOrNull { it.declarationTileChoiceActionId != null }
}
