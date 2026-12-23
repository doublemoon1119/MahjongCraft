package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterPreview
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid

/** 女僕的角色外觀描述。只記錄模型，不記錄是哪一隻女僕。 */
internal object MaidCharacter {
    /** 角色、世界能力、入座資格與預覽能力共用的識別碼。 */
    val ID: String = MahjongCraftMetadata.id("touhou_little_maid/maid")

    /** 記錄女僕模型的參數。 */
    val MODEL_PARAMETER: String = MahjongCraftMetadata.id("touhou_little_maid/model")

    /** 車萬女僕自己的女僕名稱。 */
    private const val NAME_KEY = "entity.touhou_little_maid.maid"

    /** 沒有記錄模型的女僕，預覽時使用車萬女僕的預設模型。 */
    val DEFAULT: AiCharacterDefinition = definition(emptyMap())

    /**
     * 擷取女僕目前的外觀。
     *
     * @param maid 女僕。
     * @return 包含目前模型的角色描述。
     */
    fun of(maid: EntityMaid): AiCharacterDefinition = definition(mapOf(MODEL_PARAMETER to maid.modelId))

    /**
     * 建立角色描述。
     *
     * @param parameters 預覽用的參數。
     * @return 角色描述。
     */
    private fun definition(parameters: Map<String, String>): AiCharacterDefinition = AiCharacterDefinition(
        id = ID,
        nameKey = NAME_KEY,
        face = null,
        worldCapabilityId = ID,
        preview = AiCharacterPreview(ID, parameters),
    )
}
