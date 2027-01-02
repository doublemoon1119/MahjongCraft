package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationSnapshot
import com.doublemoon1119.mahjongcraft.extension.ExtensionRegistrationSnapshotCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.AiCharacterPreviewRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.ExtensionRegistrationCategoryIds
import net.minecraft.client.multiplayer.ClientLevel

/** 客戶端自己的預覽登記表，凍結前不執行任何工廠。 */
internal class ClientAiCharacterPreviewRegistry : AiCharacterPreviewRegistrar {
    /** 依完整 ID 保存能力。 */
    private val entries = linkedMapOf<String, AiCharacterPreviewDefinition>()

    override val registrationKeys: Set<String> get() = entries.keys.toSet()

    override var isFrozen: Boolean = false
        private set

    override fun register(definition: AiCharacterPreviewDefinition) {
        check(!isFrozen) { "Character preview registry is frozen" }
        require(definition.id !in entries) { "Duplicate character preview capability: ${definition.id}" }
        entries[definition.id] = definition
    }

    /**
     * 查詢已登記能力，不在此處執行工廠。
     *
     * @param id 完整識別碼。
     * @return 登記定義，沒有時為 null。
     */
    fun find(id: String): AiCharacterPreviewDefinition? = entries[id]

    /**
     * 由公開參數建立獨立備援。違約返回本人時不呼叫可能影響本人的 close。
     *
     * @param world 繪製環境。
     * @param character 提供者自行解讀的公開外觀描述。
     * @return 經檢查的預覽 handle，能力不可用時為 null。
     */
    fun create(world: ClientLevel, character: AiCharacterDefinition): AiCharacterPreviewHandle? {
        val capability = character.preview?.capabilityId ?: return null
        val provider = find(capability)?.provider ?: return null
        val handle = provider.create(world, character) ?: return null
        val entity = handle.entity
        check(entity.level() === world && world.getEntity(entity.id) !== entity) { "Preview factory returned a live world entity" }
        try {
            check(!entity.isPassenger && !entity.isVehicle) { "Preview entity must be independent" }
            check(entity.bbHeight.isFinite() && entity.bbWidth.isFinite() && entity.bbHeight > 0f && entity.bbWidth > 0f && entity.bbHeight <= 128f && entity.bbWidth <= 128f) { "Invalid preview dimensions" }
        } catch (cause: Throwable) {
            try {
                handle.close()
            } catch (cleanup: Throwable) {
                if (cleanup !== cause) cause.addSuppressed(cleanup)
            }
            throw cause
        }
        return handle
    }

    /**
     * 沿既有登記報告格式捕捉獨立快照，不執行模型工廠。
     *
     * @return 可比較來源增量的登記快照。
     */
    fun registrationSnapshot(): ExtensionRegistrationSnapshot = ExtensionRegistrationSnapshot(
        categories = listOf(ExtensionRegistrationSnapshotCategory(ExtensionRegistrationCategoryIds.AI_CHARACTER_PREVIEW, "AI Character Preview", registrationKeys)),
    )

    /** 全部回呼成功後結束登記。 */
    fun freeze() {
        isFrozen = true
    }
}
