package com.doublemoon1119.mahjongcraft.platform.minecraft.character

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.migrateJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * 角色保存資料的固定格式。不使用網路 JSON 設定，也不依賴目前登記的 provider。
 *
 * 保存內容記錄自身的格式版本，讀取時先經 [migrations] 升級到目前版本再解碼。
 *
 * @property migrations 角色保存資料的升級鏈。
 */
class AiCharacterMetadataCodec(
    private val migrations: ConsecutiveMigrations<JsonObject> = builtInMigrations(),
) {
    /** 嚴格保存所有欄位，包括可空欄位。 */
    internal val format = Json {
        encodeDefaults = true
        explicitNulls = true
    }

    /** 保存內容的結構，給格式結構檔比對。 */
    internal val descriptor: SerialDescriptor = MetadataDto.serializer().descriptor

    /**
     * 將角色資料轉成可保存的文字。
     *
     * @param metadata 同一保存封套中的角色資料。
     * @return 完整保存內容。
     */
    fun encode(metadata: AiCharacterMetadata): String = format.encodeToString(
        value = MetadataDto(
            formatVersion = FORMAT_VERSION,
            participants = metadata.participants.entries.sortedBy { it.key.toString() }.map { (player, snapshot) -> SnapshotDto(player.toString(), snapshot.characterId, snapshot.definition?.toPersistenceDefinitionDto(), snapshot.displayName) },
            selections = metadata.selections.entries.sortedBy { it.key.toString() }.map { (table, players) ->
                SelectionDto(table.toString(), players.entries.sortedBy { it.key.toString() }.map { (player, character) -> ChoiceDto(player.toString(), character) })
            },
            matches = metadata.matches.entries.sortedBy { it.key.toString() }.map { (match, players) ->
                MatchDto(
                    matchId = match.toString(),
                    players = players.entries.sortedBy { it.key.toString() }.map { (player, snapshot) ->
                        SnapshotDto(player.toString(), snapshot.characterId, snapshot.definition?.toPersistenceDefinitionDto(), snapshot.displayName)
                    },
                )
            },
        ),
    )

    /**
     * 嚴格讀取保存資料，不以目前角色描述取代歷史內容。舊版內容先升級到目前版本。
     *
     * @param encoded 完整保存文字。
     * @return 已驗證的獨立角色資料。
     * @throws PersistenceVersionException 內容來自較新版本或無法升級時。
     */
    fun decode(encoded: String): AiCharacterMetadata {
        val document = migrations.migrateJson(format.parseToJsonElement(encoded).jsonObject, VERSION_KEY)
        val dto = format.decodeFromJsonElement(MetadataDto.serializer(), document)
        require(dto.selections.distinctBy { parseCanonicalUuid(it.tableId) }.size == dto.selections.size) { "Duplicate character selection table" }
        require(dto.matches.distinctBy { parseCanonicalUuid(it.matchId) }.size == dto.matches.size) { "Duplicate character snapshot match" }
        require(dto.participants.distinctBy { parseCanonicalUuid(it.playerId) }.size == dto.participants.size) { "Duplicate participant appearance" }
        return AiCharacterMetadata(
            participants = dto.participants.associate { parseCanonicalUuid(it.playerId) to AiCharacterSnapshot(it.characterId, it.definition?.toDefinition(), it.displayName) },
            selections = dto.selections.associate { entry ->
                require(entry.players.distinctBy { parseCanonicalUuid(it.playerId) }.size == entry.players.size) { "Duplicate character selection player" }
                parseCanonicalUuid(entry.tableId) to entry.players.associate { parseCanonicalUuid(it.playerId) to it.characterId }
            },
            matches = dto.matches.associate { entry ->
                require(entry.players.distinctBy { parseCanonicalUuid(it.playerId) }.size == entry.players.size) { "Duplicate character snapshot player" }
                parseCanonicalUuid(entry.matchId) to entry.players.associate { player ->
                    parseCanonicalUuid(player.playerId) to AiCharacterSnapshot(player.characterId, player.definition?.toDefinition(), player.displayName)
                }
            },
        )
    }

    /**
     * 保存區段根資料。
     *
     * @property formatVersion 保存格式的版本。
     * @property selections 目前選擇。
     * @property matches 各場固定外觀。
     * @property participants 關聯成員及暫時排除者的描述，隨房間生命週期清理。
     */
    @Serializable
    private data class MetadataDto(
        val formatVersion: Int,
        val selections: List<SelectionDto>,
        val matches: List<MatchDto>,
        val participants: List<SnapshotDto>,
    )

    /**
     * 一張桌子的角色選擇。
     *
     * @property tableId 桌子 UUID。
     * @property players 該桌各 AI 的選擇。
     */
    @Serializable
    private data class SelectionDto(val tableId: String, val players: List<ChoiceDto>)

    /**
     * 一名 AI 的目前選擇。
     *
     * @property playerId AI UUID。
     * @property characterId 角色 ID。
     */
    @Serializable
    private data class ChoiceDto(val playerId: String, val characterId: String)

    /**
     * 一場對局的固定角色。
     *
     * @property matchId 場次 UUID。
     * @property players 開局時各 AI 的描述。
     */
    @Serializable
    private data class MatchDto(val matchId: String, val players: List<SnapshotDto>)

    /**
     * 開局時一名 AI 的外觀。
     *
     * @property playerId AI UUID。
     * @property characterId 保留的角色 ID。
     * @property definition 當時可取得的描述。
     * @property displayName 當場普通名稱。
     */
    @Serializable
    private data class SnapshotDto(
        val playerId: String,
        val characterId: String,
        val definition: AiCharacterDefinitionPersistenceDto?,
        val displayName: String?,
    )

    /** 保存格式的版本與內建升級鏈。 */
    companion object {
        /** 目前寫出的保存格式版本。 */
        const val FORMAT_VERSION: Int = 1

        /** 保存內容記錄版本的欄位名稱。 */
        private const val VERSION_KEY: String = "formatVersion"

        /**
         * 建立角色保存資料的內建升級鏈。
         *
         * @return 目前版本為 [FORMAT_VERSION] 的升級鏈。
         */
        fun builtInMigrations(): ConsecutiveMigrations<JsonObject> = ConsecutiveMigrations(
            formatName = "AI character metadata",
            currentVersion = FORMAT_VERSION,
        )
    }
}
