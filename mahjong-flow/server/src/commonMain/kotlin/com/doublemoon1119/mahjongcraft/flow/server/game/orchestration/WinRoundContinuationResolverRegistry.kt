package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.WinRoundContinuationResolverRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 可於 bootstrap 登記、完成後凍結的 win round continuation resolver registry。擴充只透過 [WinRoundContinuationResolverRegistrar] 登記。
 *
 * 未替某規則模組登記任何 resolver 時，[resolve] 固定回傳 [WinRoundDirective.EndRound]：沒有登記
 * resolver 的規則，胡牌後一律立即結束本局。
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

    override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective {
        check(frozen) { "Win round continuation resolver registry must be frozen before use" }
        return resolveInOrder(resolvers, context, ruleModule)
    }

    /**
     * 凍結後的全部 resolver，依判定順序。
     *
     * @return 不會再改變的 resolver 清單。
     */
    internal fun frozenResolvers(): List<WinRoundContinuationResolver> {
        check(frozen) { "Win round continuation resolver registry must be frozen before use" }
        return resolvers.toList()
    }
}
