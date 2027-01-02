package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import net.minecraft.core.component.DataComponents
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.test.Test
import kotlin.test.assertEquals

/** 還沒載入過世界時，物品堆疊也能建立並找到模型。 */
class UnloadedItemComponentsTest {
    @Test
    fun `an item stack can be created and drawn before a world is loaded`() {
        MinecraftTestBootstrap.ensure()
        UnloadedItemComponents.ensureDrawable()
        assertEquals(Identifier.withDefaultNamespace("barrier"), ItemStack(Items.BARRIER).get(DataComponents.ITEM_MODEL))
    }
}
