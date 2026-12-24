package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import net.minecraft.network.chat.Component

/** 主題預覽的一頁。 */
internal sealed interface ThemePreviewPage {
    /** 頁名。 */
    val name: Component

    /**
     * 畫面與 HUD 的一頁。
     *
     * @property sample 這一頁的範例。
     */
    data class Interface(val sample: InterfacePreviewSample) : ThemePreviewPage {
        override val name: Component = Component.translatable(sample.translationKey)
    }

    /**
     * 可以拖動旋轉的場景。
     *
     * @property content 場景用到的模型與圖片。
     * @property scene 場景。
     */
    data class Scene(
        override val name: Component,
        val content: ThemePreviewContent,
        val scene: GuideScene,
    ) : ThemePreviewPage
}
