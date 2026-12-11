package com.doublemoon1119.mahjongcraft.platform.minecraft.character

import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeSavePublication
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 將角色選擇、開局外觀與牌局合成同一份不可變快照。
 *
 * 牌局更新由權威儲存的同步保存接點呼叫，只做記憶體計算，不呼叫角色工廠。分兩步：[prepareUpdate] 在發布許可之外算好新的封套，
 * [publish] 在許可內只做一次比較交換與標記待保存。角色切換與牌局提交以同一個原子參考比對，不能覆寫交錯完成的更新。
 *
 * [close] 之後內容凍結：之後的牌局更新與角色切換都不生效，[snapshot] 一直回傳關閉當下的內容，直到 [restore] 載入
 * 另一個 session 並重新開放。
 *
 * @property registry 已登記且凍結的角色描述。
 * @property changed 資料變更時通知平台需要保存。不可重入權威儲存。
 */
@OptIn(ExperimentalAtomicApi::class)
class AiCharacterStateStore(
    private val registry: AiCharacterRegistry,
    private val changed: () -> Unit,
) {
    /** 目前完整保存封套與是否已凍結。新實例尚未載入任何世界。 */
    private val state = AtomicReference(Envelope(AiCharacterStateSnapshot(AuthoritativeStateSnapshot(), null, Uuid.random(), 0L), closed = false))

    /** 加入前擷取的暫態描述，不會單獨保存或公開。 */
    private val preparedParticipants = AtomicReference<Map<Uuid, AiCharacterParticipantCapture>>(emptyMap())

    /**
     * 為即將提交的成員準備外觀，未加入的描述不進入保存快照。
     *
     * @param capture 脫離世界物件的預檢結果。
     */
    fun prepareParticipant(capture: AiCharacterParticipantCapture) {
        while (true) {
            val before = preparedParticipants.load()
            check(capture.playerId !in before) { "Participant capture already prepared" }
            if (preparedParticipants.compareAndSet(before, before + (capture.playerId to capture))) return
        }
    }

    /**
     * 提交或取消後釋放暫態擷取，不能留下可供下一次加入誤用的資料。
     *
     * @param playerId 該次分配的成員編號。
     */
    fun releaseParticipant(playerId: Uuid) {
        while (true) {
            val before = preparedParticipants.load()
            if (preparedParticipants.compareAndSet(before, before - playerId)) return
        }
    }

    /** 讀取一次即取得彼此對應的牌局與角色資料。關閉之後是關閉當下的內容，直到 [restore] 重新開放。 */
    fun snapshot(): AiCharacterStateSnapshot = state.load().snapshot

    /** 已經 [close]、還沒有 [restore] 重新開放時為 true。 */
    val isClosed: Boolean get() = state.load().closed

    /**
     * 凍結目前內容：之後的牌局更新與角色切換都不生效。重複呼叫回傳同一份內容。
     *
     * @return 凍結的內容。
     */
    fun close(): AiCharacterStateSnapshot {
        while (true) {
            val before = state.load()
            if (before.closed || state.compareAndSet(before, before.copy(closed = true))) return before.snapshot
        }
    }

    /**
     * 從單一封套建立一張桌子的公開同步資料。
     *
     * 呼叫端仍須檢查收件者是否可查看該桌。此方法不提供觀察授權。
     *
     * @param tableId 要查詢的桌子。
     * @return 可傳遞的完整角色資料。
     */
    fun syncSnapshot(tableId: Uuid): AiCharacterSyncSnapshot {
        val current = state.load().snapshot
        val metadata = current.characters
        val game = current.authoritative.games[tableId]
        val players = if (metadata == null) {
            emptyMap()
        } else if (game != null) {
            metadata.matchPlayers(game.matchId)
        } else {
            metadata.selectedPlayers(tableId).mapValues { (player, id) -> metadata.participant(player) ?: AiCharacterSnapshot(id, registry.find(id)) }
        }
        return AiCharacterSyncSnapshot(current.sessionId, current.revision, tableId, metadata != null, registry.definitions(), players, game?.matchId)
    }

    /**
     * 載入另一個 session 並重新開放寫入。不從目前登記內容重新產生歷史描述。
     *
     * @param authoritative 已解碼的牌局。
     * @param characters 已解碼的角色。null 代表不可用，保留原始保存資料。
     */
    fun restore(authoritative: AuthoritativeStateSnapshot, characters: AiCharacterMetadata?) {
        preparedParticipants.store(emptyMap())
        state.store(Envelope(AiCharacterStateSnapshot(authoritative, characters, Uuid.random(), 0L, claimedParticipants(authoritative)), closed = false))
    }

    /**
     * 擷取同一次提交的牌局與開局外觀，保留歷史仍引用的場次。等同 [prepareUpdate] 後立即 [publish]，不經發布許可。
     *
     * @param authoritative 新的權威牌局。
     * @return 已套用時為 true。已經 [close] 時為 false，內容不變。
     */
    fun update(authoritative: AuthoritativeStateSnapshot): Boolean {
        val prepared = prepareUpdate(authoritative) ?: return false
        return publish(prepared) != AuthoritativeSavePublication.FROZEN
    }

    /**
     * 依目前封套算好擷取 [authoritative] 之後的封套，不寫入。
     *
     * 呼叫端在同一個權威交易內接著 [publish]：所有寫入者都在權威交易內，準備與發布之間封套只可能被 [close] 改變。
     *
     * @param authoritative 新的權威牌局。
     * @return 準備好的更新。已經 [close] 時為 null。
     */
    fun prepareUpdate(authoritative: AuthoritativeStateSnapshot): PreparedCharacterUpdate? {
        val envelope = state.load()
        if (envelope.closed) return null
        val before = envelope.snapshot
        val reconcileNeeded = preparedParticipants.load().isNotEmpty() || needsReconcile(before.authoritative, authoritative)
        val metadata = before.characters?.let {
            if (reconcileNeeded) reconcile(it, authoritative) else it
        }
        val after = before.copy(
            authoritative = authoritative,
            characters = metadata,
            revision = nextRevision(before),
            claimedParticipants = if (reconcileNeeded) claimedParticipants(authoritative) else before.claimedParticipants,
        )
        return PreparedCharacterUpdate(expected = envelope, next = Envelope(after, closed = false))
    }

    /**
     * 以一次比較交換寫入 [prepared] 並標記待保存。不掛起、不呼叫 store。
     *
     * @param prepared [prepareUpdate] 準備好的更新。
     * @return 寫入並標記時為 [AuthoritativeSavePublication.PUBLISHED]；封套已凍結、沒有寫入時為 [AuthoritativeSavePublication.FROZEN]；
     *   寫入之後、標記完成之前凍結時為 [AuthoritativeSavePublication.PUBLISHED_LATE]，最後一次存檔可能沒有包含它。
     * @throws IllegalStateException 封套在準備之後被 [close] 以外的寫入改變，代表呼叫端沒有在權威交易內準備與發布。
     */
    fun publish(prepared: PreparedCharacterUpdate): AuthoritativeSavePublication {
        if (!state.compareAndSet(prepared.expected, prepared.next)) {
            check(state.load().closed) { "Character state changed between preparing and publishing an update" }
            return AuthoritativeSavePublication.FROZEN
        }
        changed()
        return if (state.load().closed) AuthoritativeSavePublication.PUBLISHED_LATE else AuthoritativeSavePublication.PUBLISHED
    }

    /**
     * 讓房主為等待中的 AI 指定已登記的角色。
     *
     * 呼叫端必須在權威交易內執行，讓開局與角色切換使用相同的序列化邊界。
     *
     * @param authoritative 同一權威交易讀到的狀態。
     * @param tableId 房間所在桌子。
     * @param aiPlayerId 該房間的 AI。
     * @param operatorId 發起選擇的玩家。
     * @param characterId 要選擇的完整角色 ID。
     * @return 檢查與套用結果。已經 [close] 時為 [AiCharacterSelectionResult.DATA_UNAVAILABLE]，內容不變。
     */
    fun select(
        authoritative: AuthoritativeStateSnapshot,
        tableId: Uuid,
        aiPlayerId: Uuid,
        operatorId: Uuid,
        characterId: String,
    ): AiCharacterSelectionResult {
        while (true) {
            val envelope = state.load()
            if (envelope.closed) return AiCharacterSelectionResult.DATA_UNAVAILABLE
            val before = envelope.snapshot
            val metadata = before.characters ?: return AiCharacterSelectionResult.DATA_UNAVAILABLE
            check(before.authoritative == authoritative) { "Character selection must use the current authoritative transaction" }
            val room = authoritative.rooms[tableId] ?: return AiCharacterSelectionResult.ROOM_NOT_FOUND
            if (room.hostId != operatorId) return AiCharacterSelectionResult.NOT_HOST
            if (aiPlayerId !in room.aiPlayerStrategyKeys) return AiCharacterSelectionResult.NOT_AI_MEMBER
            if (aiPlayerId in room.admission.memberIdentities) return AiCharacterSelectionResult.SOURCE_MANAGED
            if (registry.find(characterId) == null) return AiCharacterSelectionResult.UNKNOWN_CHARACTER
            val selected = metadata.selections
            if (selected[tableId]?.get(aiPlayerId) == characterId) return AiCharacterSelectionResult.ACCEPTED
            val updated = AiCharacterMetadata(
                selections = selected + (tableId to (selected[tableId].orEmpty() + (aiPlayerId to characterId))),
                matches = metadata.matches,
                participants = metadata.participants,
            )
            if (state.compareAndSet(envelope, Envelope(before.copy(characters = updated, revision = nextRevision(before)), closed = false))) {
                changed()
                return AiCharacterSelectionResult.ACCEPTED
            }
        }
    }

    /**
     * 只有成員、場次或歷史保留範圍變更時重建角色 map。一般摸打沿用原有角色資料。
     *
     * @param before 前一次牌局。
     * @param after 這次牌局。
     * @return 必須更新角色生命週期時為 true。
     */
    private fun needsReconcile(before: AuthoritativeStateSnapshot, after: AuthoritativeStateSnapshot): Boolean {
        if (before.rooms.keys != after.rooms.keys || before.games.keys != after.games.keys) return true
        if (after.rooms.any { (id, room) -> before.rooms[id]?.aiPlayerStrategyKeys?.keys != room.aiPlayerStrategyKeys.keys || before.rooms[id]?.admission != room.admission }) return true
        if (after.games.any { (id, game) ->
                val previous = before.games[id]
                previous == null || previous.matchId != game.matchId || previous.aiPlayerStrategyKeys.keys != game.aiPlayerStrategyKeys.keys
            }
        ) {
            return true
        }
        val previous = before.historyRecordingState
        val next = after.historyRecordingState
        return previous.nextSequenceByMatchId.keys != next.nextSequenceByMatchId.keys ||
            previous.decisionsByMatchId.keys != next.decisionsByMatchId.keys ||
            previous.terminalByMatchId.keys != next.terminalByMatchId.keys ||
            previous.transfersByMatchId.keys != next.transfersByMatchId.keys ||
            (previous.pendingEvents !== next.pendingEvents && previous.pendingEvents.map { it.matchId }.toSet() != next.pendingEvents.map { it.matchId }.toSet())
    }

    /**
     * 為目前成員補上固定預設，並只為新場次擷取描述。
     *
     * @param metadata 這次更新前的角色資料。
     * @param authoritative 更新後的權威牌局。
     * @return 維持相同歷史來源的角色資料。
     */
    private fun reconcile(metadata: AiCharacterMetadata, authoritative: AuthoritativeStateSnapshot): AiCharacterMetadata {
        val activeAdmissions = authoritative.rooms.values.map { it.admission } + authoritative.games.values.map { it.roomAdmission }
        val activeIdentities = activeAdmissions.flatMap { it.memberIdentities.keys + it.excludedParticipants.values }.toSet()
        val participants = metadata.participants.filterKeys { it in activeIdentities }.toMutableMap()
        val prepared = preparedParticipants.load()
        activeAdmissions.forEach { admission ->
            (admission.memberIdentities + admission.excludedParticipants.entries.associate { (identity, player) -> player to identity }).forEach { (player, identity) ->
                val capture = prepared[player]
                if (capture != null && capture.roomInstanceId == admission.instanceId && capture.identity == identity) {
                    participants[player] = capture.appearance
                }
            }
        }
        val previousSelections = metadata.selections
        val rosters = authoritative.rooms.mapValues { (_, room) -> room.aiPlayerStrategyKeys.keys } +
            authoritative.games.mapValues { (_, game) -> game.aiPlayerStrategyKeys.keys }
        val selections = rosters.mapValues { (tableId, players) ->
            players.associateWith { playerId -> participants[playerId]?.characterId ?: previousSelections[tableId]?.get(playerId) ?: BuiltInAiCharacters.TILE_MASCOT_ID }
        }
        val history = authoritative.historyRecordingState
        val retained = buildSet {
            authoritative.games.values.mapTo(this) { it.matchId }
            addAll(history.nextSequenceByMatchId.keys)
            history.pendingEvents.mapTo(this) { it.matchId }
            addAll(history.decisionsByMatchId.keys)
            addAll(history.terminalByMatchId.keys)
            addAll(history.transfersByMatchId.keys)
        }
        val matches = metadata.matches.filterKeys { it in retained }.toMutableMap()
        authoritative.games.values.forEach { game ->
            if (game.matchId !in matches) {
                matches[game.matchId] = game.aiPlayerStrategyKeys.keys.associateWith { playerId ->
                    val id = selections[game.id]?.get(playerId) ?: BuiltInAiCharacters.TILE_MASCOT_ID
                    AiCharacterSnapshot(
                        displayName = participants[playerId]?.displayName,
                        characterId = id,
                        definition = AiCharacterMatchAppearance.capture(
                            definition = participants[playerId]?.definition ?: registry.find(id),
                            matchId = game.matchId,
                            playerId = playerId,
                        ),
                    )
                }
            }
        }
        return AiCharacterMetadata(selections, matches, participants)
    }

    /**
     * 在名冊變更時建立來源索引，空席查詢不再逐局掃描。
     *
     * @param authoritative 同一次提交的權威名冊。
     * @return 來源身分對應到已認領的場地。
     */
    private fun claimedParticipants(authoritative: AuthoritativeStateSnapshot): Map<RoomParticipantIdentity, Uuid> = (
        authoritative.rooms.values.flatMap { room -> room.admission.memberIdentities.values.map { it to room.id } } +
            authoritative.games.values.flatMap { game -> game.roomAdmission.memberIdentities.values.map { it to game.id } }
        ).toMap()

    /**
     * 取得嚴格遞增的版本，避免溢位後誤收舊同步。
     *
     * @param before 更新前的封套。
     * @return 下一個版本。
     */
    private fun nextRevision(before: AiCharacterStateSnapshot): Long {
        check(before.revision < Long.MAX_VALUE) { "Character state revision exhausted" }
        return before.revision + 1L
    }

    /**
     * 保存封套與凍結狀態，以同一個原子參考比對（比對參照，不比對內容）。
     *
     * @property snapshot 目前或凍結的內容。
     * @property closed 已凍結時為 true。
     */
    internal data class Envelope(val snapshot: AiCharacterStateSnapshot, val closed: Boolean)
}
