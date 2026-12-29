package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion

/**
 * 決定女僕頭像要框住模型的哪個範圍：頭部到肩膀。
 *
 * 女僕的模型可以替換，有些比一般女僕矮很多，例如人偶。眼睛高度不隨模型改變，因此模型較矮時縮小範圍並往下移。
 */
internal object MaidPortrait {
    /** 量模型高度時左右各看多寬，單位為格。涵蓋頭部，不含翅膀。 */
    const val HEAD_HALF_WIDTH: Float = 0.25f

    /** 一般體型的女僕從腳底到頭頂的高度，不含頭飾，單位為格。 */
    private const val STANDARD_MODEL_HEIGHT = 1.625f

    /** 模型再矮，也只當作一般體型的這個比例。 */
    private const val MINIMUM_MODEL_SCALE = 0.2f

    /** 範圍上緣比眼睛高多少，單位為格。留出頭髮與較小的頭飾。 */
    private const val SPACE_ABOVE_EYES = 0.42f

    /** 範圍的邊長，單位為格。 */
    private const val SIDE = 0.8f

    /** 預覽圖片中，腳底位於圖片高度的這個比例。 */
    private const val FEET = 0.9f

    /** 預覽圖片中，實體碰撞箱的長邊占圖片的這個比例。 */
    private const val ENTITY_SHARE = 0.8f

    /**
     * 女僕頭部在預覽圖片中的範圍。
     *
     * @param canvasSize 實體碰撞箱的長邊，單位為格。預覽圖片依它決定模型大小。
     * @param eyeHeight 實體的眼睛高度，單位為格。
     * @param modelHeight 模型實際畫出的高度，單位為格。不知道時為 null。
     * @return 正方形的頭像範圍，超出圖片上緣的部分往下移。
     */
    fun region(canvasSize: Float, eyeHeight: Float, modelHeight: Float?): AiCharacterPreviewRegion {
        val modelScale = ((modelHeight ?: STANDARD_MODEL_HEIGHT) / STANDARD_MODEL_HEIGHT).coerceIn(MINIMUM_MODEL_SCALE, 1f)
        val block = ENTITY_SHARE / canvasSize * modelScale
        // 矮的模型頭部占的比例較大，範圍不跟著高度等比例縮小，才不會切到下巴。
        val side = SIDE * ENTITY_SHARE / canvasSize * (1f + modelScale) / 2f
        val top = (FEET - (eyeHeight + SPACE_ABOVE_EYES) * block).coerceIn(0f, 1f - side)
        return AiCharacterPreviewRegion(left = 0.5f - side / 2f, top = top, right = 0.5f + side / 2f, bottom = top + side)
    }
}
