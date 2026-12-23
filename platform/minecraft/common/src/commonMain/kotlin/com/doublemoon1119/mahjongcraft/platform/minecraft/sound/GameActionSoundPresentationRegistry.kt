package com.doublemoon1119.mahjongcraft.platform.minecraft.sound

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
/** 管理規則模組動作與 Minecraft 語音呈現的凍結式 registry。擴充只透過 [GameActionSoundPresentationRegistrar] 登記。 */
interface GameActionSoundPresentationRegistry : GameActionSoundPresentationRegistrar {
    /** 由已登記內容推得的登記識別碼。 */
    override val registrationKeys: Set<String> get() = definitionKeys.mapTo(mutableSetOf()) { (ruleId, actionId) -> "$ruleId/$actionId" }

    /** 已登記的「規則模組／動作」組合。 */
    val definitionKeys: Set<Pair<String, String>>

    /**
     * 解析指定規則模組與動作 ID。沒有對應時保持靜音。
     *
     * @param ruleModuleId 規則模組完整 ID。
     * @param actionId 動作 ID，見 [soundPresentationId]。
     * @return 語音呈現。沒有登記時為 null。
     */
    fun find(ruleModuleId: String, actionId: String): GameActionSoundPresentation?

    /** 解析指定規則模組與權威動作。沒有對應時保持靜音。 */
    fun find(ruleModuleId: String, action: GameAction): GameActionSoundPresentation? = action.soundPresentationId()?.let { actionId -> find(ruleModuleId, actionId) }

    /** 凍結 registry，禁止後續登記。 */
    fun freeze()
}

/**
 * 取得動作在 Minecraft 宣告式聲音 registry 中使用的穩定 ID。
 *
 * @return 對應的穩定聲音 ID。不支援語音的動作為 `null`。
 */
fun GameAction.soundPresentationId(): String? = when (this) {
    is GameAction.Chi -> BuiltInGameActionSoundIds.CHI
    is GameAction.Pon -> BuiltInGameActionSoundIds.PON
    is GameAction.Kan -> BuiltInGameActionSoundIds.KAN
    is GameAction.Ron -> BuiltInGameActionSoundIds.RON
    GameAction.Tsumo -> BuiltInGameActionSoundIds.TSUMO
    is GameAction.Extension -> value.id
    else -> null
}
