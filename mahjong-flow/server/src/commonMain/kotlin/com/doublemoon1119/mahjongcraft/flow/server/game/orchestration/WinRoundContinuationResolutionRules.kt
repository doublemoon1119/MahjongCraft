package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/** 判定順序：優先序由高到低，同優先序依完整登記鍵。 */
internal val resolutionOrder: Comparator<WinRoundContinuationResolver> =
    compareByDescending<WinRoundContinuationResolver> { it.priority }.thenBy { it.registrationKey() }

/**
 * 完整登記鍵，供快照、診斷與同優先序排序使用。
 *
 * @receiver resolver。
 * @return `ruleModuleId/resolverId`。
 */
internal fun WinRoundContinuationResolver.registrationKey(): String = "$ruleModuleId/$id"

/**
 * 確認 [resolver] 可以加入 [existing]：兩個 ID 都是命名空間格式，且同一規則模組內沒有相同的 resolver ID。
 *
 * @param resolver 要加入的 resolver。
 * @param existing 已加入的 resolver。
 * @throws IllegalArgumentException 格式不符或重複時拋出。
 */
internal fun requireRegistrable(resolver: WinRoundContinuationResolver, existing: Collection<WinRoundContinuationResolver>) {
    NamespacedId.requireValid(resolver.ruleModuleId) { "Rule module ID must be namespaced: ${resolver.ruleModuleId}" }
    NamespacedId.requireValid(resolver.id) { "Resolver ID must be namespaced: ${resolver.id}" }
    require(existing.none { it.id == resolver.id && it.ruleModuleId == resolver.ruleModuleId }) {
        "Win round continuation resolver already registered: ${resolver.registrationKey()}"
    }
}

/**
 * 依判定順序判定 [ruleModule] 的 resolver，第一個非 null 的結果生效。
 *
 * @param ordered 已依 [resolutionOrder] 排序的 resolver。
 * @param context 胡牌即時結算後的流程情境。
 * @param ruleModule 目前對局使用的規則模組。
 * @return 第一個成立的後續決策。沒有 resolver 成立時為 [WinRoundDirective.EndRound]。
 */
internal fun resolveInOrder(
    ordered: List<WinRoundContinuationResolver>,
    context: WinRoundContinuationContext,
    ruleModule: MahjongRuleModule<*>,
): WinRoundDirective = ordered.asSequence()
    .filter { it.ruleModuleId == ruleModule.id }
    .mapNotNull { it.resolve(context, ruleModule) }
    .firstOrNull() ?: WinRoundDirective.EndRound
