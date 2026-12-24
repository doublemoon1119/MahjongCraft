package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** 主題預覽的一頁。 */
internal sealed interface ThemePreviewPage {
    /** 頁名。 */
    val name: Component

    /** 這一頁用到的模型與圖片。 */
    val content: ThemePreviewContent

    /**
     * 畫面與 HUD 的一頁。
     *
     * @property sample 這一頁的範例。
     */
    data class Interface(
        val sample: InterfacePreviewSample,
        override val content: ThemePreviewContent,
    ) : ThemePreviewPage {
        override val name: Component = Component.translatable(sample.translationKey)
    }

    /**
     * 可以拖動旋轉的場景。
     *
     * @property scene 場景。
     */
    data class Scene(
        override val name: Component,
        override val content: ThemePreviewContent,
        val scene: GuideScene,
    ) : ThemePreviewPage

    /**
     * 排成格子的物品圖示。
     *
     * @property stacks 要畫出的物品，由左到右、由上到下。
     */
    data class Items(
        override val name: Component,
        override val content: ThemePreviewContent,
        val stacks: List<ItemStack>,
    ) : ThemePreviewPage
}
