package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.event.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.GameEventContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證事件情境綁定只由安裝它的 session 解除，不會清掉之後安裝的綁定。 */
class GameEventContextsRegistrationTest {
    /** 測試用的事件情境。建立入口只對平台內部開放，以反射建立。 */
    private val context: GameEventContext = GameEventContext::class.java.declaredConstructors
        .single { it.parameterCount == 2 }
        .apply { isAccessible = true }
        .newInstance(null, Uuid.random()) as GameEventContext

    /** 測試結束後解除留下的綁定。 */
    private val installed = mutableListOf<GameEventContexts.Binding>()

    /** 解除這個測試安裝的綁定，不影響其他測試。 */
    @AfterTest
    fun clearInstalled() {
        installed.forEach(GameEventContexts::clear)
    }

    /** 舊 session 晚到的解除不影響新 session 的綁定；新 session 解除自己的綁定後不再轉換。 */
    @Test
    fun `a late clear of an old binding keeps the newer one`() {
        val oldServer = WorldRuntimeTestSupport.server()
        val newServer = WorldRuntimeTestSupport.server()
        val old = GameEventContexts.install({ oldServer }) { true }.also(installed::add)
        val current = GameEventContexts.install({ newServer }) { true }.also(installed::add)

        GameEventContexts.clear(old)

        assertSame(newServer, GameEventContexts.server(context))
        GameEventContexts.clear(current)
        assertFailsWith<IllegalStateException> { GameEventContexts.server(context) }
    }
}
