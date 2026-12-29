package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.withConsistentSpectatorVisibility
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigFieldDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition

/**
 * 從規則登記的設定呈現產生指令可以輸入的規則、玩法與設定，並算出修改後的完整房間設定。
 *
 * 可以做到的修改與房間設定畫面相同。算出的設定仍要經過 [RoomConfigSubmission] 審查才能套用。
 *
 * @property presentations 各規則的設定呈現定義。
 * @property modules 從規則設定找出規則模組。
 */
class RoomConfigChanger(
    private val presentations: GameConfigPresentationRegistry,
    private val modules: MahjongModuleRegistry,
) {
    /** 計算一次修改的結果。 */
    sealed interface Result {
        /**
         * 算出了修改後的設定。與原本相同時代表沒有改變。
         *
         * @property config 修改後的完整設定。
         */
        data class Changed(val config: GameConfig) : Result

        /** 規則目前無法用於房間。 */
        data object RuleUnavailable : Result

        /** 伺服器沒有開放這條規則。 */
        data object RuleNotOpen : Result

        /**
         * 輸入的內容不能套用。
         *
         * @property problem 原因。
         */
        data class Rejected(val problem: RoomConfigInputProblem) : Result
    }

    /**
     * 算出修改後的房間設定。
     *
     * @param change 要求的修改。
     * @param current 房間目前的設定。
     * @param openRules 伺服器開放的規則。
     * @param playerCount 房間目前人數，包含 AI。
     * @return 修改後的設定，或不能套用的原因。
     */
    fun change(
        change: RoomConfigChange,
        current: GameConfig,
        openRules: SelectableRules,
        playerCount: Int,
    ): Result {
        val definition = definition(current) ?: return Result.RuleUnavailable
        val result = when (change) {
            is RoomConfigChange.Rule -> changeRule(change.token, current, openRules)
            is RoomConfigChange.Variant -> {
                val variantId = resolveToken(change.token, variantTokens(current)) ?: return Result.Rejected(RoomConfigInputProblem.UnknownVariant(change.token))
                Result.Changed(normalizeFlow(definition.ruleModuleId, GameConfigVariantResolver.apply(definition, current, variantId)))
            }
            is RoomConfigChange.Setting -> changeSetting(change, current, definition)
            RoomConfigChange.Reset -> Result.Changed(presentations.resetRule(definition, current))
        }
        if (result !is Result.Changed) return result
        val maxPlayers = result.config.ruleConfig.maxPlayers
        if (playerCount <= maxPlayers) return result
        return Result.Rejected(
            problem = RoomConfigInputProblem.TooManyPlayers(
                playerCount = playerCount,
                ruleModuleId = modules.getModule(result.config.ruleConfig).id,
                maxPlayers = maxPlayers,
            ),
        )
    }

    /**
     * 列出可以輸入的規則。
     *
     * @return 指令文字對應的規則模組 ID，包含目前不可選或沒有開放的規則。
     */
    fun ruleTokens(): Map<String, String> = shortIdTokens(presentations.ruleModuleIds)

    /**
     * 列出目前規則可以輸入的玩法。
     *
     * @param config 房間目前的設定。
     * @return 指令文字對應的玩法 ID，依顯示順序排列。規則沒有設定呈現時為空。
     */
    fun variantTokens(config: GameConfig): Map<String, String> = definition(config)?.let { definition ->
        shortIdTokens(GameConfigVariantResolver.options(definition).map { it.id })
    }.orEmpty()

    /**
     * 取得玩法名稱的翻譯鍵。
     *
     * @param config 房間目前的設定。
     * @param variantId 玩法 ID。
     * @return 翻譯鍵。目前規則沒有這個玩法時為 null。
     */
    fun variantNameTranslationKey(config: GameConfig, variantId: String): String? = definition(config)?.let { definition ->
        GameConfigVariantResolver.options(definition).firstOrNull { it.id == variantId }?.nameTranslationKey
    }

    /**
     * 列出目前規則可以用指令指定的設定，與設定畫面顯示的可編輯欄位相同，包含目前不能修改的設定。
     *
     * @param config 房間目前的設定。
     * @return 指令文字對應的設定，依顯示順序排列。
     */
    fun settings(config: GameConfig): Map<String, RoomSettingDetails> {
        val definition = definition(config) ?: return emptyMap()
        val fields = editableFields(definition)
        return shortIdTokens(fields.keys).mapValues { (_, id) -> details(fields.getValue(id), definition, config) }
    }

    /**
     * 找出一個設定。
     *
     * @param config 房間目前的設定。
     * @param token 設定的簡短文字或完整 ID。
     * @return 設定的說明。目前規則沒有這個設定時為 null。
     */
    fun setting(config: GameConfig, token: String): RoomSettingDetails? = definition(config)?.let { definition ->
        findField(definition, token)?.let { details(it, definition, config) }
    }

    /**
     * 換成另一條規則。已經是這條規則時保持原樣。
     *
     * @param token 規則的簡短文字或完整 ID。
     * @param current 房間目前的設定。
     * @param openRules 伺服器開放的規則。
     * @return 換規則後的設定，或不能換的原因。
     */
    private fun changeRule(token: String, current: GameConfig, openRules: SelectableRules): Result {
        val ruleModuleId = resolveToken(token, ruleTokens()) ?: return Result.Rejected(RoomConfigInputProblem.UnknownRule(token))
        if (modules.getModule(current.ruleConfig).id == ruleModuleId) return Result.Changed(current)
        val next = presentations.find(ruleModuleId)?.takeIf { it.selectable } ?: return Result.RuleUnavailable
        return if (openRules.isOpen(ruleModuleId)) Result.Changed(presentations.switchRule(next, current)) else Result.RuleNotOpen
    }

    /**
     * 修改一個設定。
     *
     * @param change 要修改的設定與值。
     * @param current 房間目前的設定。
     * @param definition 目前規則的設定呈現定義。
     * @return 修改後的設定，或不能修改的原因。
     */
    private fun changeSetting(change: RoomConfigChange.Setting, current: GameConfig, definition: GameConfigPresentationDefinition): Result {
        val field = findField(definition, change.token) ?: return Result.Rejected(RoomConfigInputProblem.UnknownSetting(change.token))
        val details = details(field, definition, current)
        details.unavailableReasonTranslationKey?.let { return Result.Rejected(RoomConfigInputProblem.SettingUnavailable(details, it)) }
        val notAccepted = Result.Rejected(RoomConfigInputProblem.ValueNotAccepted(details, change.values.joinToString(" ")))
        val value = details.parse(change.values) ?: return notAccepted
        val updated = try {
            checkNotNull(field.update)(current, value)
        } catch (_: IllegalArgumentException) {
            return notAccepted
        }
        return Result.Changed(normalizeFlow(definition.ruleModuleId, updated.withConsistentSpectatorVisibility()))
    }

    /**
     * 依規則設定整理規則選擇的流程設定，與設定畫面修改後的處理相同。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param config 要整理的設定。
     * @return 整理後的設定。
     */
    private fun normalizeFlow(ruleModuleId: String, config: GameConfig): GameConfig = config.copy(
        flowConfig = presentations.normalizeFlowConfig(
            ruleModuleId = ruleModuleId,
            ruleConfig = config.ruleConfig,
            current = config.flowConfig,
        ),
    )

    /**
     * 取得設定所屬規則的呈現定義。
     *
     * @param config 房間設定。
     * @return 呈現定義。規則沒有登記時為 null。
     */
    private fun definition(config: GameConfig): GameConfigPresentationDefinition? = presentations.find(modules.getModule(config.ruleConfig).id, config.ruleConfig)

    /**
     * 列出設定畫面顯示且可以編輯的欄位。
     *
     * @param definition 規則的設定呈現定義。
     * @return 依欄位 ID 索引、依顯示順序排列的欄位。
     */
    private fun editableFields(definition: GameConfigPresentationDefinition): Map<String, GameConfigFieldDefinition> = GameConfigVariantResolver.visibleFields(definition)
        .filter { it.isEditable }
        .associateBy { it.id }

    /**
     * 找出文字指定的欄位。
     *
     * @param definition 規則的設定呈現定義。
     * @param token 欄位的簡短文字或完整 ID。
     * @return 欄位。沒有這個可編輯的欄位時為 null。
     */
    private fun findField(definition: GameConfigPresentationDefinition, token: String): GameConfigFieldDefinition? {
        val fields = editableFields(definition)
        return resolveToken(token, shortIdTokens(fields.keys))?.let(fields::getValue)
    }

    /**
     * 建立欄位的指令說明。
     *
     * @param field 欄位。
     * @param definition 規則的設定呈現定義。
     * @param config 房間目前的設定。
     * @return 欄位目前的值、可以輸入的內容與不能修改的原因。
     */
    private fun details(field: GameConfigFieldDefinition, definition: GameConfigPresentationDefinition, config: GameConfig): RoomSettingDetails {
        val lockReason = GameConfigVariantResolver.find(definition, config)?.lockedFields?.get(field.id)?.reasonTranslationKey
        val dependencyReason = (field.disabledReasonTranslationKey ?: MinecraftRoomScreenKeys.DISABLED_BY_DEPENDENCY).takeUnless { field.isEnabled(config) }
        return RoomSettingDetails(
            nameTranslationKey = field.nameTranslationKey,
            descriptionTranslationKey = field.descriptionTranslationKey,
            value = field.read(config),
            editor = field.editor,
            optionIdsByToken = (field.editor as? GameConfigEditorSpec.ChoiceEditor)?.let { shortIdTokens(it.optionIds) }.orEmpty(),
            unavailableReasonTranslationKey = lockReason ?: dependencyReason,
        )
    }

    /**
     * 找出文字指定的 ID。
     *
     * @param token 簡短文字或完整 ID。
     * @param idsByToken 可以輸入的文字與完整 ID。
     * @return 完整 ID。沒有符合的內容時為 null。
     */
    private fun resolveToken(token: String, idsByToken: Map<String, String>): String? = idsByToken[token] ?: token.takeIf { it in idsByToken.values }
}
