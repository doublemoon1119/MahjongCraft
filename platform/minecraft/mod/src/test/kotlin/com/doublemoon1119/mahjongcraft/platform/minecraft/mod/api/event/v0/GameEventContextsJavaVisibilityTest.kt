package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.event.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.GameEventContext
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證原生轉換 facade 的 Java 對外邊界。 */
class GameEventContextsJavaVisibilityTest {
    /** Java 可透過靜態 facade 取得目前事件所屬的伺服器。 */
    @Test
    fun `server facade is exposed as a static Java method`() {
        val method = GameEventContexts::class.java.getDeclaredMethod("server", GameEventContext::class.java)

        assertTrue(Modifier.isStatic(method.modifiers))
        assertTrue(Modifier.isPublic(method.modifiers))
    }

    /** session 生命週期的內部安裝與清除方法不會成為 Java 可呼叫 API。 */
    @Test
    fun `session lifecycle methods are hidden from Java`() {
        val lifecycleMethods = GameEventContexts::class.java.declaredMethods.filter { method ->
            method.name.startsWith("install") || method.name.startsWith("clear")
        }

        assertEquals(2, lifecycleMethods.size)
        assertTrue(lifecycleMethods.all { method -> method.isSynthetic })
    }
}
