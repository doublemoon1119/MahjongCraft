package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.PresentedTableRecord
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionRecord
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.compoundAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.holdsOnly
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readBoolean
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readByteArray
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readCompound
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readDouble
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readFloat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readLong
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.stringAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import kotlin.uuid.Uuid

/**
 * 各張桌子的桌面紀錄（[TableAdoptionRecord]），與世界一起存檔。
 *
 * - 內容在寫出當下向 [records] 取得，所以一律視為需要寫入；停機時由持有者先凍結內容，見 [TableAdoptionPersistence]。
 * - 只是讀檔後少重建一次的參考，來源是世界中載入的桌子：讀不懂的整份或單筆資料（包含較新版本寫入的檔案）記錄後略過，
 *   等於那些桌子改為重建，不讓世界載入失敗；之後存檔時以目前的內容取代。
 * - 桌況以位元組陣列保存，不受 NBT 字串長度上限限制。
 *
 * @property records 寫出時要保存的內容。
 */
class MahjongTableAdoptionSavedData private constructor(
    @Volatile var records: () -> List<TableAdoptionRecord>,
) : MahjongSavedData() {
    override fun isDirty(): Boolean = true

    override fun writeData(nbt: CompoundTag): CompoundTag {
        nbt.putInt(NBT_KEY_VERSION, CURRENT_VERSION)
        nbt.put(NBT_KEY_TABLES, ListTag().apply { records().forEach { add(encode(it)) } })
        return nbt
    }

    /** 建立與讀取的固定 metadata 與欄位格式。 */
    companion object {
        private val logger = mahjongCraftLogger(MahjongTableAdoptionSavedData::class)

        /** Minecraft 保存世界資料時使用的 key。 */
        const val STORAGE_KEY: String = "${MinecraftModMetadata.MOD_ID}_table_adoption"

        /** 目前的格式版本。 */
        const val CURRENT_VERSION: Int = 1

        private const val NBT_KEY_VERSION = "Version"
        private const val NBT_KEY_TABLES = "Tables"
        private const val NBT_KEY_TABLE_ID = "TableId"
        private const val NBT_KEY_DIMENSION = "Dimension"
        private const val NBT_KEY_X = "X"
        private const val NBT_KEY_Y = "Y"
        private const val NBT_KEY_Z = "Z"
        private const val NBT_KEY_REVISION = "Revision"
        private const val NBT_KEY_FACING = "Facing"
        private const val NBT_KEY_STAMP = "Stamp"
        private const val NBT_KEY_COHORT = "Cohort"
        private const val NBT_KEY_PRESENTED = "Presented"
        private const val NBT_KEY_MATCH_ID = "MatchId"
        private const val NBT_KEY_OPENING_GENERATION = "OpeningGeneration"
        private const val NBT_KEY_TABLE_STATE = "TableState"
        private const val NBT_KEY_ARRANGEMENT = "Arrangement"
        private const val NBT_KEY_PRESENTATION_KEY = "PresentationKey"
        private const val NBT_KEY_TILE_ID = "TileId"
        private const val NBT_KEY_REGION = "Region"
        private const val NBT_KEY_OWNER_ID = "OwnerId"
        private const val NBT_KEY_GROUP = "Group"
        private const val NBT_KEY_ORDER = "Order"
        private const val NBT_KEY_YAW = "Yaw"
        private const val NBT_KEY_POSE = "Pose"
        private const val NBT_KEY_UNSORTED = "Unsorted"

        /**
         * 建立內容由 [records] 提供的資料。
         *
         * @param records 寫出時要保存的內容。
         * @return 新的資料。
         */
        fun create(records: () -> List<TableAdoptionRecord> = { emptyList() }): MahjongTableAdoptionSavedData = MahjongTableAdoptionSavedData(records)

        /**
         * 讀取存檔中的桌面紀錄。版本不是目前版本時整份略過，單筆讀不懂時略過那一筆。
         *
         * @param nbt Minecraft 讀出的 NBT。
         * @return 讀到的紀錄，內容在寫出前由持有者換成即時內容。
         */
        fun fromNbt(nbt: CompoundTag): MahjongTableAdoptionSavedData = create(decodeRecords(nbt).let { loaded -> { loaded } })

        /**
         * 讀取 [nbt] 中的全部紀錄。
         *
         * @param nbt Minecraft 讀出的 NBT。
         * @return 讀得懂的紀錄。
         */
        fun decodeRecords(nbt: CompoundTag): List<TableAdoptionRecord> {
            if (!nbt.hasTag(NBT_KEY_VERSION, Tag.TAG_INT) || nbt.readInt(NBT_KEY_VERSION) != CURRENT_VERSION) {
                if (nbt.contains(NBT_KEY_VERSION)) logger.warn("Ignoring Mahjong table adoption data with an unsupported format version")
                return emptyList()
            }
            val tables = runCatching { nbt.requireList(NBT_KEY_TABLES, Tag.TAG_COMPOUND.toInt()) }.getOrElse { failure ->
                logger.warn("Ignoring unreadable Mahjong table adoption data", failure)
                return emptyList()
            }
            val seen = mutableSetOf<Uuid>()
            return buildList {
                repeat(tables.size) { index ->
                    val record = runCatching { decode(tables.compoundAt(index)) }.getOrElse { failure ->
                        logger.warn("Skipped an unreadable Mahjong table adoption record at index {}", index, failure)
                        return@repeat
                    }
                    if (seen.add(record.entry.tableId)) add(record)
                }
            }
        }

        /**
         * 編碼一筆紀錄。
         *
         * @param record 紀錄。
         * @return NBT。
         */
        fun encode(record: TableAdoptionRecord): CompoundTag = CompoundTag().apply {
            putString(NBT_KEY_TABLE_ID, record.entry.tableId.toString())
            putString(NBT_KEY_DIMENSION, record.entry.location.dimensionId)
            putInt(NBT_KEY_X, record.entry.location.x)
            putInt(NBT_KEY_Y, record.entry.location.y)
            putInt(NBT_KEY_Z, record.entry.location.z)
            putLong(NBT_KEY_REVISION, record.entry.revision)
            putString(NBT_KEY_FACING, record.facing.name)
            putString(NBT_KEY_STAMP, record.stamp)
            put(NBT_KEY_COHORT, ListTag().apply { record.cohort.sorted().forEach { add(StringTag.valueOf(it.toString())) } })
            record.presented?.let { put(NBT_KEY_PRESENTED, encodePresented(it)) }
        }

        /**
         * 解碼 [encode] 的結果。
         *
         * @param nbt 一筆紀錄。
         * @return 紀錄。
         * @throws IllegalArgumentException 欄位缺少或無效時。
         */
        fun decode(nbt: CompoundTag): TableAdoptionRecord {
            val cohort = nbt.requireList(NBT_KEY_COHORT, Tag.TAG_STRING.toInt())
            return TableAdoptionRecord(
                entry = TableLocationEntry(
                    tableId = parseCanonicalUuid(nbt.requireString(NBT_KEY_TABLE_ID)),
                    location = TableLocation(
                        dimensionId = nbt.requireString(NBT_KEY_DIMENSION),
                        x = nbt.requireInt(NBT_KEY_X),
                        y = nbt.requireInt(NBT_KEY_Y),
                        z = nbt.requireInt(NBT_KEY_Z),
                    ),
                    revision = nbt.requireLong(NBT_KEY_REVISION),
                ),
                facing = MahjongTableFacing.valueOf(nbt.requireString(NBT_KEY_FACING)),
                stamp = nbt.requireString(NBT_KEY_STAMP),
                cohort = (0 until cohort.size).mapTo(LinkedHashSet()) { parseCanonicalUuid(cohort.stringAt(it)) },
                presented = if (nbt.contains(NBT_KEY_PRESENTED)) decodePresented(nbt.requireCompound(NBT_KEY_PRESENTED)) else null,
            )
        }

        private fun encodePresented(presented: PresentedTableRecord): CompoundTag = CompoundTag().apply {
            putString(NBT_KEY_MATCH_ID, presented.matchId.toString())
            putLong(NBT_KEY_OPENING_GENERATION, presented.openingGeneration)
            putByteArray(NBT_KEY_TABLE_STATE, presented.tableState.encodeToByteArray())
            presented.presentationKey?.let { putString(NBT_KEY_PRESENTATION_KEY, it.toString()) }
            presented.arrangement?.let { tiles -> put(NBT_KEY_ARRANGEMENT, ListTag().apply { tiles.forEach { add(encodeTile(it)) } }) }
        }

        private fun decodePresented(nbt: CompoundTag): PresentedTableRecord {
            require(nbt.hasTag(NBT_KEY_TABLE_STATE, Tag.TAG_BYTE_ARRAY)) { "Missing or invalid $NBT_KEY_TABLE_STATE" }
            val arrangement = if (nbt.contains(NBT_KEY_ARRANGEMENT)) {
                val list = nbt.requireList(NBT_KEY_ARRANGEMENT, Tag.TAG_COMPOUND.toInt())
                (0 until list.size).map { decodeTile(list.compoundAt(it)) }.also { tiles ->
                    require(tiles.map { it.tileId }.toSet().size == tiles.size) { "Duplicate tile in $NBT_KEY_ARRANGEMENT" }
                }
            } else {
                null
            }
            return PresentedTableRecord(
                matchId = parseCanonicalUuid(nbt.requireString(NBT_KEY_MATCH_ID)),
                openingGeneration = nbt.requireLong(NBT_KEY_OPENING_GENERATION),
                tableState = nbt.readByteArray(NBT_KEY_TABLE_STATE).decodeToString(throwOnInvalidSequence = true),
                arrangement = arrangement,
                presentationKey = if (nbt.contains(NBT_KEY_PRESENTATION_KEY)) parseCanonicalUuid(nbt.requireString(NBT_KEY_PRESENTATION_KEY)) else null,
            )
        }

        private fun encodeTile(tile: ArrangedTile): CompoundTag = CompoundTag().apply {
            putString(NBT_KEY_TILE_ID, tile.tileId.toString())
            putString(NBT_KEY_REGION, tile.row.region.name)
            tile.row.ownerId?.let { putString(NBT_KEY_OWNER_ID, it.toString()) }
            tile.row.group?.let { putString(NBT_KEY_GROUP, it) }
            putInt(NBT_KEY_ORDER, tile.orderInRow)
            putDouble(NBT_KEY_X, tile.placement.x)
            putDouble(NBT_KEY_Y, tile.placement.y)
            putDouble(NBT_KEY_Z, tile.placement.z)
            putFloat(NBT_KEY_YAW, tile.placement.yaw)
            putString(NBT_KEY_POSE, tile.pose.name)
            putBoolean(NBT_KEY_UNSORTED, tile.unsorted)
        }

        private fun decodeTile(nbt: CompoundTag): ArrangedTile {
            require(nbt.hasTag(NBT_KEY_X, Tag.TAG_DOUBLE) && nbt.hasTag(NBT_KEY_Y, Tag.TAG_DOUBLE) && nbt.hasTag(NBT_KEY_Z, Tag.TAG_DOUBLE)) {
                "Missing or invalid tile placement"
            }
            require(nbt.hasTag(NBT_KEY_YAW, Tag.TAG_FLOAT)) { "Missing or invalid $NBT_KEY_YAW" }
            require(listOf(nbt.readDouble(NBT_KEY_X), nbt.readDouble(NBT_KEY_Y), nbt.readDouble(NBT_KEY_Z), nbt.readFloat(NBT_KEY_YAW).toDouble()).all(Double::isFinite)) {
                "Non-finite tile placement"
            }
            return ArrangedTile(
                tileId = parseCanonicalUuid(nbt.requireString(NBT_KEY_TILE_ID)),
                row = TileRowKey(
                    region = TileRegion.valueOf(nbt.requireString(NBT_KEY_REGION)),
                    ownerId = if (nbt.contains(NBT_KEY_OWNER_ID)) parseCanonicalUuid(nbt.requireString(NBT_KEY_OWNER_ID)) else null,
                    group = if (nbt.contains(NBT_KEY_GROUP)) nbt.requireString(NBT_KEY_GROUP) else null,
                ),
                orderInRow = nbt.requireInt(NBT_KEY_ORDER),
                placement = MahjongTileWallPlacement(nbt.readDouble(NBT_KEY_X), nbt.readDouble(NBT_KEY_Y), nbt.readDouble(NBT_KEY_Z), nbt.readFloat(NBT_KEY_YAW)),
                pose = TilePose.valueOf(nbt.requireString(NBT_KEY_POSE)),
                unsorted = nbt.readBoolean(NBT_KEY_UNSORTED),
            )
        }

        private fun CompoundTag.requireString(key: String): String {
            require(hasTag(key, Tag.TAG_STRING)) { "Missing or invalid $key" }
            return readString(key)
        }

        private fun CompoundTag.requireInt(key: String): Int {
            require(hasTag(key, Tag.TAG_INT)) { "Missing or invalid $key" }
            return readInt(key)
        }

        private fun CompoundTag.requireLong(key: String): Long {
            require(hasTag(key, Tag.TAG_LONG)) { "Missing or invalid $key" }
            return readLong(key)
        }

        private fun CompoundTag.requireCompound(key: String): CompoundTag {
            require(hasTag(key, Tag.TAG_COMPOUND)) { "Missing or invalid $key" }
            return readCompound(key)
        }

        /**
         * [key] 的清單。不檢查時原版對元素型別不符的清單回傳空清單，所以非空清單另外確認元素型別。
         *
         * @param key 欄位。
         * @param elementType 元素的 NBT 型別。
         * @return 清單。
         * @throws IllegalArgumentException 欄位缺少、不是清單或元素型別不符時。
         */
        private fun CompoundTag.requireList(key: String, elementType: Int): ListTag {
            val list = get(key) as? ListTag
            require(list != null && list.holdsOnly(elementType.toByte())) { "Missing or invalid $key" }
            return list
        }
    }
}
