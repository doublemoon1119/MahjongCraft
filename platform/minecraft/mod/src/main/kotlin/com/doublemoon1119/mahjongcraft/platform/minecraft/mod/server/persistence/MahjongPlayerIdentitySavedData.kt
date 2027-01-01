package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.migrateNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.compoundAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import java.util.UUID
import kotlin.uuid.toJavaUuid

/**
 * 以伺服器存檔根目錄為範圍保存玩家 UUID 與最後已知普通名稱的可重建索引。
 *
 * @param initialNames 從既有世界存檔載入的玩家名稱對應。
 */
class MahjongPlayerIdentitySavedData private constructor(
    initialNames: Map<UUID, String>,
) : MahjongSavedData() {
    /** 目前已知的玩家普通名稱，不含聊天樣式或互動資料。 */
    private val names = initialNames.toMutableMap()

    /**
     * 取得供非持久化呈現服務使用的不可變名稱快照。
     *
     * @return 玩家 UUID 與最後已知普通名稱的對應快照。
     */
    fun snapshot(): Map<UUID, String> = names.toMap()

    /**
     * 取得指定 UUID 的最後已知名稱。
     *
     * @param playerId 玩家 UUID。
     * @return 最後已知普通名稱。尚未記錄時為 null。
     */
    fun nameOf(playerId: UUID): String? = names[playerId]

    /**
     * 更新玩家名稱並標記世界存檔需要寫入。
     *
     * @param playerId 玩家 UUID。
     * @param name 玩家普通名稱。
     * @return 名稱有變更且已寫入索引時為 true。
     */
    fun remember(playerId: UUID, name: String): Boolean {
        val normalized = name.trim()
        if (normalized.isEmpty() || normalized.length > MAX_NAME_LENGTH) return false
        if (names[playerId] == normalized) return false
        names[playerId] = normalized
        setDirty()
        return true
    }

    /**
     * 將索引連同獨立格式版本寫入 NBT。
     *
     * @param nbt Minecraft 要寫入的 NBT compound。
     * @return 寫入完成的 [nbt]。
     */
    override fun writeData(nbt: CompoundTag): CompoundTag {
        nbt.putInt(NBT_KEY_VERSION, CURRENT_VERSION)
        val entries = ListTag()
        names.forEach { (playerId, name) ->
            entries.add(
                CompoundTag().apply {
                    putString(NBT_KEY_PLAYER_ID, playerId.toString())
                    putString(NBT_KEY_NAME, name)
                },
            )
        }
        nbt.put(NBT_KEY_ENTRIES, entries)
        return nbt
    }

    companion object {
        private val logger = mahjongCraftLogger(MahjongPlayerIdentitySavedData::class)

        /** Minecraft 保存世界資料時使用的伺服器級索引 key。 */
        const val STORAGE_KEY: String = "${MinecraftModMetadata.MOD_ID}_player_identity"

        /** 建立空白身分索引。 */
        fun create(): MahjongPlayerIdentitySavedData = MahjongPlayerIdentitySavedData(emptyMap())

        /**
         * 從可重建 NBT 索引載入玩家名稱。單筆錯誤不影響世界載入。
         *
         * @param nbt Minecraft 讀出的身分索引 NBT。
         * @return 載入完成的身分索引。格式錯誤時回傳空索引。
         */
        fun fromNbt(nbt: CompoundTag): MahjongPlayerIdentitySavedData = fromNbt(nbt, builtInMigrations())

        /**
         * 以指定的升級鏈載入身分索引。舊版先升級到目前版本；較新、無法升級或升級步驟失敗時回傳空索引。
         * 升級在複本上進行，傳入的 NBT 不會被改動。
         *
         * @param saved Minecraft 讀出的身分索引 NBT。
         * @param migrations 身分索引的升級鏈。
         * @return 載入完成的身分索引。格式錯誤時回傳空索引。
         */
        internal fun fromNbt(saved: CompoundTag, migrations: ConsecutiveMigrations<CompoundTag>): MahjongPlayerIdentitySavedData {
            if (!saved.hasTag(NBT_KEY_VERSION, Tag.TAG_INT)) {
                logger.error("Ignoring player identity index because the format version is missing")
                return create()
            }
            val nbt = try {
                migrations.migrateNbt(saved, NBT_KEY_VERSION)
            } catch (unsupported: PersistenceVersionException) {
                logger.error("Ignoring player identity index: {}", unsupported.message)
                return create()
            } catch (failed: Exception) {
                logger.error("Ignoring player identity index because upgrading it failed", failed)
                return create()
            }
            if (!nbt.hasTag(NBT_KEY_ENTRIES, Tag.TAG_LIST)) {
                logger.error("Ignoring player identity index because the entries field is missing or invalid")
                return create()
            }
            val names = buildMap {
                val entries = nbt.readList(NBT_KEY_ENTRIES, Tag.TAG_COMPOUND)
                repeat(entries.size) { index ->
                    runCatching {
                        val entry = entries.compoundAt(index)
                        require(entry.hasTag(NBT_KEY_PLAYER_ID, Tag.TAG_STRING))
                        require(entry.hasTag(NBT_KEY_NAME, Tag.TAG_STRING))
                        val playerId = parseCanonicalUuid(entry.readString(NBT_KEY_PLAYER_ID)).toJavaUuid()
                        val name = entry.readString(NBT_KEY_NAME).trim()
                        require(name.isNotEmpty() && name.length <= MAX_NAME_LENGTH)
                        put(playerId, name)
                    }.onFailure { error ->
                        logger.error("Skipped an unreadable player identity entry at index {}", index, error)
                    }
                }
            }
            return MahjongPlayerIdentitySavedData(names)
        }

        /** 目前的身分索引格式版本。 */
        const val CURRENT_VERSION: Int = 1

        /**
         * 建立身分索引的內建升級鏈。
         *
         * @return 目前版本為 [CURRENT_VERSION] 的升級鏈。
         */
        internal fun builtInMigrations(): ConsecutiveMigrations<CompoundTag> = ConsecutiveMigrations(
            formatName = "player identity index",
            currentVersion = CURRENT_VERSION,
        )

        /** Minecraft 普通玩家名稱允許的最大字元數。 */
        private const val MAX_NAME_LENGTH = 16

        /** NBT 格式版本欄位名稱。 */
        private const val NBT_KEY_VERSION = "Version"

        /** NBT 玩家項目清單欄位名稱。 */
        private const val NBT_KEY_ENTRIES = "Entries"

        /** NBT 玩家 UUID 欄位名稱。 */
        private const val NBT_KEY_PLAYER_ID = "PlayerId"

        /** NBT 普通名稱欄位名稱。 */
        private const val NBT_KEY_NAME = "Name"
    }
}
