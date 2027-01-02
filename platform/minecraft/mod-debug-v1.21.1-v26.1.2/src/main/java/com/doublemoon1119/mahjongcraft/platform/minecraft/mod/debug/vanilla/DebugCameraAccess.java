package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

/** 自動測試擷取時讀寫鏡頭的眼高，由鏡頭的 mixin 實作。 */
public interface DebugCameraAccess {
    /** @return 這一刻的眼高。 */
    float mahjongcraft$eyeHeight();

    /**
     * 把這一刻與上一刻的眼高都設成 {@code height}，畫面不再在兩者之間補間。
     *
     * @param height 眼高。
     */
    void mahjongcraft$setEyeHeight(float height);
}
