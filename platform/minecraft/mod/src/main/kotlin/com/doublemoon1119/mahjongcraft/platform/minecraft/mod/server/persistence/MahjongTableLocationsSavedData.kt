package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.compoundAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readLong
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import kotlin.uuid.Uuid

/**
 * 將 Minecraft 麻將桌位置索引保存為獨立 NBT list 的 [SavedData]。
 *
 * 這是可重建的資料，來源是世界中載入的桌子。讀不懂的整份或單筆資料（包含較新版本寫入的檔案）記錄後略過，
 * 之後存檔時以重建的內容取代。
 *
 * @param initialEntries 從既有世界存檔還原的位置項目。
 */
class MahjongTableLocationsSavedData private constructor(
    initialEntries: Collection<TableLocationEntry>,
) : MahjongSavedData() {
    /** 目前等待 Minecraft 世界儲存流程寫入的不可變位置集合。 */
    var entries: List<TableLocationEntry> = initialEntries.toList()
        private set

    /**
     * 更新待保存位置並標記此 state 為 dirty。
     *
     * @param entriesByTableId 以桌子 UUID 為鍵的最新位置索引。
     */
    fun update(entriesByTableId: Map<Uuid, TableLocationEntry>) {
        entries = entriesByTableId.values.toList()
        setDirty()
    }

    /**
     * 將完整位置索引連同格式版本寫入 Minecraft NBT。
     *
     * @param nbt Minecraft 提供的 NBT compound。
     * @return 寫入位置索引後的 NBT compound。
     */
    override fun writeData(nbt: CompoundTag): CompoundTag {
        nbt.putInt(NBT_KEY_VERSION, CURRENT_VERSION)
        val entriesNbt = ListTag()
        entries.forEach { entry ->
            entriesNbt.add(
                CompoundTag().apply {
                    putString(NBT_KEY_TABLE_ID, entry.tableId.toString())
                    putString(NBT_KEY_DIMENSION, entry.location.dimensionId)
                    putInt(NBT_KEY_X, entry.location.x)
                    putInt(NBT_KEY_Y, entry.location.y)
                    putInt(NBT_KEY_Z, entry.location.z)
                    putLong(NBT_KEY_REVISION, entry.revision)
                },
            )
        }
        nbt.put(NBT_KEY_ENTRIES, entriesNbt)
        return nbt
    }

    /** 建立與讀取位置 [SavedData] 的固定 metadata。 */
    companion object {
        private val logger = mahjongCraftLogger(MahjongTableLocationsSavedData::class)

        /** Minecraft 保存世界資料時使用的 key。 */
        const val STORAGE_KEY: String = "${MinecraftModMetadata.MOD_ID}_table_locations"

        /** 建立空的位置 state。 */
        fun create(): MahjongTableLocationsSavedData = MahjongTableLocationsSavedData(emptyList())

        /**
         * 從 Minecraft NBT 還原完整位置 state。
         *
         * 這份索引可以自行修復：每張桌子的 BlockEntity 載入後都會重新登記目前位置（見
         * `TableLocationValidationService`），始終沒有出現的桌子則由缺失麻將桌清理流程依伺服器
         * 設定處理。因此無法解讀的資料一律略過並記錄，不讓世界載入失敗——擋下整個世界的代價遠高於
         * 暫時少幾筆索引。
         *
         * 版本欄位缺少、型別不符或不是目前版本時整份略過，因為無法確定欄位的語意是否相同。
         *
         * @param nbt Minecraft 讀出的持久化 NBT。
         * @return 還原完成的位置索引。格式版本無效時為空索引。
         */
        fun fromNbt(nbt: CompoundTag): MahjongTableLocationsSavedData {
            if (nbt.contains(NBT_KEY_VERSION) && !nbt.hasTag(NBT_KEY_VERSION, Tag.TAG_INT)) {
                logger.error("Ignoring Mahjong table location index with an invalid format version type")
                return create()
            }
            if (!nbt.contains(NBT_KEY_VERSION)) {
                logger.error("Ignoring Mahjong table location index without a format version")
                return create()
            }
            val version = nbt.readInt(NBT_KEY_VERSION)
            if (version != CURRENT_VERSION) {
                logger.error(
                    "Ignoring Mahjong table location index with unsupported format version {} (supported: {})",
                    version,
                    CURRENT_VERSION,
                )
                return create()
            }
            if (!nbt.hasTag(NBT_KEY_ENTRIES, Tag.TAG_LIST)) {
                if (nbt.contains(NBT_KEY_ENTRIES)) logger.error("Ignoring Mahjong table location index with an invalid entries type")
                return create()
            }
            val entriesNbt = nbt.readList(NBT_KEY_ENTRIES, Tag.TAG_COMPOUND)
            val entries = buildList {
                val seenTableIds = mutableSetOf<Uuid>()
                repeat(entriesNbt.size) { index ->
                    val entryNbt = entriesNbt.compoundAt(index)
                    val entry = runCatching {
                        require(entryNbt.hasTag(NBT_KEY_TABLE_ID, Tag.TAG_STRING)) { "Missing or invalid $NBT_KEY_TABLE_ID" }
                        require(entryNbt.hasTag(NBT_KEY_DIMENSION, Tag.TAG_STRING)) { "Missing or invalid $NBT_KEY_DIMENSION" }
                        require(entryNbt.hasTag(NBT_KEY_X, Tag.TAG_INT)) { "Missing or invalid $NBT_KEY_X" }
                        require(entryNbt.hasTag(NBT_KEY_Y, Tag.TAG_INT)) { "Missing or invalid $NBT_KEY_Y" }
                        require(entryNbt.hasTag(NBT_KEY_Z, Tag.TAG_INT)) { "Missing or invalid $NBT_KEY_Z" }
                        require(entryNbt.hasTag(NBT_KEY_REVISION, Tag.TAG_LONG)) { "Missing or invalid $NBT_KEY_REVISION" }
                        TableLocationEntry(
                            tableId = parseCanonicalUuid(entryNbt.readString(NBT_KEY_TABLE_ID)),
                            location = TableLocation(
                                dimensionId = entryNbt.readString(NBT_KEY_DIMENSION),
                                x = entryNbt.readInt(NBT_KEY_X),
                                y = entryNbt.readInt(NBT_KEY_Y),
                                z = entryNbt.readInt(NBT_KEY_Z),
                            ),
                            revision = entryNbt.readLong(NBT_KEY_REVISION),
                        )
                    }.getOrElse { error ->
                        logger.error("Skipped an unreadable Mahjong table location entry at index {}", index, error)
                        return@repeat
                    }
                    if (seenTableIds.add(entry.tableId)) {
                        add(entry)
                    } else {
                        logger.warn("Skipped duplicate Mahjong table location entry for {} at index {}", entry.tableId, index)
                    }
                }
            }
            return MahjongTableLocationsSavedData(entries)
        }

        /** 這個索引目前的格式版本。 */
        const val CURRENT_VERSION: Int = 1

        /** 格式版本欄位名稱。 */
        const val NBT_KEY_VERSION: String = "Version"

        /** NBT list 欄位名稱。 */
        const val NBT_KEY_ENTRIES: String = "Entries"

        /** 桌子 UUID 欄位名稱。 */
        const val NBT_KEY_TABLE_ID: String = "TableId"

        /** Dimension identifier 欄位名稱。 */
        private const val NBT_KEY_DIMENSION: String = "Dimension"

        /** 方塊 X 座標欄位名稱。 */
        private const val NBT_KEY_X: String = "X"

        /** 方塊 Y 座標欄位名稱。 */
        private const val NBT_KEY_Y: String = "Y"

        /** 方塊 Z 座標欄位名稱。 */
        private const val NBT_KEY_Z: String = "Z"

        /** 位置 revision 欄位名稱。 */
        private const val NBT_KEY_REVISION: String = "Revision"
    }
}
