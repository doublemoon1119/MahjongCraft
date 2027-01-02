package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugCameraAccess;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** 擷取時把鏡頭的眼高直接設成鏡頭實體的眼高，見 {@link DebugCameraAccess}。 */
@Mixin(Camera.class)
public abstract class CameraEyeHeightMixin implements DebugCameraAccess {
    /** 這一刻的眼高。 */
    @Shadow
    private float eyeHeight;

    /** 上一刻的眼高。 */
    @Shadow
    private float eyeHeightOld;

    @Override
    public float mahjongcraft$eyeHeight() {
        return eyeHeight;
    }

    @Override
    public void mahjongcraft$setEyeHeight(float height) {
        eyeHeight = height;
        eyeHeightOld = height;
    }
}
