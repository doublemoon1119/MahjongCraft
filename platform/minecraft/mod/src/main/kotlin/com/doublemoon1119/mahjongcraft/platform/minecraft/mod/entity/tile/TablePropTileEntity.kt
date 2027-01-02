package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.MatchOwnedTableProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedMatchNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readFloat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityDimensions
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Pose
import net.minecraft.world.level.Level
import kotlin.uuid.Uuid

/**
 * 只有公開牌面的桌面展示副本，不屬於手牌、牌河或牌山，也不接受點牌、回收與推擠。
 *
 * 每個副本有自己的實體 UUID。公開材質與外觀直接同步，不能用正式牌張的 UUID 建立副本。
 * 位置及牌面是可重建資料，由桌面物件同步流程在載入後核對。
 *
 * @param type Minecraft 實體類型。
 * @param world 實體所屬世界。
 */
class TablePropTileEntity(
    type: EntityType<out TablePropTileEntity>,
    world: Level,
) : MahjongEntity(type, world),
    MatchOwnedTableProp {
    /** 所屬桌子。未指派或保存資料無效時為 null。 */
    override var managedTableId: Uuid? = null
        private set

    /** 所屬場次。未指派或保存資料無效時為 null。 */
    override var managedMatchId: Uuid? = null
        private set

    /** 規則給定的穩定物件 ID。不使用正式牌張身分。 */
    var placementId: String = ""

    /** 建立此展示物件的規則模組。 */
    var tablePropRuleModuleId: String = ""

    /** 伺服器用來核對內容的公開牌面保存資料，由展示種類編解碼。不從客戶端接收。 */
    var faceData: String = ""

    /** 所有觀察者都可見的牌面資產。 */
    var assetKey: String
        get() = entityData[ASSET_KEY]
        set(value) = entityData.set(ASSET_KEY, value)

    /** 所屬規則選用的公開牌組外觀 ID。 */
    var appearanceId: String
        get() = entityData[APPEARANCE_ID]
        set(value) = entityData.set(APPEARANCE_ID, value)

    /** 牌相對標準大小（[MahjongTileSize.BASE]）的縮放倍率，與同桌的正式牌張相同。 */
    var tileScale: Double
        get() = entityData[TILE_SCALE].toDouble()
        set(value) {
            require(value.isValidTileScale()) { "Tile scale $value is outside the supported range" }
            entityData.set(TILE_SCALE, value.toFloat())
        }

    init {
        setNoGravity(true)
        noPhysics = true
    }

    override fun assignMatchOwner(tableId: Uuid, matchId: Uuid) {
        managedTableId = tableId
        managedMatchId = matchId
    }

    /** 伺服器端每個 tick 確認擁有者仍是場地目前的場次，不是就移除自己。 */
    override fun tick() {
        if (!level().isClientSide && MatchOwnedTableProp.isOwnerGone(level() as ServerLevel, this)) return discard()
        super.tick()
    }

    /** 展示副本不阻擋物件。 */
    override fun canBeCollidedWith(): Boolean = false

    /** 展示副本不參與推擠。 */
    override fun isPushable(): Boolean = false

    /** 展示副本不能成為選牌或攻擊目標。 */
    override fun isPickable(): Boolean = false

    /** 初始化只含公開資料的同步欄位。 */
    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(ASSET_KEY, UNKNOWN_TILE_ASSET_KEY)
        data.define(APPEARANCE_ID, BuiltInMinecraftTileAppearances.DEFAULT.id)
        data.define(TILE_SCALE, 1.0f)
    }

    /** 平放的牌依 [tileScale] 提供實際尺寸。 */
    override fun getDimensions(pose: Pose): EntityDimensions {
        val size = MahjongTileSize.BASE.scaled(tileScale)
        return EntityDimensions.fixed(size.height.toFloat(), size.depth.toFloat())
    }

    /**
     * 縮放倍率改變時以底部為基準重新計算尺寸。
     *
     * @param data 剛更新的同步欄位。
     */
    override fun onSyncedDataUpdated(data: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(data)
        if (data == TILE_SCALE) {
            val bottomY = boundingBox.minY
            refreshDimensions()
            setPos(x, bottomY, z)
        }
    }

    /**
     * 保存可重建的物件身分與公開內容。
     *
     * @param nbt 接收資料的實體存檔。
     */
    override fun writeSavedData(nbt: CompoundTag) {
        ManagedTableNbt.write(nbt, managedTableId)
        ManagedMatchNbt.write(nbt, managedMatchId)
        TablePropIdentityNbt.write(nbt, placementId, tablePropRuleModuleId)
        nbt.putString(NBT_KEY_FACE, faceData)
        nbt.putString(NBT_KEY_ASSET_KEY, assetKey)
        nbt.putString(NBT_KEY_APPEARANCE_ID, appearanceId)
        nbt.putFloat(NBT_KEY_TILE_SCALE, entityData[TILE_SCALE])
    }

    /**
     * 還原公開衍生資料。身分或牌面無法解碼時由下一次同步移除重建。
     *
     * @param nbt 已保存的實體資料。
     */
    override fun readSavedData(nbt: CompoundTag) {
        managedTableId = ManagedTableNbt.read(nbt)
        managedMatchId = ManagedMatchNbt.read(nbt)
        val identity = TablePropIdentityNbt.read(nbt)
        placementId = identity?.placementId.orEmpty()
        tablePropRuleModuleId = identity?.ruleModuleId.orEmpty()
        faceData = nbt.readString(NBT_KEY_FACE)
        assetKey = nbt.readString(NBT_KEY_ASSET_KEY).ifBlank { UNKNOWN_TILE_ASSET_KEY }
        appearanceId = nbt.readString(NBT_KEY_APPEARANCE_ID).ifBlank { BuiltInMinecraftTileAppearances.DEFAULT.id }
        entityData.set(TILE_SCALE, nbt.readFloat(NBT_KEY_TILE_SCALE).takeIf { it.toDouble().isValidTileScale() } ?: 1.0f)
    }

    private companion object {
        /** 保存公開展示的牌面。 */
        const val NBT_KEY_FACE = "Face"

        /** 保存已公開的牌面資產。 */
        const val NBT_KEY_ASSET_KEY = "AssetKey"

        /** 保存所屬規則選用的公開外觀。 */
        const val NBT_KEY_APPEARANCE_ID = "AppearanceId"

        /** 保存牌的縮放倍率。 */
        const val NBT_KEY_TILE_SCALE = "TileScale"

        /** 只同步已公開的牌面資產。 */
        val ASSET_KEY: EntityDataAccessor<String> = SynchedEntityData.defineId(TablePropTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步完整牌組外觀 ID。 */
        val APPEARANCE_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(TablePropTileEntity::class.java, EntityDataSerializers.STRING)

        /** 同步牌的縮放倍率，見 [tileScale]。 */
        val TILE_SCALE: EntityDataAccessor<Float> = SynchedEntityData.defineId(TablePropTileEntity::class.java, EntityDataSerializers.FLOAT)
    }
}
