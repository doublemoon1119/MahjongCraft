package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeSavePublication
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSaveTarget
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.PreparedAuthoritativeSave
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadataCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterParticipantCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSelectionResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.migrateNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasTag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readByteArray
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

/**
 * 在同一份世界資料保存權威牌局與對應的角色快照。
 *
 * 寫入只讀取一次完整封套。角色區段無法解碼時保留其原始 NBT，牌局仍可更新。
 *
 * 外層 NBT、牌局區段與角色區段各自記錄格式版本，讀取時各自經自己的升級鏈升到目前版本。
 *
 * [close] 之後內容凍結：之後的牌局更新、等待角色刷新與角色切換都不生效，世界保存只寫出關閉當下的內容。
 *
 * @property codec 權威牌局 codec。
 * @param initialSnapshot 已載入的牌局。
 * @param characters 已驗證的角色資料。無法讀取時為 null。
 * @param registry 已登記的角色描述。
 * @property originalCharacterData 讀取失敗時須原樣保留的區段。
 * @property characterDataFailure 角色區段的讀取失敗。不代表牌局區段無法讀取。
 */
class MahjongAuthoritativeSavedData private constructor(
    private val codec: AuthoritativeStatePersistenceCodec,
    initialSnapshot: AuthoritativeStateSnapshot,
    characters: AiCharacterMetadata?,
    registry: AiCharacterRegistry,
    private val originalCharacterData: Tag?,
    val characterDataFailure: Throwable?,
) : MahjongSavedData() {
    /** 記錄保存容量與診斷的 logger。 */
    private val logger = mahjongCraftLogger(MahjongAuthoritativeSavedData::class)

    /** 不受網路序列化設定影響的角色 codec。 */
    private val characterCodec = AiCharacterMetadataCodec()

    /** 同一房間的加入、開局與刷新不共用同一份暫態擷取。 */
    private val participantCaptureScopes = ParticipantCaptureScopes()

    /** 同時保存權威與角色資料的單一來源。 */
    private val characterState = AiCharacterStateStore(registry, ::setDirty).apply { restore(initialSnapshot, characters) }

    /** 目前的權威牌局。與角色快照共用同一保存封套。 */
    val snapshot: AuthoritativeStateSnapshot get() = characterState.snapshot().authoritative

    /** 讀取一次完整保存封套，供歷史與角色同步取得同一版本。 */
    fun characterSnapshot(): AiCharacterStateSnapshot = characterState.snapshot()

    /**
     * 讓加入交易擷取預先驗證的外觀，結束後一律清除暫態資料。
     *
     * @param capture 交易外擷取的描述。
     * @param validate 取得同桌執行權後重新確認資格與描述，不得掛起或修改世界。
     * @param rejected 預檢過期時的拒絕結果。
     * @param action 會立即嘗試權威交易的加入操作。
     * @return 加入操作的結果。
     */
    internal suspend fun <T> withParticipant(
        capture: AiCharacterParticipantCapture,
        validate: () -> Boolean,
        rejected: () -> T,
        action: suspend () -> T,
    ): T = withParticipants(listOf(capture), validate, rejected, action)

    /**
     * 以同一個開局交易凍結全部已預檢的角色，結束後清除暫態描述。
     *
     * @param captures 同一次預檢的角色描述。沒有外部成員時可為空。
     * @param validate 取得同桌執行權後重新確認資格與描述，不得掛起或修改世界。
     * @param rejected 預檢過期時的拒絕結果。
     * @param action 會立即嘗試權威交易的開局操作。
     * @return 開局操作的結果。
     */
    internal suspend fun <T> withParticipants(
        captures: List<AiCharacterParticipantCapture>,
        validate: () -> Boolean,
        rejected: () -> T,
        action: suspend () -> T,
    ): T {
        if (captures.isEmpty()) return action()
        require(captures.map { it.roomInstanceId }.distinct().size == 1) { "Captures must belong to one room" }
        require(captures.map { it.playerId }.distinct().size == captures.size) { "Duplicate participant capture" }
        return participantCaptureScopes.withScope(captures.first().roomInstanceId) {
            currentCoroutineContext().ensureActive()
            if (!validate() || characterSnapshot().characters == null) return@withScope rejected()
            val prepared = mutableListOf<Uuid>()
            try {
                captures.forEach { capture ->
                    characterState.prepareParticipant(capture)
                    prepared += capture.playerId
                }
                action()
            } finally {
                prepared.forEach(characterState::releaseParticipant)
            }
        }
    }

    /**
     * 在已持有權威交易時更新等待成員的公開外觀，不改寫已開始場次。新的封套在許可之外準備，只有寫入經 [withinPermit]。
     *
     * @param authoritative 同一交易目前的完整狀態。
     * @param capture 已在世界執行緒驗證的描述。
     * @param withinPermit 在權威儲存的發布許可內執行寫入；許可已撤銷時回傳 null、不執行。
     * @return 已刷新時為 true。同一房間已有擷取時為 false，下輪再試；已經 [close] 或許可已撤銷時也為 false，容器不變。
     */
    internal fun refreshParticipant(
        authoritative: AuthoritativeStateSnapshot,
        capture: AiCharacterParticipantCapture,
        withinPermit: (() -> AuthoritativeSavePublication) -> AuthoritativeSavePublication?,
    ): Boolean = participantCaptureScopes.tryWithScope(capture.roomInstanceId) {
        characterState.prepareParticipant(capture)
        try {
            val prepared = characterState.prepareUpdate(authoritative)
            val published = prepared?.let { withinPermit { characterState.publish(it) } }
            when (published) {
                AuthoritativeSavePublication.PUBLISHED -> true
                AuthoritativeSavePublication.PUBLISHED_LATE -> true.also { logger.warn("A waiting character refresh may have missed the final world save") }
                AuthoritativeSavePublication.FROZEN, null -> false.also { logger.warn("Ignored a waiting character refresh that arrived after the save was frozen or the runtime ended") }
            }
        } finally {
            characterState.releaseParticipant(capture.playerId)
        }
    } ?: false

    /**
     * 直接更新牌局並擷取新場次的角色，不經權威儲存的發布許可。只供沒有權威儲存的情境（例如測試）使用；執行期的寫入經 [saveTarget]。
     *
     * @param snapshot 最新的權威狀態。已經 [close] 時不生效。
     * @return 寫入時為 true；已經 [close] 時為 false。
     */
    internal fun update(snapshot: AuthoritativeStateSnapshot): Boolean = characterState.update(snapshot)

    /**
     * 以這個容器作為權威狀態的存檔目標：準備時算好牌局與角色的新封套（中繼資料調和、建立索引），發布時只做一次比較交換與標記待保存。
     * 準備與發布之間封套只可能被 [close] 改變：容器已凍結時準備出的內容發布為 [AuthoritativeSavePublication.FROZEN]。
     *
     * @return 存檔目標。
     */
    fun saveTarget(): AuthoritativeStateSaveTarget = AuthoritativeStateSaveTarget { snapshot ->
        val prepared = characterState.prepareUpdate(snapshot)
        PreparedAuthoritativeSave { prepared?.let(characterState::publish) ?: AuthoritativeSavePublication.FROZEN }
    }

    /**
     * 凍結保存內容：之後的寫入都不生效，世界保存只寫出這時的內容。重複呼叫沒有作用。
     */
    fun close() {
        characterState.close()
    }

    /**
     * 在權威交易內變更房間角色，不允許對局中切換。
     *
     * @param authoritative 交易持有的權威狀態。
     * @param tableId 房間所在桌子。
     * @param playerId 該房間的 AI。
     * @param operatorId 發起選擇的玩家。
     * @param characterId 登記的角色 ID。
     * @param withinPermit 在權威儲存的發布許可內執行變更；許可已撤銷時回傳 null、不執行。
     * @return 權限與變更結果。已經 [close] 或許可已撤銷時為 [AiCharacterSelectionResult.DATA_UNAVAILABLE]，容器不變。
     */
    internal fun selectCharacter(
        authoritative: AuthoritativeStateSnapshot,
        tableId: Uuid,
        playerId: Uuid,
        operatorId: Uuid,
        characterId: String,
        withinPermit: (() -> AiCharacterSelectionResult) -> AiCharacterSelectionResult?,
    ): AiCharacterSelectionResult {
        var late = false
        val result = withinPermit {
            characterState.select(authoritative, tableId, playerId, operatorId, characterId).also { selected ->
                // 許可內就凍結：寫入與標記待保存之間凍結時，最後一次存檔可能沒有包含這次選擇。
                late = selected == AiCharacterSelectionResult.ACCEPTED && characterState.isClosed
            }
        }
        if (late) logger.warn("A character selection may have missed the final world save")
        if (result == null || (result == AiCharacterSelectionResult.DATA_UNAVAILABLE && characterState.isClosed)) {
            logger.warn("Ignored a character selection that arrived after the save was frozen or the runtime ended")
        }
        return result ?: AiCharacterSelectionResult.DATA_UNAVAILABLE
    }

    /**
     * 將同一封套內的牌局與角色一起保存，已凍結時是凍結的內容。無法讀取的角色區段保持原樣。
     *
     * @param nbt 世界提供的保存容器。
     * @return 寫入後的容器。
     */
    override fun writeData(nbt: CompoundTag): CompoundTag {
        val current = characterState.snapshot()
        val authoritative = current.authoritative
        val encoded = codec.encode(authoritative.rooms.values, authoritative.games.values, authoritative.historyRecordingState).encodeToByteArray()
        if (encoded.size > LARGE_STATE_WARNING_BYTES) {
            logger.warn("Authoritative state is unusually large and slows world saving: bytes={}, rooms={}, games={}, pendingHistoryEvents={}", encoded.size, authoritative.rooms.size, authoritative.games.size, authoritative.historyRecordingState.pendingEvents.size)
        }
        nbt.putInt(NBT_KEY_VERSION, FORMAT_VERSION)
        nbt.putByteArray(NBT_KEY_STATE, encoded)
        val metadata = current.characters
        when {
            metadata != null -> nbt.putByteArray(NBT_KEY_CHARACTERS, characterCodec.encode(metadata).encodeToByteArray())
            originalCharacterData != null -> nbt.put(NBT_KEY_CHARACTERS, originalCharacterData.copy())
            else -> nbt.remove(NBT_KEY_CHARACTERS)
        }
        return nbt
    }

    /** 保存容器的固定名稱與建立方式。 */
    companion object {
        /** 世界資料檔名稱。 */
        const val STORAGE_KEY: String = "${MinecraftModMetadata.MOD_ID}_authoritative_state"

        /** 權威區段的容量警告門檻。 */
        internal const val LARGE_STATE_WARNING_BYTES: Int = 1024 * 1024

        /** 外層 NBT 的格式版本。 */
        internal const val NBT_KEY_VERSION: String = "version"

        /** 目前寫出的外層 NBT 格式版本。 */
        const val FORMAT_VERSION: Int = 1

        /** 權威區段的 JSON UTF-8 位元組。 */
        internal const val NBT_KEY_STATE: String = "state"

        /**
         * 建立外層 NBT 的內建升級鏈。
         *
         * @return 目前版本為 [FORMAT_VERSION] 的升級鏈。
         */
        internal fun builtInMigrations(): ConsecutiveMigrations<CompoundTag> = ConsecutiveMigrations(
            formatName = "authoritative saved data",
            currentVersion = FORMAT_VERSION,
        )

        /** 角色區段的 JSON UTF-8 位元組。 */
        internal const val NBT_KEY_CHARACTERS: String = "characters"

        /**
         * 為沒有既有檔案的世界建立空保存資料。
         *
         * @param codec 權威牌局 codec。
         * @param registry 已登記的角色描述。
         * @return 可接受角色選擇的初始容器。
         */
        fun create(codec: AuthoritativeStatePersistenceCodec, registry: AiCharacterRegistry): MahjongAuthoritativeSavedData = MahjongAuthoritativeSavedData(
            codec = codec,
            initialSnapshot = AuthoritativeStateSnapshot(),
            characters = AiCharacterMetadata(emptyMap(), emptyMap()),
            registry = registry,
            originalCharacterData = null,
            characterDataFailure = null,
        )

        /**
         * 讀取世界資料。牌局失敗時拒絕載入，角色失敗時只隔離角色區段。
         *
         * @param nbt 已存在的世界資料。
         * @param codec 權威牌局 codec。
         * @param registry 已登記的角色描述。
         * @return 包含角色讀取狀態的保存容器。
         */
        fun fromNbt(
            nbt: CompoundTag,
            codec: AuthoritativeStatePersistenceCodec,
            registry: AiCharacterRegistry,
        ): MahjongAuthoritativeSavedData = fromNbt(
            nbt = nbt,
            codec = codec,
            registry = registry,
            migrations = builtInMigrations(),
            characterCodec = AiCharacterMetadataCodec(),
        )

        /**
         * 以指定的升級鏈讀取世界資料。先檢查並升級外層 NBT，再讀牌局區段與角色區段。
         *
         * @param nbt 已存在的世界資料。
         * @param codec 權威牌局 codec。
         * @param registry 已登記的角色描述。
         * @param migrations 外層 NBT 的升級鏈。
         * @param characterCodec 讀取角色區段的 codec，含角色區段自己的升級鏈。
         * @return 包含角色讀取狀態的保存容器。
         */
        internal fun fromNbt(
            nbt: CompoundTag,
            codec: AuthoritativeStatePersistenceCodec,
            registry: AiCharacterRegistry,
            migrations: ConsecutiveMigrations<CompoundTag>,
            characterCodec: AiCharacterMetadataCodec,
        ): MahjongAuthoritativeSavedData {
            require(nbt.hasTag(NBT_KEY_VERSION, Tag.TAG_INT)) { "Authoritative saved data is missing its format version" }
            val current = migrations.migrateNbt(nbt, NBT_KEY_VERSION)
            require(current.hasTag(NBT_KEY_STATE, Tag.TAG_BYTE_ARRAY)) { "Authoritative saved state is missing its byte array payload" }
            val decoded = codec.decode(current.readByteArray(NBT_KEY_STATE).decodeToString())
            val snapshot = AuthoritativeStateSnapshot(decoded.rooms, decoded.games, decoded.historyRecordingState)
            val original = current.get(NBT_KEY_CHARACTERS)?.copy()
            var failure: Throwable? = null
            val metadata = try {
                require(current.hasTag(NBT_KEY_CHARACTERS, Tag.TAG_BYTE_ARRAY)) { "Character saved state is missing its byte array payload" }
                characterCodec.decode(current.readByteArray(NBT_KEY_CHARACTERS).decodeToString(throwOnInvalidSequence = true)).also { loaded ->
                    val rosters = snapshot.rooms.mapValues { (_, room) -> room.aiPlayerStrategyKeys.keys } +
                        snapshot.games.mapValues { (_, game) -> game.aiPlayerStrategyKeys.keys }
                    require(loaded.selections.mapValues { (_, players) -> players.keys } == rosters) { "Character selections do not match the saved rosters" }
                    snapshot.games.values.forEach { game ->
                        require(loaded.matches[game.matchId]?.keys == game.aiPlayerStrategyKeys.keys) { "Character opening snapshot does not match the saved match roster" }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: Exception) {
                failure = cause
                null
            }
            return MahjongAuthoritativeSavedData(
                codec = codec,
                initialSnapshot = snapshot,
                characters = metadata,
                registry = registry,
                originalCharacterData = original,
                characterDataFailure = failure,
            )
        }
    }
}
