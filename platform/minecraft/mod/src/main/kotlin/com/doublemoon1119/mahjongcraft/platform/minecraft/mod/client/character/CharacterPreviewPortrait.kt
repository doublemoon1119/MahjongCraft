package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion
import org.joml.Matrix4f

/** 角色頭像圖片的大小與範圍。 */
internal object CharacterPreviewPortrait {
    /** 頭像圖片的邊長，單位為像素。模型依這個大小的畫布擺放。 */
    const val SIZE: Int = 128

    /**
     * 把頭像範圍放大到整張圖片的投影。
     *
     * @param region 模型畫布上要當頭像的範圍。null 表示整張畫布。
     * @return 投影矩陣。
     */
    fun projection(region: AiCharacterPreviewRegion?): Matrix4f = Matrix4f().setOrtho(
        (region?.left ?: 0f) * SIZE,
        (region?.right ?: 1f) * SIZE,
        (region?.bottom ?: 1f) * SIZE,
        (region?.top ?: 0f) * SIZE,
        -1000f,
        1000f,
    )
}
