package com.doublemoon1119.mahjongcraft.platform.minecraft.extension

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSourceContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSourceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.RoomMemberAppearanceContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.RoomMemberAppearanceSourceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerPortraitSourceProviderException
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerPortraitSourceRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomMemberAppearanceSourceProviderException
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomMemberAppearanceSourceRegistryImpl
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證兩種外觀來源使用相同的失敗分類：取消例外算來源錯誤，致命錯誤原樣往外丟。 */
class AppearanceProviderFailureTest {
    /** 來源錯誤（包含來源丟出的取消例外）帶上可診斷的提供者身分，並保留原始原因。 */
    @Test
    fun `provider failures retain their diagnostic cause`() {
        for (failure in listOf(IllegalStateException("Provider failed"), CancellationException("Cancelled provider"))) {
            val portrait = PlayerPortraitSourceRegistryImpl(failurePolicy = ExtensionFailurePolicy.Default)
            portrait.register(PlayerPortraitSourceDefinition("example:portrait", provider = { throw failure }))
            val appearance = RoomMemberAppearanceSourceRegistryImpl(failurePolicy = ExtensionFailurePolicy.Default)
            appearance.register(RoomMemberAppearanceSourceDefinition("example:appearance", provider = { throw failure }))
            val id = Uuid.random()

            assertSame(failure, assertFailsWith<PlayerPortraitSourceProviderException> { portrait.resolve(PlayerPortraitSourceContext(id, false)) }.cause)
            assertSame(failure, assertFailsWith<RoomMemberAppearanceSourceProviderException> { appearance.resolve(RoomMemberAppearanceContext(id, false)) }.cause)
        }
    }

    /** 致命錯誤原樣外傳，不被轉成可恢復的來源失敗。 */
    @Test
    fun `fatal provider errors propagate unchanged`() {
        val failure = AssertionError("Fatal provider")
        val portrait = PlayerPortraitSourceRegistryImpl(failurePolicy = ExtensionFailurePolicy.Default)
        portrait.register(PlayerPortraitSourceDefinition("example:portrait", provider = { throw failure }))
        val appearance = RoomMemberAppearanceSourceRegistryImpl(failurePolicy = ExtensionFailurePolicy.Default)
        appearance.register(RoomMemberAppearanceSourceDefinition("example:appearance", provider = { throw failure }))
        val id = Uuid.random()
        assertSame(failure, assertFailsWith<Throwable> { portrait.resolve(PlayerPortraitSourceContext(id, false)) })
        assertSame(failure, assertFailsWith<Throwable> { appearance.resolve(RoomMemberAppearanceContext(id, false)) })
    }
}
