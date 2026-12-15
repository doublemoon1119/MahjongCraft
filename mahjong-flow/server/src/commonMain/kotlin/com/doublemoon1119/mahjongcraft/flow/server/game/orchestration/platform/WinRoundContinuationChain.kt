package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.requireRegistrable
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.resolutionOrder
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.resolveInOrder
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 擴充登記的 resolver 加上一組額外 resolver 組成的凍結判定，判定規則與 [WinRoundContinuationResolverRegistry] 相同。
 *
 * 供 MahjongCraft 模組之間共用，例如每次開啟存檔時加上只屬於那次的 resolver；不屬於擴充 API。
 *
 * @property ordered 依判定順序排列的全部 resolver。
 */
@MahjongCraftPlatformApi
class WinRoundContinuationChain private constructor(private val ordered: List<WinRoundContinuationResolver>) : WinRoundContinuationResolution {
    override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective = resolveInOrder(ordered, context, ruleModule)

    /** 建立判定的入口。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 以已凍結的 [registry] 加上 [additional] 建立判定。
         *
         * @param registry 已凍結的擴充登記。
         * @param additional 額外的 resolver。與登記的 resolver 一樣檢查命名空間格式與重複。
         * @return 凍結的判定。
         * @throws IllegalArgumentException [additional] 的規則模組 ID 或 resolver ID 格式不符，或同一模組內的 resolver ID
         *   與已登記或彼此重複時拋出；重複時訊息帶完整登記鍵。
         * @throws IllegalStateException [registry] 尚未凍結時拋出。
         */
        fun of(registry: WinRoundContinuationResolverRegistry, additional: List<WinRoundContinuationResolver>): WinRoundContinuationChain {
            val all = registry.frozenResolvers().toMutableList()
            additional.forEach { resolver ->
                requireRegistrable(resolver, all)
                all += resolver
            }
            return WinRoundContinuationChain(all.sortedWith(resolutionOrder))
        }
    }
}
