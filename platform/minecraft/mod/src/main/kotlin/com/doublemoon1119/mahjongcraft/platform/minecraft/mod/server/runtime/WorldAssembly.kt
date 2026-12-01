package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import org.koin.core.scope.Scope
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.reflect.KClass

/**
 * 組裝一次開啟存檔期間，向這次存檔的容器取物件的受限入口。
 *
 * - 只在組裝期間有效；組裝結束後再取物件時拋出 [IllegalStateException]。
 * - 取得的物件屬於這次開啟的存檔，使用者自行保存需要的物件，執行時不再取。
 *
 * @property scope 這次開啟的 Koin scope。
 */
@MahjongCraftInternalApi
class WorldAssembly internal constructor(private val scope: Scope) {
    /** 是否已經結束組裝。 */
    private val closed = AtomicBoolean(false)

    /**
     * 取得這次存檔的物件。
     *
     * @param T 物件型別。
     * @param type 物件型別。
     * @return 這次存檔的物件。
     * @throws IllegalStateException 組裝已經結束時拋出。
     */
    fun <T : Any> get(type: KClass<T>): T {
        check(!closed.get()) { "The world assembly has finished; keep the objects taken during assembly instead" }
        return scope.get(type)
    }

    /** 結束組裝，之後的 [get] 拋出例外。 */
    internal fun close() {
        closed.set(true)
    }
}

/**
 * 取得這次存檔的物件。
 *
 * @param T 物件型別。
 * @return 這次存檔的物件。
 * @throws IllegalStateException 組裝已經結束時拋出。
 */
@MahjongCraftInternalApi
inline fun <reified T : Any> WorldAssembly.get(): T = get(T::class)
