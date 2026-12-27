package com.doublemoon1119.mahjongcraft.platform.minecraft.room

/** 指令修改房間設定時，沒有套用的原因。 */
sealed interface RoomConfigInputProblem {
    /**
     * 沒有這條規則。
     *
     * @property token 輸入的文字。
     */
    data class UnknownRule(val token: String) : RoomConfigInputProblem

    /**
     * 目前的規則沒有這個玩法。
     *
     * @property token 輸入的文字。
     */
    data class UnknownVariant(val token: String) : RoomConfigInputProblem

    /**
     * 目前的規則沒有這個設定。
     *
     * @property token 輸入的文字。
     */
    data class UnknownSetting(val token: String) : RoomConfigInputProblem

    /**
     * 設定目前不能修改，例如沒有開啟換三張時的換牌方向。
     *
     * @property setting 不能修改的設定。
     * @property reasonTranslationKey 原因的翻譯鍵。
     */
    data class SettingUnavailable(val setting: RoomSettingDetails, val reasonTranslationKey: String) : RoomConfigInputProblem

    /**
     * 設定不接受輸入的值。
     *
     * @property setting 要修改的設定。
     * @property input 輸入的文字。
     */
    data class ValueNotAccepted(val setting: RoomSettingDetails, val input: String) : RoomConfigInputProblem

    /**
     * 房間人數超過修改後的規則上限。
     *
     * @property playerCount 房間目前人數，包含 AI。
     * @property ruleModuleId 修改後的規則模組 ID。
     * @property maxPlayers 規則的人數上限。
     */
    data class TooManyPlayers(
        val playerCount: Int,
        val ruleModuleId: String,
        val maxPlayers: Int,
    ) : RoomConfigInputProblem
}
