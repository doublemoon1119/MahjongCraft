package com.doublemoon1119.mahjongcraft.extension

import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId

/**
 * 將 extension 登記至 runtime 實際使用的 registry，完成後凍結所有 registry。
 */
object MahjongExtensionBootstrap {
    /**
     * 先登記 [builtIn]，再依 [extensions] 順序登記，全部成功後凍結 registry。
     *
     * - 呼叫前已存在的登記，以及 [builtIn] 的登記，視為內建登記。
     * - 之後每個 extension 新增的登記，歸在該 extension 名下。
     *
     * @param extensions 依此順序執行登記回呼的 extension 集合。
     * @param registries extension 要使用並在成功後凍結的 core registry 集合。
     * @param builtIn 不屬於任何規則的內建整合，沒有時為 null。
     * @param failurePolicy 判斷登記回呼丟出的失敗能否包成帶擴充識別碼的註冊例外。無法隔離的失敗原樣往外傳。
     * @return 依來源分組的所有登記：內建登記在前，接著依 [extensions] 順序排列每個 extension。
     * @throws MahjongExtensionRegistrationException 若任一 extension 註冊失敗。
     */
    fun registerAndFreeze(
        extensions: Iterable<MahjongExtension>,
        registries: CoreExtensionRegistries,
        builtIn: MahjongExtension? = null,
        failurePolicy: ExtensionFailurePolicy,
    ): List<ExtensionRegistrationSource> {
        val registeredExtensionIds = mutableSetOf<String>()
        builtIn?.let { register(it, registries, registeredExtensionIds, failurePolicy) }
        var snapshot = registries.registrationSnapshot()
        val sources = mutableListOf(ExtensionRegistrationSource(extensionId = null, categories = snapshot.toCategories()))
        extensions.forEach { extension ->
            register(extension, registries, registeredExtensionIds, failurePolicy)
            val after = registries.registrationSnapshot()
            sources += ExtensionRegistrationSource(extensionId = extension.id, categories = snapshot.additionsSince(after))
            snapshot = after
        }

        registries.freezeAll()
        return sources
    }

    /**
     * 檢查 [extension] 的 ID 尚未使用後，依固定順序呼叫它的所有登記回呼。
     *
     * @param extension 要執行登記回呼的 extension。
     * @param registries 提供給 extension 回呼使用的 core registry 集合。
     * @param registeredExtensionIds 已使用的 extension ID 集合；目前 ID 通過檢查後會立即加入此集合。
     * @param failurePolicy 判斷登記回呼丟出的失敗能否包成帶擴充識別碼的註冊例外；無法隔離的失敗原樣往外傳。
     */
    private fun register(
        extension: MahjongExtension,
        registries: CoreExtensionRegistries,
        registeredExtensionIds: MutableSet<String>,
        failurePolicy: ExtensionFailurePolicy,
    ) {
        try {
            NamespacedId.requireValid(extension.id) {
                "Mahjong extension ID must be a valid namespaced ID: ${extension.id}"
            }
            if (!registeredExtensionIds.add(extension.id)) {
                throw IllegalArgumentException("Duplicate Mahjong extension id: ${extension.id}")
            }
            extension.registerRuleModules(registries.moduleRegistry)
            extension.registerTileTypes(registries.tileTypeRegistry)
            extension.registerComponents(registries.componentRegistry)
            extension.registerNetworkDtos(registries.networkRegistries)
            extension.registerPersistenceDtos(registries.persistenceRegistries)
            extension.registerWinCelebrationCueResolvers(registries.winCelebrationCueResolverRegistry)
            extension.registerGameActionAiHandlers(registries.gameActionAiRegistry)
            extension.registerAiStrategies(registries.aiStrategyRegistry)
            extension.registerOpponentModels(registries.opponentModelRegistry)
            extension.registerGameActionCommandFactories(registries.gameActionCommandFactoryRegistry)
            extension.registerGameCommandHandlers(registries.gameCommandRegistry)
            extension.registerPostReactionRoundOutcomeResolvers(registries.postReactionRoundOutcomeResolverRegistry)
            extension.registerPostActionExhaustiveDrawResolvers(registries.postActionExhaustiveDrawResolverRegistry)
            extension.registerRuleDecisionResolvers(registries.ruleDecisionResolverRegistry)
            extension.registerWinRoundContinuationResolvers(registries.winRoundContinuationResolverRegistry)
            extension.registerWinSettlementDetailResolvers(registries.winSettlementDetailResolverRegistry)
            extension.registerGameEventPublicMarkerResolvers(registries.gameEventPublicMarkerResolverRegistry)
        } catch (cause: Throwable) {
            if (!failurePolicy.isIsolatable(cause)) throw cause
            throw MahjongExtensionRegistrationException(extension.id, cause)
        }
    }
}
