package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.FallbackWinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementRuleTemplateBindingDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.isolatedExtensionCall
/**
 * 記憶體 registry 實作。
 *
 * 登記的欄位 provider 與詳情格式器在呼叫失敗時不中斷結算演出：
 * - provider 失敗時該欄位視為沒有內容。
 * - 格式器失敗時改用 [FallbackWinSettlementDetailTextFormatter]。
 * - 失敗是否隔離由 [failurePolicy] 判斷，隔離的失敗交給 [failureReporter] 記錄。
 *
 * @property failurePolicy 判斷擴充丟出的失敗能否隔離。
 * @property failureReporter 記錄隔離的失敗。
 */
class WinSettlementPresentationTemplateRegistryImpl(
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureReporter: ExtensionCallFailureReporter,
) : WinSettlementPresentationTemplateRegistry {
    /** 依完整模板 key 保存的結算模板。 */
    private val templates = linkedMapOf<String, WinSettlementPresentationTemplate>()

    /** 欄位 ID 對應的欄位值 provider。 */
    private val providers = linkedMapOf<PresentationFieldId, WinSettlementPresentationFieldProvider>()

    /** 規則模組 ID 對應的結算模板 key。 */
    private val ruleTemplateKeys = linkedMapOf<String, String>()

    /** 詳情欄位 ID 對應的文字格式器。 */
    private val detailTextFormatters = linkedMapOf<String, WinSettlementDetailTextFormatter>()

    override var isFrozen: Boolean = false
        private set

    override val templateKeys: Set<String> get() = templates.keys.toSet()

    override val registrationKeys: Set<String>
        get() = buildSet {
            templates.keys.mapTo(this) { "template:$it" }
            providers.keys.mapTo(this) { "field:$it" }
            ruleTemplateKeys.keys.mapTo(this) { "rule:$it" }
            detailTextFormatters.keys.mapTo(this) { "detail:$it" }
        }

    override fun register(template: WinSettlementPresentationTemplate) {
        check(!isFrozen) { "Win settlement template registry is frozen" }
        require(templates.putIfAbsent(template.key, template.snapshot()) == null) { "Duplicate win settlement template: ${template.key}" }
    }

    override fun register(definition: WinSettlementPresentationFieldProviderDefinition) {
        val fieldId = definition.fieldId
        val provider = definition.provider
        check(!isFrozen) { "Win settlement template registry is frozen" }
        require(providers.putIfAbsent(fieldId, IsolatingFieldProvider(fieldId.toString(), provider)) == null) { "Duplicate win settlement field: $fieldId" }
    }

    override fun register(definition: WinSettlementRuleTemplateBindingDefinition) {
        val ruleModuleId = definition.ruleModuleId
        val templateKey = definition.templateKey
        check(!isFrozen) { "Win settlement template registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
        NamespacedId.requireValid(templateKey) { "Win settlement template key must be namespaced: $templateKey" }
        require(ruleTemplateKeys.putIfAbsent(ruleModuleId, templateKey) == null) { "Duplicate win settlement rule template: $ruleModuleId" }
    }

    override fun register(definition: WinSettlementDetailTextFormatterDefinition) {
        val fieldId = definition.fieldId
        val formatter = definition.formatter
        check(!isFrozen) { "Win settlement template registry is frozen" }
        NamespacedId.requireValid(fieldId) { "Win settlement detail field ID must be namespaced: $fieldId" }
        require(detailTextFormatters.putIfAbsent(fieldId, IsolatingDetailTextFormatter(fieldId, formatter)) == null) { "Duplicate win settlement detail formatter: $fieldId" }
    }

    override fun findTemplate(key: String): WinSettlementPresentationTemplate? = templates[key]?.snapshot()

    override fun findTemplateForRule(ruleModuleId: String): WinSettlementPresentationTemplate? = (ruleTemplateKeys[ruleModuleId]?.let(templates::get) ?: templates[BuiltInWinSettlementTemplateKeys.GENERIC])?.snapshot()

    override fun findDetailTextFormatter(fieldId: String): WinSettlementDetailTextFormatter? = detailTextFormatters[fieldId]

    override fun findFieldProvider(fieldId: PresentationFieldId): WinSettlementPresentationFieldProvider? = providers[fieldId]

    override fun freeze() {
        isFrozen = true
    }

    /**
     * 呼叫失敗時視為沒有內容的欄位 provider。
     *
     * @property fieldId 欄位識別碼，寫進失敗記錄。
     * @property delegate 登記的 provider。
     */
    private inner class IsolatingFieldProvider(
        private val fieldId: String,
        private val delegate: WinSettlementPresentationFieldProvider,
    ) : WinSettlementPresentationFieldProvider {
        override fun provide(snapshot: WinSettlementPresentationFieldSnapshot): PresentationValue? = isolatedExtensionCall(failurePolicy, failureReporter, FIELD_PROVIDER, fieldId, fallback = { null }) { delegate.provide(snapshot) }
    }

    /**
     * 呼叫失敗時改用 [FallbackWinSettlementDetailTextFormatter] 的詳情格式器。
     *
     * @property fieldId 詳情欄位識別碼，寫進失敗記錄。
     * @property delegate 登記的格式器。
     */
    private inner class IsolatingDetailTextFormatter(
        private val fieldId: String,
        private val delegate: WinSettlementDetailTextFormatter,
    ) : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = isolatedExtensionCall(
            failurePolicy = failurePolicy,
            failureReporter = failureReporter,
            extensionPoint = DETAIL_TEXT_FORMATTER,
            registrationId = fieldId,
            fallback = { FallbackWinSettlementDetailTextFormatter.quantities(quantities) },
        ) { delegate.quantities(quantities) }

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = isolatedExtensionCall(
            failurePolicy = failurePolicy,
            failureReporter = failureReporter,
            extensionPoint = DETAIL_TEXT_FORMATTER,
            registrationId = fieldId,
            fallback = { FallbackWinSettlementDetailTextFormatter.entries(entries) },
        ) { delegate.entries(entries) }
    }

    private companion object {
        /** 欄位 provider 在失敗記錄中的名稱。 */
        const val FIELD_PROVIDER = "win settlement field provider"

        /** 詳情格式器在失敗記錄中的名稱。 */
        const val DETAIL_TEXT_FORMATTER = "win settlement detail formatter"
    }
}
