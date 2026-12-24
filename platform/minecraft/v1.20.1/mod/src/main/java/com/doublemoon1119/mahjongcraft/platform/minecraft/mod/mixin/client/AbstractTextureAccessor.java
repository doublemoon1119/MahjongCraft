package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 讓主題預覽在繪製期間暫時改用另一份圖片。 */
@Mixin(AbstractTexture.class)
public interface AbstractTextureAccessor {
    /**
     * 設定貼圖在繪圖系統中的編號。原本的圖片不會釋放，由呼叫端負責還原。
     *
     * @param id 編號。
     */
    @Accessor("id")
    void mahjongcraft$setId(int id);
}
