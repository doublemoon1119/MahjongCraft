package com.doublemoon1119.mahjongcraft.flow.common.game.service

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationWinner
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult

/**
 * [WinCelebrationCueResolverRegistry] 的記憶體實作。
 *
 * 解析器的可隔離失敗不影響和牌：回報給 [failureReporter]，結果改為空清單。回傳的理由 ID 不符合
 * [WinCelebrationWinner.requireValidCueIds] 也算解析器失敗。解析器同步呼叫，它丟出的取消例外
 * 也算解析器失敗。[failurePolicy] 不隔離的失敗原樣往外傳，不回報。
 *
 * @property failurePolicy 判斷解析器丟出的失敗能否隔離。
 * @property failureReporter 接收已隔離的解析失敗。
 */
class WinCelebrationCueResolverRegistryImpl(
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureReporter: WinCelebrationCueFailureReporter,
) : WinCelebrationCueResolverRegistry {
    /** 依規則模組 ID 登記的胡牌展示理由 resolver。 */
    private val resolvers = mutableMapOf<String, WinCelebrationCueResolver>()

    /** registry 是否已凍結並禁止新增 resolver。 */
    private var frozen = false

    override val registrationKeys: Set<String> get() = resolvers.keys.toSet()

    override fun register(definition: WinCelebrationCueResolverDefinition) {
        check(!frozen) { "Win celebration cue resolver registry is frozen" }
        NamespacedId.requireValid(definition.ruleModuleId) { "Rule module ID must be namespaced: ${definition.ruleModuleId}" }
        require(definition.ruleModuleId !in resolvers) { "Duplicate win celebration cue resolver: ${definition.ruleModuleId}" }
        resolvers[definition.ruleModuleId] = definition.resolver
    }

    override fun freeze() {
        frozen = true
    }

    override fun resolve(ruleModuleId: String, result: HandValueResult): List<String> {
        val resolver = resolvers[ruleModuleId] ?: return emptyList()
        return try {
            resolver.resolve(result).toList().also(WinCelebrationWinner::requireValidCueIds)
        } catch (cause: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
            try {
                failureReporter.cuesFailed(ruleModuleId, cause)
            } catch (reportFailure: Throwable) {
                if (!failurePolicy.isIsolatableInSynchronousCall(reportFailure)) throw reportFailure
            }
            emptyList()
        }
    }
}
