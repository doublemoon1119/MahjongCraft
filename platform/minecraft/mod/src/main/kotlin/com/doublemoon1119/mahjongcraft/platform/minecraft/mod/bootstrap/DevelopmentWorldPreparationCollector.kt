@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.DevelopmentWorldPreparation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldScopeSource
import kotlin.reflect.KClass

/**
 * 開發工具準備一次開啟的存檔時使用的入口。[close] 之後的登記與提供都拋出例外。
 *
 * - 解析器先收集起來；格式與重複的檢查在組成判定時進行，與擴充登記的解析器一起檢查。
 * - 提供的物件直接寫進這次開啟的 [WorldScopeSource]。
 *
 * @property source 這次開啟的 scope 來源物件。
 */
internal class DevelopmentWorldPreparationCollector(private val source: WorldScopeSource) : DevelopmentWorldPreparation {
    /** 收到的胡牌後續解析器，依登記順序。 */
    private val winRoundContinuations = mutableListOf<WinRoundContinuationResolver>()

    /** 是否已經停止收集。 */
    private var closed = false

    /** @return 收到的胡牌後續解析器，依登記順序。 */
    val collected: List<WinRoundContinuationResolver> get() = winRoundContinuations.toList()

    override fun addWinRoundContinuation(resolver: WinRoundContinuationResolver) {
        checkOpen()
        winRoundContinuations += resolver
    }

    override fun <T : Any> provide(type: KClass<T>, instance: T) {
        checkOpen()
        source.prepare(type, instance)
    }

    /** 停止收集。 */
    fun close() {
        closed = true
    }

    /**
     * 確認準備尚未結束。
     *
     * @throws IllegalStateException 準備已經結束時拋出。
     */
    private fun checkOpen() {
        check(!closed) { "A world can only be prepared while it is being opened" }
    }
}
