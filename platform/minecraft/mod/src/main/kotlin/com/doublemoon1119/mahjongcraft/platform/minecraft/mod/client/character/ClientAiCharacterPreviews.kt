package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.preview.PreviewFailureLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.preview.PreviewRetries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 客戶端直接模型預覽與小型頭像圖片，工廠只在有界 tick 工作中執行。
 *
 * @property registry 客戶端自己的能力登記，也負責建立獨立模型。
 * @property renderer 頭像擷取。
 * @param failures 擴充錯誤的隔離規則。
 * @property platform 確認只在用戶端初始化的載入器資訊。
 */
internal class ClientAiCharacterPreviews(
    private val registry: ClientAiCharacterPreviewRegistry,
    private val renderer: NativeCharacterPreviewRenderer,
    failures: ExtensionFailurePolicy,
    private val platform: LoaderPlatform,
) {
    /** 最多 64 張 128×128 圖片，不保存模型實體。 */
    private val cache = CharacterPreviewCache<AiCharacterDefinition, CharacterPreviewImage>(64)

    /** 備援模型使用同一套有界資源快取，工廠不在繪製回呼中執行。 */
    private val models = CharacterPreviewCache<AiCharacterDefinition, PreviewModel>(64)

    /** 本人繪製失敗後暫停重試，不妨礙提供者備援。 */
    private val liveRetries = PreviewRetries<Uuid> { ticks }

    /** 目前預覽資源所屬世界。切換時清理全部資源。 */
    private var world: ClientLevel? = null

    /** 模型重試與頭像截圖分開，頭像失敗不阻止直接模型。 */
    private val modelRetries = PreviewRetries<AiCharacterDefinition> { ticks }

    /** 頭像工廠失敗後何時重試。 */
    private val portraitRetries = PreviewRetries<AiCharacterDefinition> { ticks }

    /** 每種能力連續發生的相同錯誤只回報一次，換世界後重新計算。 */
    private val failureLog = PreviewFailureLog(failures, mahjongCraftLogger(ClientAiCharacterPreviews::class))

    /** 本機重試時鐘，不依賴世界遊戲時間。 */
    private var ticks = 0L

    /**
     * 登記有界的模型／頭像建立工作與資源清理。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun initialize(events: ClientEvents) {
        check(platform.isClient)
        events.onClientTickEnd { client ->
            if (world !== client.level) clear()
            world = client.level
            ticks++
            val current = world ?: return@onClientTickEnd
            models.processOne { character ->
                if (modelRetries.isWaiting(character)) return@processOne null
                attempt(character) { registry.create(current, character)?.let { PreviewModel(it) } }.also { model -> modelRetries.record(character, created = model != null) }
            }
            cache.processOne { character ->
                if (portraitRetries.isWaiting(character)) return@processOne null
                try {
                    renderer.capture(current, character).also { image -> portraitRetries.record(character, created = image != null) }
                } catch (cause: Throwable) {
                    failureLog.report(sourceId = character.previewSourceId, cause = cause, message = "Character preview failed capabilityId={}")
                    portraitRetries.postpone(character)
                    null
                }
            }
        }
        events.onClientResourceReload(resourceId("mahjongcraft", "character_previews")) {
            Minecraft.getInstance().execute { clear() }
        }
    }

    /**
     * 唯讀確認能力是否存在，不建立任何模型。
     *
     * @param id 完整能力識別碼。
     * @return 已登記時為 true。
     */
    fun hasFactory(id: String): Boolean = registry.find(id) != null

    /** 清理圖片與失敗記錄，舊連線的描述不能沿用到新世界。 */
    fun clear() {
        try {
            models.clear()
        } finally {
            clearImages()
        }
    }

    /** 清理圖片與錯誤重試狀態。 */
    private fun clearImages() {
        try {
            cache.clear()
        } finally {
            modelRetries.clear()
            liveRetries.clear()
            portraitRetries.clear()
            failureLog.clear()
            world = null
        }
    }

    /**
     * 頭像缺少明確 FACE 或該 FACE 失敗時，取得模型圖片的頭像區域。
     *
     * @param snapshot 已授權或歷史保存的完整外觀。
     * @return 已生成圖片。排隊中或能力缺失時為 null。
     */
    fun portrait(snapshot: AiCharacterSnapshot?): PlayerPortraitSource? = image(snapshot)?.portrait

    /**
     * 直接繪製已授權且已載入的本人，缺少時使用提供者的獨立備援。
     *
     * @param snapshot 當場描述。歷史僅使用這份資料。
     * @param context GUI 繪製上下文。
     * @param area 卡片上畫人物的範圍與放大倍數。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param worldEntityId 目前已授權的即時參照。歷史必須為 null。
     * @return 成功繪製模型時為 true，否則由頭像備援。
     */
    fun renderModel(snapshot: AiCharacterSnapshot?, context: GuiCanvas, area: RoomFigureArea, mouseX: Int, mouseY: Int, worldEntityId: Uuid? = null): Boolean {
        val current = Minecraft.getInstance().level ?: return false
        if (world !== current) return false
        val character = snapshot?.definition
        val live = worldEntityId?.let { id -> current.entitiesForRendering().firstOrNull { it.uuid == id.toJavaUuid() && !it.isRemoved } }
        if (live != null && !liveRetries.isWaiting(worldEntityId)) {
            if (attempt(null) { GuiEntityModelRenderer.render(live, context, area, mouseX, mouseY) } == true) return true
            liveRetries.postpone(worldEntityId)
        }
        character ?: return false
        if (!hasFactory(character.preview?.capabilityId ?: return false)) return false
        val model = models.request(character) ?: return false
        return attempt(character) { GuiEntityModelRenderer.render(model.handle.entity, context, area, mouseX, mouseY) } == true
    }

    /**
     * 取得可放進場景直接繪製的獨立模型。建立工作在 tick 中排隊執行，繪製失敗後的等待期間不回傳。
     *
     * 模型與卡片預覽共用同一份快取，呼叫端畫完後須讓它離開座位等暫時狀態。
     *
     * @param snapshot 歷史保存的完整外觀。
     * @return 已建立的模型。排隊中、能力缺失或等待重試時為 null。
     */
    fun sceneModel(snapshot: AiCharacterSnapshot?): Entity? {
        if (world !== Minecraft.getInstance().level) return null
        val character = snapshot?.definition ?: return null
        if (!hasFactory(character.preview?.capabilityId ?: return null)) return null
        if (modelRetries.isWaiting(character)) return null
        return models.request(character)?.handle?.entity
    }

    /**
     * 隔離繪製 [sceneModel] 模型時提供者造成的失敗。同類錯誤僅回報一次，失敗的外觀在等待重試期間不再提供模型。
     *
     * @param snapshot 模型所屬的外觀。
     * @param draw 繪製工作。
     */
    fun guardSceneModel(snapshot: AiCharacterSnapshot, draw: () -> Unit) {
        attempt(snapshot.definition) { draw() }
    }

    /**
     * 隔離提供者的建立或繪製失敗，同類錯誤僅回報一次並延後重試。
     *
     * @param character 此次預覽描述。
     * @param block 建立或繪製工作。
     * @return 工作結果，暫時失敗時為 null。
     */
    private fun <T> attempt(character: AiCharacterDefinition?, block: () -> T?): T? {
        if (character != null && modelRetries.isWaiting(character)) return null
        return try {
            block()
        } catch (cause: Throwable) {
            failureLog.report(sourceId = character?.previewSourceId ?: "loaded_entity", cause = cause, message = "Character model preview failed capabilityId={}")
            character?.let(modelRetries::postpone)
            null
        }
    }

    /**
     * 只擁有工廠新建的模型，淘汰時釋放，不接觸世界本人。
     *
     * @property handle 已驗證的獨立預覽資源。
     */
    private inner class PreviewModel(val handle: AiCharacterPreviewHandle) : AutoCloseable {
        /** 隔離提供者清理失敗，其他快取項目仍能釋放。 */
        override fun close() {
            attempt(null) { handle.close() }
        }
    }

    /**
     * 只排入當前世界的完整描述，不在 render 回呼執行工廠。
     *
     * @param snapshot 已授權外觀。
     * @return 已有圖片，或 null。
     */
    private fun image(snapshot: AiCharacterSnapshot?): CharacterPreviewImage? {
        if (world !== Minecraft.getInstance().level) return null
        val character = snapshot?.definition ?: return null
        val capability = character.preview?.capabilityId ?: return null
        if (registry.find(capability) == null) return null
        return cache.request(character)
    }

    /** 記錄失敗時代表這個外觀的識別碼：有預覽能力時為能力，否則為外觀本身。 */
    private val AiCharacterDefinition.previewSourceId: String get() = preview?.capabilityId ?: id
}
