package com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition

/** 擴充登記 HUD 預覽情境時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
interface HudPreviewScenarioRegistrar {
    /** 目前已登記情境識別碼的快照。 */
    val registrationKeys: Set<String>

    /** registry 是否已凍結。 */
    val isFrozen: Boolean

    /**
     * 登記一個 HUD 預覽情境。編輯器依登記順序排列情境，排在 MahjongCraft 內建的中立情境之後。重複識別碼會失敗。
     *
     * @param definition 情境定義。
     */
    fun register(definition: HudPreviewScenarioDefinition)
}
