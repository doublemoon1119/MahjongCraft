package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.isValidTileScale
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import kotlin.uuid.Uuid

/**
 * 持久化共享胡牌 showcase 舞台。所有視覺皆由 client 依絕對時間與 [animationSeed] 決定。
 *
 * @param type 展示舞台實體種類。
 * @param world 實體所屬世界。
 */
class WinCelebrationShowcaseEntity(
    type: EntityType<out WinCelebrationShowcaseEntity>,
    world: Level,
) : TablePresentationEntity(type, world) {
    /** 所屬麻將桌。 */
    override val managedTableId: Uuid?
        get() = entityData[TABLE_ID].takeIf(String::isNotBlank)?.let { parseCanonicalUuidOrNull(it) }

    /** 整段演出的開始時間。 */
    val startGameTime: Long get() = entityData[START_GAME_TIME]

    /** 整段演出的結束時間。 */
    val endGameTime: Long get() = entityData[END_GAME_TIME]

    /** 跨重載保持一致的動畫 seed。 */
    val animationSeed: Long get() = entityData[ANIMATION_SEED]

    /** 桌上的牌相對標準大小的縮放倍率。飛行中的牌與展示的牌陣都依它縮放，牌起飛時不會突然變大或變小。 */
    val tileScale: Double get() = entityData[TILE_SCALE].toDouble()

    /** 共享胡牌張牌面 asset key。 */
    val winningTileAssetKey: String get() = entityData[WINNING_TILE_ASSET_KEY]

    /** 胡牌張完整起飛所需快照。尚未寫入資料時為 null。 */
    val winningTileSnapshot: ShowcaseWinningTileSnapshot?
        get() = decodeWinningTile(entityData[WINNING_TILE_SNAPSHOT])

    /** 全部贏家翼資料。 */
    val wings: List<ShowcaseWingSnapshot>
        get() = decodeWings(entityData[WINGS])

    /** 正式展示階段的額外宣告式音效。 */
    val extraSounds: List<ShowcaseSoundSnapshot>
        get() = decodeSounds(entityData[EXTRA_SOUNDS])

    init {
        setNoGravity(true)
    }

    /**
     * 生成前一次設定完整舞台資料。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param startGameTime 整段演出的開始絕對遊戲時間。
     * @param endGameTime 整段演出的結束絕對遊戲時間。
     * @param animationSeed 用來重建確定性視覺效果的 seed。
     * @param tileScale 桌上的牌相對標準大小的縮放倍率，見 [tileScale]。
     * @param winningTile 共用權威胡牌張的牌面與起飛位置快照。
     * @param wings 各贏家展示翼資料，數量須為一至三。
     * @param extraSounds 正式展示階段的額外音效。預設為空。
     */
    fun configure(
        tableId: Uuid,
        startGameTime: Long,
        endGameTime: Long,
        animationSeed: Long,
        tileScale: Double,
        winningTile: ShowcaseWinningTileSnapshot,
        wings: List<ShowcaseWingSnapshot>,
        extraSounds: List<ShowcaseSoundSnapshot> = emptyList(),
    ) {
        check(!level().isClientSide) { "Showcase stage must be configured by the server" }
        require(endGameTime > startGameTime) { "Showcase end time must be after start time" }
        require(wings.size in 1..3) { "Showcase must contain one to three winner wings" }
        require(tileScale.isValidTileScale()) { "Tile scale $tileScale is outside the supported range" }
        entityData.set(TABLE_ID, tableId.toString())
        entityData.set(START_GAME_TIME, startGameTime)
        entityData.set(END_GAME_TIME, endGameTime)
        entityData.set(ANIMATION_SEED, animationSeed)
        entityData.set(TILE_SCALE, tileScale.toFloat())
        entityData.set(WINNING_TILE_ASSET_KEY, winningTile.assetKey)
        entityData.set(WINNING_TILE_SNAPSHOT, encodeWinningTile(winningTile))
        entityData.set(WINGS, encodeWings(wings))
        entityData.set(EXTRA_SOUNDS, encodeSounds(extraSounds))
        enqueueShowcaseSounds(startGameTime)
    }

    /**
     * 取得帶 tickDelta 的演出經過 tick。
     *
     * @param tickDelta 本 tick 的部分經過時間。
     * @return 從演出開始起算的經過 tick 數，包含部分 tick。
     */
    fun elapsedTicks(tickDelta: Float): Double = level().gameTime.toDouble() + tickDelta - startGameTime

    /** 純視覺舞台不提供碰撞。 */
    override fun canBeCollidedWith(): Boolean = false

    /** 純視覺舞台不參與推擠。 */
    override fun isPushable(): Boolean = false

    /** 純視覺舞台不能被選取。 */
    override fun isPickable(): Boolean = false

    /** 驗證時間線並在整段演出結束後自行移除。 */
    override fun tick() {
        super.tick()
        if (!level().isClientSide && endGameTime - startGameTime !in MINIMUM_VALID_DURATION_TICKS..MAXIMUM_VALID_DURATION_TICKS) {
            discard()
            return
        }
        if (endGameTime > startGameTime && level().gameTime >= endGameTime) discard()
    }

    /**
     * 將核心演出與額外宣告式聲音全部排入可持久化動畫佇列。
     *
     * @param startGameTime 整段演出的絕對開始遊戲時間。
     */
    private fun enqueueShowcaseSounds(startGameTime: Long) {
        val tntPlaceSoundId = BuiltInRegistries.SOUND_EVENT.getKey(Blocks.TNT.defaultBlockState().soundType.placeSound).toString()
        val cues = buildList {
            wings.indices.forEach { index ->
                add(soundStep(startGameTime, WinCelebrationCinematicTimeline.FIREWORK_LAUNCH_TICK, FIREWORK_SOUND_ID, 0.75f, 0.96f + index * 0.05f))
            }
            add(soundStep(startGameTime, WinCelebrationCinematicTimeline.TNT_PLACEMENT_SOUND_TICK, tntPlaceSoundId, 0.8f, 1.0f))
            add(soundStep(startGameTime, WinCelebrationCinematicTimeline.IGNITION_SOUND_TICK, IGNITION_SOUND_ID, 0.8f, 1.0f))
            add(soundStep(startGameTime, WinCelebrationCinematicTimeline.IGNITION_SOUND_TICK, TNT_PRIMED_SOUND_ID, 0.75f, 1.08f))
            add(soundStep(startGameTime, WinCelebrationCinematicTimeline.EXPLOSION_SOUND_TICK, EXPLOSION_SOUND_ID, 0.95f, 0.82f))
            add(soundStep(startGameTime, WinCelebrationCinematicTimeline.TITLE_REVEAL_SOUND_TICK, TITLE_SOUND_ID, 0.35f, 0.9f))
            extraSounds.forEach { sound ->
                add(soundStep(startGameTime, SHOWCASE_CONTENT_START_TICK + sound.tickOffset, sound.soundId, sound.volume, sound.pitch))
            }
        }
        enqueueAll(cues)
    }

    /**
     * 建立只在預定時刻後一個 tick 內有效的 showcase 聲音 cue。
     *
     * @param startGameTime 整段演出的絕對開始遊戲時間。
     * @param tickOffset 聲音相對演出開始的預定 tick。
     * @param soundId 音效事件 ID。
     * @param volume 播放音量。
     * @param pitch 播放音高。
     * @return 預定時間窗內播放該音效的動畫步驟。
     */
    private fun soundStep(
        startGameTime: Long,
        tickOffset: Long,
        soundId: String,
        volume: Float,
        pitch: Float,
    ): AnimationStep.PlaySound {
        val playAtGameTime = startGameTime + tickOffset
        return AnimationStep.PlaySound(soundId, volume, pitch, playAtGameTime, playAtGameTime + SOUND_GRACE_TICKS)
    }

    /**
     * 截止時間是演出的結束時間。結束時間不晚於開始時間時為 null，實體移除。
     *
     * @return 截止時間（不含）。
     */
    override fun presentationDeadlineGameTime(): Long? = endGameTime.takeIf { it > startGameTime }

    override fun definePresentationData(data: SyncedDataDefiner) {
        data.define(TABLE_ID, "")
        data.define(START_GAME_TIME, 0L)
        data.define(END_GAME_TIME, 0L)
        data.define(ANIMATION_SEED, 0L)
        data.define(TILE_SCALE, 1.0f)
        data.define(WINNING_TILE_ASSET_KEY, "")
        data.define(WINNING_TILE_SNAPSHOT, "")
        data.define(WINGS, "")
        data.define(EXTRA_SOUNDS, "")
    }

    /**
     * 從 NBT 還原舞台追蹤資料與持久化音效佇列。
     *
     * @param nbt 儲存此實體資料的 NBT 複合標籤。
     */
    override fun readAdditionalSaveData(nbt: CompoundTag) {
        readPresentation(nbt)
        entityData.set(TABLE_ID, ManagedTableNbt.read(nbt)?.toString().orEmpty())
        entityData.set(START_GAME_TIME, nbt.getLong(NBT_KEY_START_GAME_TIME))
        entityData.set(END_GAME_TIME, nbt.getLong(NBT_KEY_END_GAME_TIME))
        entityData.set(ANIMATION_SEED, nbt.getLong(NBT_KEY_ANIMATION_SEED))
        entityData.set(TILE_SCALE, nbt.getFloat(NBT_KEY_TILE_SCALE).takeIf { it.toDouble().isValidTileScale() } ?: 1.0f)
        entityData.set(WINNING_TILE_ASSET_KEY, nbt.getString(NBT_KEY_WINNING_TILE_ASSET_KEY))
        entityData.set(WINNING_TILE_SNAPSHOT, nbt.getString(NBT_KEY_WINNING_TILE_SNAPSHOT))
        entityData.set(WINGS, nbt.getString(NBT_KEY_WINGS))
        entityData.set(EXTRA_SOUNDS, nbt.getString(NBT_KEY_EXTRA_SOUNDS))
        readAnimationQueueFromNbt(nbt)
    }

    /**
     * 將舞台追蹤資料與持久化音效佇列寫入 NBT。
     *
     * @param nbt 接收此實體資料的 NBT 複合標籤。
     */
    override fun addAdditionalSaveData(nbt: CompoundTag) {
        writePresentation(nbt)
        ManagedTableNbt.write(nbt, managedTableId)
        nbt.putLong(NBT_KEY_START_GAME_TIME, startGameTime)
        nbt.putLong(NBT_KEY_END_GAME_TIME, endGameTime)
        nbt.putLong(NBT_KEY_ANIMATION_SEED, animationSeed)
        nbt.putFloat(NBT_KEY_TILE_SCALE, entityData[TILE_SCALE])
        nbt.putString(NBT_KEY_WINNING_TILE_ASSET_KEY, winningTileAssetKey)
        nbt.putString(NBT_KEY_WINNING_TILE_SNAPSHOT, entityData[WINNING_TILE_SNAPSHOT])
        nbt.putString(NBT_KEY_WINGS, entityData[WINGS])
        nbt.putString(NBT_KEY_EXTRA_SOUNDS, entityData[EXTRA_SOUNDS])
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 正式展示開始前的固定前導與 billboard 轉場長度。 */
        const val SHOWCASE_CONTENT_START_TICK: Long = 300L

        /** 正式展示後的固定收束淡出長度。 */
        const val FADE_OUT_TICKS: Long = 18L

        /**
         * 依 definition 的正式展示時長計算整段演出長度。
         *
         * @param showcaseDurationTicks 正式展示階段長度，以 tick 計。
         * @return 包含固定前導與收束階段的整段演出 tick 數。
         */
        fun totalDurationTicks(showcaseDurationTicks: Int): Long = WinCelebrationCinematicTimeline.totalDurationTicks(showcaseDurationTicks)

        /** 可接受的最短整段演出長度，包含前導與收束階段。 */
        private const val MINIMUM_VALID_DURATION_TICKS = SHOWCASE_CONTENT_START_TICK + 80L + FADE_OUT_TICKS

        /** 可接受的最長整段演出長度，包含前導與收束階段。 */
        private const val MAXIMUM_VALID_DURATION_TICKS = SHOWCASE_CONTENT_START_TICK + 240L + FADE_OUT_TICKS

        /** 舞台追蹤範圍使用的非零寬度。 */
        const val WIDTH: Float = 8.0f

        /** 舞台追蹤範圍使用的非零高度。 */
        const val HEIGHT: Float = 4.0f

        /** 演出的絕對開始遊戲時間欄位。 */
        private const val NBT_KEY_START_GAME_TIME = "StartGameTime"

        /** 演出的絕對結束遊戲時間欄位。 */
        private const val NBT_KEY_END_GAME_TIME = "EndGameTime"

        /** 跨重載保持一致的動畫 seed 欄位。 */
        private const val NBT_KEY_ANIMATION_SEED = "AnimationSeed"

        /** 牌縮放倍率欄位。 */
        private const val NBT_KEY_TILE_SCALE = "TileScale"

        /** 胡牌張牌面 asset key 欄位。 */
        private const val NBT_KEY_WINNING_TILE_ASSET_KEY = "WinningTileAssetKey"

        /** 胡牌張起飛快照欄位。 */
        private const val NBT_KEY_WINNING_TILE_SNAPSHOT = "WinningTileSnapshot"

        /** 贏家翼及其牌列快照欄位。 */
        private const val NBT_KEY_WINGS = "Wings"

        /** 額外宣告式音效快照欄位。 */
        private const val NBT_KEY_EXTRA_SOUNDS = "ExtraSounds"

        /** 音效 cue 到期時間相對預定播放時間的寬限 tick 數。 */
        private const val SOUND_GRACE_TICKS = 1L

        /** 煙火發射音效事件 ID。 */
        private const val FIREWORK_SOUND_ID = "minecraft:entity.firework_rocket.launch"

        /** 點火音效事件 ID。 */
        private const val IGNITION_SOUND_ID = "minecraft:item.flintandsteel.use"

        /** TNT 引燃音效事件 ID。 */
        private const val TNT_PRIMED_SOUND_ID = "minecraft:entity.tnt.primed"

        /** 爆炸音效事件 ID。 */
        private const val EXPLOSION_SOUND_ID = "minecraft:entity.generic.explode"

        /** 標題揭示音效事件 ID。 */
        private const val TITLE_SOUND_ID = "minecraft:ui.toast.challenge_complete"

        /** 同步管理此舞台的麻將桌 UUID。 */
        private val TABLE_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.STRING)

        /** 同步整段演出的絕對開始遊戲時間。 */
        private val START_GAME_TIME: EntityDataAccessor<Long> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.LONG)

        /** 同步整段演出的絕對結束遊戲時間。 */
        private val END_GAME_TIME: EntityDataAccessor<Long> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.LONG)

        /** 同步跨重載保持一致的動畫 seed。 */
        private val ANIMATION_SEED: EntityDataAccessor<Long> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.LONG)

        /** 同步牌的縮放倍率，見 [tileScale]。 */
        private val TILE_SCALE: EntityDataAccessor<Float> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.FLOAT)

        /** 同步胡牌張牌面 asset key。 */
        private val WINNING_TILE_ASSET_KEY: EntityDataAccessor<String> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.STRING)

        /** 同步胡牌張的牌面與起飛位置快照字串。 */
        private val WINNING_TILE_SNAPSHOT: EntityDataAccessor<String> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.STRING)

        /** 同步贏家翼及其牌列快照字串。 */
        private val WINGS: EntityDataAccessor<String> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.STRING)

        /** 同步額外宣告式音效快照字串。 */
        private val EXTRA_SOUNDS: EntityDataAccessor<String> = SynchedEntityData.defineId(WinCelebrationShowcaseEntity::class.java, EntityDataSerializers.STRING)

        /**
         * 將胡牌張快照欄位以控制字元分隔，編成同步字串。
         *
         * @param tile 待編碼的胡牌張快照。
         * @return 包含牌面 key 與起飛位置的同步字串。
         */
        private fun encodeWinningTile(tile: ShowcaseWinningTileSnapshot): String = listOf(
            tile.assetKey,
            tile.startOffsetX,
            tile.startOffsetY,
            tile.startOffsetZ,
            tile.startYaw,
        ).joinToString("\u001f")

        /**
         * 解析胡牌張同步字串。欄位缺失或數值格式錯誤時回傳 null。
         *
         * @param encoded 待解析的同步字串。
         * @return 完整還原的胡牌張快照，或無法解析時的 null。
         */
        private fun decodeWinningTile(encoded: String): ShowcaseWinningTileSnapshot? {
            val parts = encoded.takeIf(String::isNotBlank)?.split("\u001f", limit = 5) ?: return null
            return ShowcaseWinningTileSnapshot(
                assetKey = parts.getOrNull(0)?.takeIf(String::isNotBlank) ?: return null,
                startOffsetX = parts.getOrNull(1)?.toDoubleOrNull() ?: return null,
                startOffsetY = parts.getOrNull(2)?.toDoubleOrNull() ?: return null,
                startOffsetZ = parts.getOrNull(3)?.toDoubleOrNull() ?: return null,
                startYaw = parts.getOrNull(4)?.toFloatOrNull() ?: return null,
            )
        }

        /**
         * 使用不會出現在 Identifier／asset key 的控制字元編碼同步資料。
         *
         * @param wings 待編碼的贏家翼與牌列快照。
         * @return 可供 SynchedEntityData 同步的緊湊字串。
         */
        private fun encodeWings(wings: List<ShowcaseWingSnapshot>): String = wings.joinToString("\u001e") { wing ->
            listOf(
                wing.seatIndex.toString(),
                wing.cueKey,
                wing.cards.joinToString("\u001d") {
                    listOf(
                        it.order,
                        it.assetKey,
                        it.startOffsetX,
                        it.startOffsetY,
                        it.startOffsetZ,
                        it.startYaw,
                        it.group,
                        it.standYaw,
                        it.backAppearanceId.orEmpty(),
                    ).joinToString("\u001c")
                },
            ).joinToString("\u001f")
        }

        /**
         * 還原 [encodeWings] 產生的同步字串。無效座位資料或牌序略過，選填欄位無效時採預設值。
         *
         * @param encoded 待解析的贏家翼同步字串。
         * @return 解析出的贏家翼快照清單。
         */
        private fun decodeWings(encoded: String): List<ShowcaseWingSnapshot> = encoded.takeIf(String::isNotBlank)
            ?.split("\u001e")
            ?.mapIndexedNotNull { wingIndex, value ->
                val parts = value.split("\u001f", limit = 3)
                val seat = parts.getOrNull(0)?.toIntOrNull() ?: return@mapIndexedNotNull null
                val cue = parts.getOrNull(1).orEmpty()
                val cards = parts.getOrNull(2).orEmpty().takeIf(String::isNotBlank)?.split("\u001d")?.mapNotNull { card ->
                    val cardParts = card.split("\u001c", limit = 9)
                    val order = cardParts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                    val startYaw = cardParts.getOrNull(5)?.toFloatOrNull() ?: 0.0f
                    ShowcaseCardSnapshot(
                        wingIndex = wingIndex,
                        order = order,
                        assetKey = cardParts.getOrNull(1).orEmpty(),
                        startOffsetX = cardParts.getOrNull(2)?.toDoubleOrNull() ?: 0.0,
                        startOffsetY = cardParts.getOrNull(3)?.toDoubleOrNull() ?: 0.0,
                        startOffsetZ = cardParts.getOrNull(4)?.toDoubleOrNull() ?: 0.0,
                        startYaw = startYaw,
                        group = cardParts.getOrNull(6)?.toIntOrNull() ?: 0,
                        standYaw = cardParts.getOrNull(7)?.toFloatOrNull() ?: startYaw,
                        backAppearanceId = cardParts.getOrNull(8)?.ifBlank { null },
                    )
                }.orEmpty()
                ShowcaseWingSnapshot(seat, cue, cards)
            }.orEmpty()

        /**
         * 將額外音效編碼成 SynchedEntityData 可同步的緊湊字串。
         *
         * @param sounds 待編碼的額外音效快照。
         * @return 可供 SynchedEntityData 同步的緊湊字串。
         */
        private fun encodeSounds(sounds: List<ShowcaseSoundSnapshot>): String = sounds.joinToString("\u001e") { sound ->
            listOf(sound.soundId, sound.tickOffset, sound.volume, sound.pitch).joinToString("\u001f")
        }

        /**
         * 還原 [encodeSounds] 的額外音效快照。欄位缺失或格式錯誤的項目略過。
         *
         * @param encoded 待解析的額外音效同步字串。
         * @return 解析出的額外音效快照清單。
         */
        private fun decodeSounds(encoded: String): List<ShowcaseSoundSnapshot> = encoded.takeIf(String::isNotBlank)
            ?.split("\u001e")
            ?.mapNotNull { value ->
                val parts = value.split("\u001f", limit = 4)
                ShowcaseSoundSnapshot(
                    soundId = parts.getOrNull(0)?.takeIf(String::isNotBlank) ?: return@mapNotNull null,
                    tickOffset = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null,
                    volume = parts.getOrNull(2)?.toFloatOrNull() ?: return@mapNotNull null,
                    pitch = parts.getOrNull(3)?.toFloatOrNull() ?: return@mapNotNull null,
                )
            }.orEmpty()
    }
}
