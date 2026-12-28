package com.doublemoon1119.mahjongcraft.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.compatibility.RemoveIn

/**
 * [RuleCatalogueRegistry] 的記憶體實作。來源丟出的失敗回報為 [RuleCatalogueResolution.ProviderFailed]，不冒充空目錄。
 *
 * @property failurePolicy 判斷來源丟出的失敗能否隔離。
 */
class RuleCatalogueRegistryImpl(
    private val failurePolicy: ExtensionFailurePolicy,
) : RuleCatalogueRegistry {
    /** 依註冊順序保存來源。 */
    private val providers = linkedMapOf<String, RuleCatalogueProvider>()

    /** 註冊規則的獨立快照。 */
    override val registrationKeys: Set<String> get() = providers.keys.toSet()

    /** 是否已完成註冊。 */
    override var isFrozen: Boolean = false
        private set

    /** 驗證來源識別碼並登記，重複註冊不覆蓋原來源。 */
    override fun register(provider: RuleCatalogueProvider) {
        check(!isFrozen) { "Rule catalogue registry is frozen" }
        NamespacedId.requireValid(provider.ruleModuleId) { "Invalid catalogue rule ID: ${provider.ruleModuleId}" }
        require(provider.ruleModuleId !in providers) { "Duplicate rule catalogue: ${provider.ruleModuleId}" }
        providers[provider.ruleModuleId] = provider
    }

    /**
     * 只向指定規則來源解析，保留實際配置與一般說明的區別。一般說明清除條目的不適用原因。
     *
     * 來源丟出可以隔離的失敗時回傳 [RuleCatalogueResolution.ProviderFailed]；其他失敗原樣往外傳。
     */
    override fun resolve(ruleModuleId: String, config: MahjongRuleConfig?): RuleCatalogueResolution {
        val provider = providers[ruleModuleId] ?: return RuleCatalogueResolution.MissingProvider
        return try {
            resolve(provider, config)
        } catch (cause: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
            RuleCatalogueResolution.ProviderFailed(cause)
        }
    }

    /**
     * 向 [provider] 解析目錄。
     *
     * @param provider 規則的目錄來源。
     * @param config 實際設定；一般說明時為 null。
     * @return 解析結果。
     */
    private fun resolve(provider: RuleCatalogueProvider, config: MahjongRuleConfig?): RuleCatalogueResolution {
        if (config != null) {
            val catalogue = provider.catalogue(config) ?: return RuleCatalogueResolution.UnsupportedConfig
            return RuleCatalogueResolution.Available(catalogue, usesDefaultConfig = false)
        }
        val catalogue = provider.catalogue(generalConfig(provider)) ?: return RuleCatalogueResolution.UnsupportedConfig
        val general = catalogue.copy(entries = catalogue.entries.map { it.copy(unavailableReasonTranslationKey = null) })
        return RuleCatalogueResolution.Available(general, usesDefaultConfig = true)
    }

    /**
     * 一般說明使用的規則設定。
     *
     * @param provider 規則的目錄來源。
     * @return 來源提供的預設設定。
     */
    @RemoveIn("0.5.0", "Use GameConfigPresentationDefinition.defaultRuleConfig and remove RuleCatalogueProvider.defaultRuleConfig.")
    @Suppress("DEPRECATION")
    private fun generalConfig(provider: RuleCatalogueProvider): MahjongRuleConfig = provider.defaultRuleConfig()

    /** 結束註冊階段。 */
    override fun freeze() {
        isFrozen = true
    }
}
