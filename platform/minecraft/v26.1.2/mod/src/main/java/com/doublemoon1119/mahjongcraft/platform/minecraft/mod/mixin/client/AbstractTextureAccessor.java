package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 讓主題預覽在繪製期間暫時改用另一份圖片。原本的圖片不會釋放，由呼叫端負責還原。 */
@Mixin(AbstractTexture.class)
public interface AbstractTextureAccessor {
    /**
     * 設定圖片內容。
     *
     * @param texture 圖片內容。
     */
    @Accessor("texture")
    void mahjongcraft$setTexture(GpuTexture texture);

    /**
     * 設定供繪製使用的圖片內容。
     *
     * @param view 供繪製使用的圖片內容。
     */
    @Accessor("textureView")
    void mahjongcraft$setTextureView(GpuTextureView view);
}
