package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.figure.FadedRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 在原版這一幀要畫的實體上，另外記下要以多少不透明度畫出。 */
@Mixin(EntityRenderState.class)
public abstract class EntityRenderStateMixin implements FadedRenderState {
    /** 不透明度，1 表示照原版繪製。 */
    @Unique private float mahjongcraft$opacity = 1f;

    @Override
    public float mahjongcraftOpacity() {
        return mahjongcraft$opacity;
    }

    @Override
    public void mahjongcraftSetOpacity(float opacity) {
        mahjongcraft$opacity = opacity;
    }
}
