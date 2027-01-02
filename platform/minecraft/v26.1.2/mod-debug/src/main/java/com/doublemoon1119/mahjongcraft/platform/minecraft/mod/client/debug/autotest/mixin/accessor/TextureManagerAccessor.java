package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin.accessor;

import java.util.Map;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 讀取已登記的貼圖。原版的讀取方法會替沒有登記的識別碼登記一張，不能用來查詢。 */
@Mixin(TextureManager.class)
public interface TextureManagerAccessor {
    /** 依識別碼登記的貼圖。 */
    @Accessor("byPath")
    Map<Identifier, AbstractTexture> mahjongcraft$getByPath();
}
