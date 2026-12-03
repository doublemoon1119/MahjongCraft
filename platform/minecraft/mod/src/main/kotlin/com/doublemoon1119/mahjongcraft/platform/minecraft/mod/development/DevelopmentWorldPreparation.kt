package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldScopeSource
import kotlin.reflect.KClass

/**
 * 開發工具準備一次開啟的存檔的入口，只在 [MahjongCraftDevelopmentEntrypoint.prepareWorld] 執行期間有效。
 *
 * - 登記的解析器只用於這次存檔，與擴充登記的解析器依相同規則檢查與排序。
 * - 提供的物件寫進這次開啟的 [WorldScopeSource]；開發工具的 Koin 模組在存檔 scope 中以型別化定義讀取它，讓解析器與其他存檔服務
 *   使用同一個實例。
 */
@MahjongCraftInternalApi
interface DevelopmentWorldPreparation {
    /**
     * 登記這次存檔的胡牌後續解析器。
     *
     * @param resolver 解析器，建立時就綁定這次存檔的狀態。
     * @throws IllegalStateException [MahjongCraftDevelopmentEntrypoint.prepareWorld] 已經結束時拋出。
     */
    fun addWinRoundContinuation(resolver: WinRoundContinuationResolver)

    /**
     * 提供這次存檔的物件。
     *
     * @param T 物件型別。
     * @param type 物件型別；同一個型別只能提供一次。
     * @param instance 物件。
     * @throws IllegalStateException [MahjongCraftDevelopmentEntrypoint.prepareWorld] 已經結束，或這個型別已經提供過時拋出。
     */
    fun <T : Any> provide(type: KClass<T>, instance: T)
}

/**
 * 提供這次存檔的物件。
 *
 * @param T 物件型別；同一個型別只能提供一次。
 * @param instance 物件。
 * @throws IllegalStateException 準備已經結束，或這個型別已經提供過時拋出。
 */
@MahjongCraftInternalApi
inline fun <reified T : Any> DevelopmentWorldPreparation.provide(instance: T) = provide(T::class, instance)
