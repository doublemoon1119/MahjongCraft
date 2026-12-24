package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinRoundContinuationResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.game.step.ResolvedWinContinuation
import com.doublemoon1119.mahjongcraft.flow.server.game.step.registrationKey
import com.doublemoon1119.mahjongcraft.flow.server.game.step.requireRegistrable
import com.doublemoon1119.mahjongcraft.flow.server.game.step.resolutionOrder
import com.doublemoon1119.mahjongcraft.flow.server.game.step.resolveInOrder
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 啟動時收集擴充登記的胡牌後續判定，完成後凍結。擴充只透過 [WinRoundContinuationResolverRegistrar] 登記。
 *
 * - 凍結後才可呼叫 [resolve]。
 * - 沒有適用的判定結果時回傳 [WinRoundDirective.EndRound]。
 */
class WinRoundContinuationResolverRegistry :
    WinRoundContinuationResolverRegistrar,
    WinRoundContinuationResolution {
    /** 尚未凍結的 resolver 集合。 */
    private val resolvers = mutableListOf<WinRoundContinuationResolver>()

    /** 是否已禁止後續註冊。 */
    private var frozen = false

    /** 目前已登記 resolver 的完整身分快照，格式為 `ruleModuleId/resolverId`。 */
    override val registrationKeys: Set<String> get() = resolvers.mapTo(mutableSetOf()) { it.registrationKey() }

    /**
     * 登記 resolver。同一規則模組內的 resolver ID 不得重複，不同規則模組可使用相同 ID。
     * 註冊表凍結後不可登記。
     *
     * @param resolver 要登記的胡牌後續判定器。
     */
    override fun register(resolver: WinRoundContinuationResolver) {
        check(!frozen) { "Win round continuation resolver registry is frozen" }
        requireRegistrable(resolver, resolvers)
        resolvers += resolver
    }

    /** 凍結註冊表並依優先序、ID 固定判定順序。重複呼叫不改變結果。 */
    fun freeze() {
        if (frozen) return
        resolvers.sortWith(resolutionOrder)
        frozen = true
    }

    override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): ResolvedWinContinuation {
        check(frozen) { "Win round continuation resolver registry must be frozen before use" }
        return resolveInOrder(resolvers, context, ruleModule)
    }

    /**
     * 凍結後的全部 resolver，依判定順序。
     *
     * @return resolver 清單的快照。
     * @throws IllegalStateException 尚未凍結時拋出。
     */
    internal fun frozenResolvers(): List<WinRoundContinuationResolver> {
        check(frozen) { "Win round continuation resolver registry must be frozen before use" }
        return resolvers.toList()
    }
}
