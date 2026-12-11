package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.persistence.format.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateCleaner
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateRestorer
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeRuntimeEndedException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateBusyException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterParticipantCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAdmissionHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 將單次 Minecraft server session 與其 overworld [MahjongAuthoritativeSavedData] 接起來。
 *
 * 每個世界執行期只在啟動時嘗試一次還原存檔的權威狀態，而且在呈現佇列開放收件之前。之後的流程與呈現工作都屬於這次還原的狀態，
 * 不會遇到同一個執行期再讀一次存檔。
 *
 * 生命週期只往前走：未開始 → 接上中 → 已接上 → 已拆下。拆下是終點，之後不能再接上；接上中途被拆下時，接上的路徑凍結它讀到的容器、
 * 不安裝存檔目標。啟動失敗與停止都以 [retire] 結束這個執行階段的權威寫入。
 *
 * @property codec 編碼與解碼權威狀態的持久化 codec。
 * @property store 目前的權威狀態儲存庫。
 * @property stateRestorer 將持久化快照還原到領域儲存庫。
 * @property stateCleaner 初始化失敗時清除本次 session 的衍生記憶體，不寫回存檔。
 * @property characterRegistry 已凍結的角色描述登記表。
 * @property dataStatus 回報牌局或角色區段的讀取失敗。
 * @property presentationAdmission 這個世界執行期的呈現佇列是否曾經開放收件。
 */
class AuthoritativeStatePersistence(
    private val codec: AuthoritativeStatePersistenceCodec,
    private val store: AuthoritativeStateStore,
    private val stateRestorer: ServerSessionStateRestorer,
    private val stateCleaner: ServerSessionStateCleaner,
    private val characterRegistry: AiCharacterRegistry,
    private val dataStatus: MahjongDataStatus,
    private val presentationAdmission: PresentationAdmissionHistory,
) {
    private val logger = mahjongCraftLogger(AuthoritativeStatePersistence::class)

    /** 目前的生命週期。以參照比較交換，接上與拆下誰先由它決定。 */
    private val lifecycle = AtomicReference<PersistenceLifecycle>(PersistenceLifecycle.Unstarted)

    /** 目前 server session 使用的 Minecraft saved data。只有已接上時存在。 */
    private val savedData: MahjongAuthoritativeSavedData?
        get() = (lifecycle.get() as? PersistenceLifecycle.Attached)?.container

    /** 這個世界執行期已嘗試過還原存檔。在讀取資料之前設定，失敗、取消與脫離之後都保留。 */
    private var restoreAttempted = false

    /**
     * 讀取 [server] 所屬世界的保存容器。
     *
     * @param server 要載入權威狀態的 Minecraft 伺服器。
     * @return 這個世界的保存容器。世界還沒有麻將資料時為新的空容器。
     */
    private fun loadSavedData(server: MinecraftServer): MahjongAuthoritativeSavedData = loadSavedDataStrict(
        server = server,
        key = MahjongAuthoritativeSavedData.STORAGE_KEY,
        decode = { nbt -> MahjongAuthoritativeSavedData.fromNbt(nbt, codec, characterRegistry) },
        create = { MahjongAuthoritativeSavedData.create(codec, characterRegistry) },
    )

    /**
     * 載入權威狀態，還原之後安裝存檔目標。
     *
     * 失敗、取消或中途被拆下時以 [retire] 結束權威寫入，並凍結讀到的容器。
     *
     * @param load 讀取這次 session 的保存容器。失敗不可轉成空狀態。
     * @param revokeTimeout 失敗時等待進行中發布許可的上限。
     * @throws IllegalStateException 已經接上或拆下過。
     * @throws AuthoritativeRuntimeEndedException 接上途中已被拆下。
     */
    private suspend fun attach(load: () -> MahjongAuthoritativeSavedData, revokeTimeout: Duration) {
        val entering = PersistenceLifecycle.Attaching(container = null)
        check(lifecycle.compareAndSet(PersistenceLifecycle.Unstarted, entering)) { "Authoritative persistence was already attached or detached in this world runtime" }
        var loaded: MahjongAuthoritativeSavedData? = null
        try {
            val state = attachPersistenceState(
                load = {
                    load().also { container ->
                        loaded = container
                        if (!lifecycle.compareAndSet(entering, PersistenceLifecycle.Attaching(container))) throw AuthoritativeRuntimeEndedException()
                    }
                },
                initialize = { state ->
                    store.load(state.snapshot)
                    val restoreResult = stateRestorer.restore(state.snapshot)
                    restoreResult.membershipConflicts.forEach { conflict ->
                        logger.warn(
                            "Skipped restoring membership for player {} because saved state references multiple tables: {}",
                            conflict.playerId,
                            conflict.venueIds,
                        )
                    }
                    logger.debug(
                        "Attached authoritative persistence with {} room(s), {} game(s), and {} membership conflict(s)",
                        state.snapshot.rooms.size,
                        state.snapshot.games.size,
                        restoreResult.membershipConflicts.size,
                    )
                    // 完整還原成功後才安裝存檔目標，合法的還原調整在安裝時交給世界保存容器。
                    store.installSaveTarget(state.saveTarget())
                    val holding = lifecycle.get()
                    if (holding !is PersistenceLifecycle.Attaching || holding.container !== state || !lifecycle.compareAndSet(holding, PersistenceLifecycle.Attached(state))) {
                        throw AuthoritativeRuntimeEndedException()
                    }
                },
                cleanupFailedAttach = {
                    withContext(NonCancellable) {
                        // 先讓排隊中的場地寫入失敗，撤銷等待期間不再有寫入取得場地。
                        store.closeVenueWrites()
                        if (!retire(revokeTimeout)) logger.error("Publish permits were still in flight when a failed attach ended the authoritative runtime; a save may be lost")
                        // 拆下之前就讀到、還沒登記到生命週期的容器也凍結。
                        loaded?.close()
                        stateCleaner.clear()
                    }
                },
            )
            state.characterDataFailure?.let { cause ->
                logger.warn("AI character data could not be read; its original section is preserved and character changes are disabled", cause)
                dataStatus.report(MahjongDataProblem(MahjongDataSource.AI_CHARACTERS, savedDataDisplayPath(MahjongAuthoritativeSavedData.STORAGE_KEY), classifyDataLoadFailure(cause)))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            logger.error("Failed to attach authoritative persistence for the current server session", exception)
            throw exception
        }
    }

    /** 取得同一版本的牌局與角色快照。沒有有效 session 時為 null。 */
    fun characterSnapshot(): AiCharacterStateSnapshot? = savedData?.characterSnapshot()

    /**
     * 在目前 session 的保存封套內提交外部實體成員。
     *
     * @param capture 預檢已擷取的描述。
     * @param validate 取得執行權後立即重新驗證來源、席位與公開描述。
     * @param rejected 預檢失效的結果。
     * @param action 不等待權威鎖的加入操作。
     * @return 加入操作的結果。沒有保存 session 時拒絕。
     */
    internal suspend fun <T> withParticipant(
        capture: AiCharacterParticipantCapture,
        validate: () -> Boolean,
        rejected: () -> T,
        action: suspend () -> T,
    ): T {
        val saved = savedData ?: return rejected()
        return saved.withParticipant(capture, { savedData === saved && validate() }, rejected, action)
    }

    /**
     * 讓開局交易使用同一次預檢的全部角色，不在交易內呼叫原生工廠。
     *
     * @param captures 本次開局的外觀。
     * @param validate 取得執行權後立即重新驗證來源、席位與公開描述。
     * @param rejected 預檢失效的結果。
     * @param action 不等待權威鎖的開局操作。
     * @return 開局操作的結果。
     */
    internal suspend fun <T> withParticipants(
        captures: List<AiCharacterParticipantCapture>,
        validate: () -> Boolean,
        rejected: () -> T,
        action: suspend () -> T,
    ): T {
        if (captures.isEmpty()) return action()
        val saved = savedData ?: return rejected()
        return saved.withParticipants(captures, { savedData === saved && validate() }, rejected, action)
    }

    /**
     * 只在原 session 與房間仍相同時刷新等待角色，不讓世界回呼進入鎖內。
     *
     * @param expected 等待房間的預檢狀態。
     * @param sessionId 預檢所屬的保存 session。
     * @param capture 已脫離原生物件的外觀。
     * @return 完成更新或本來即相同時為 true。
     */
    internal suspend fun refreshParticipant(expected: Room, sessionId: Uuid, capture: AiCharacterParticipantCapture): Boolean = try {
        store.update(waitForLock = false) { current ->
            val saved = savedData
            val metadata = saved?.characterSnapshot()
            val accepted = current.rooms[expected.id] == expected &&
                metadata?.sessionId == sessionId &&
                expected.admission.instanceId == capture.roomInstanceId &&
                (expected.admission.memberIdentities[capture.playerId] == capture.identity || expected.admission.excludedParticipants[capture.identity] == capture.playerId) &&
                metadata.characters != null
            if (!accepted) return@update AuthoritativeStateUpdate(current, false)
            val refreshed = metadata.characters?.participant(capture.playerId) == capture.appearance ||
                saved.refreshParticipant(current, capture) { publish -> store.withinPublishPermit(publish) }
            AuthoritativeStateUpdate(current, refreshed)
        }
    } catch (_: AuthoritativeStateBusyException) {
        false
    } catch (_: AuthoritativeRuntimeEndedException) {
        false
    }

    /**
     * 拆下：之後不能再接上，關閉存檔目標，再凍結保存容器。Minecraft 仍持有容器，會在既有世界保存流程中寫出凍結的內容；
     * 之後才到的提交、等待角色刷新與角色切換都不生效。不取權威交易鎖；可重複呼叫。
     *
     * 呼叫端應先撤銷權威寫入（[retire] 依序做完），否則撤銷之前領到許可的寫入可能碰上已凍結的容器而被拒絕。
     */
    fun detach() {
        var previous: PersistenceLifecycle
        var detached: PersistenceLifecycle.Detached
        do {
            previous = lifecycle.get()
            // 已拆下時沿用同一個狀態：它保留拆下時的容器，並行的拆下也會自己凍結它，不會在第一個拆下者凍結之前就返回。
            detached = previous as? PersistenceLifecycle.Detached ?: PersistenceLifecycle.Detached(previous.container)
        } while (!lifecycle.compareAndSet(previous, detached))
        // 先關閉目標再凍結：關閉之後才完成的安裝不會留下仍接著的目標。
        store.closeSaveTarget()
        detached.container?.close()
        if (previous !is PersistenceLifecycle.Detached) logger.debug("Detached authoritative persistence from the current server session")
    }

    /**
     * 結束這個執行階段的權威寫入：撤銷寫入租約並有上限地等待進行中的發布許可，以 [fenceWithoutWaiting] 拆下並凍結保存容器，最後讓權威狀態
     * 退休。等待被取消或中斷時也一定拆下並凍結，但不退休：退休會通知訂閱者，留給沒有被中斷的呼叫。
     * 不取權威交易鎖：卡在候選計算中的寫入不會擋住它。可重複呼叫。
     *
     * 等待以呼叫端協程情境的時間計時。停止流程與啟動的最後退路在只用來等待的專屬執行緒上呼叫，讓退休喚醒的訂閱者經派送恢復；接上失敗的清理
     * 在啟動流程的伺服器執行緒上呼叫，那時還沒有開始會收到退休通知的世界服務。
     *
     * @param revokeTimeout 等待進行中發布許可的上限。
     * @return 進行中的許可都在期限內結束時為 true。false 時之後醒來的持有者碰上已凍結的容器，它的寫入可能遺失，由呼叫端回報。
     */
    suspend fun retire(revokeTimeout: Duration): Boolean {
        var revoked = false
        try {
            revoked = store.revokeWrites(revokeTimeout)
        } finally {
            fenceWithoutWaiting()
        }
        store.retire()
        return revoked
    }

    /**
     * 不等待進行中的發布許可就擋下權威寫入：撤銷寫入租約，再拆下（[detach]）並凍結保存容器。不發出狀態、不通知訂閱者，所以可在任何執行緒
     * 呼叫，包括伺服器執行緒；可重複呼叫。權威狀態沒有退休，讀取照舊，寫入一律失敗。
     *
     * 撤銷之前領到許可、還在許可內的寫入碰上已凍結的保存容器時被拒絕並回報，它的變更不會進入世界保存。
     */
    fun fenceWithoutWaiting() {
        store.revokeWritesWithoutWaiting()
        detach()
    }

    /**
     * 載入權威狀態。無法讀取時不中斷伺服器啟動，改為停用本次 session 的麻將功能。
     *
     * @param server 要載入權威狀態的 Minecraft 伺服器。
     * @param revokeTimeout 失敗時等待進行中發布許可的上限。
     * @return 成功接上時為 true。無法讀取、已停用麻將功能時為 false。
     * @throws IllegalStateException 已經接上、這個世界執行期已嘗試過還原，或呈現佇列已開放過收件時。不讀取資料、不改變權威狀態。
     */
    suspend fun attachOrDisable(server: MinecraftServer, revokeTimeout: Duration): Boolean = attachOrDisable(revokeTimeout) { loadSavedData(server) }

    /**
     * 以 [load] 讀取保存容器並載入權威狀態，無法讀取或還原時停用本次 session 的麻將功能。
     *
     * @param revokeTimeout 失敗時等待進行中發布許可的上限。
     * @param load 讀取這次 session 的保存容器。
     * @return 成功接上時為 true。無法讀取、已停用麻將功能時為 false，這時權威寫入已經結束（[retire]）。
     * @throws IllegalStateException 已經接上、這個世界執行期已嘗試過還原，或呈現佇列已開放過收件時。不讀取資料、不改變權威狀態。
     */
    internal suspend fun attachOrDisable(revokeTimeout: Duration, load: () -> MahjongAuthoritativeSavedData): Boolean {
        // 以下都是啟動流程的錯誤，不是存檔讀不到，不回報成資料問題。
        check(lifecycle.get() == PersistenceLifecycle.Unstarted) { "Authoritative persistence was already attached or detached in this world runtime" }
        check(!restoreAttempted) { "Saved authoritative state was already restored once in this world runtime" }
        check(!presentationAdmission.hasOpened()) { "Saved authoritative state must be restored before presentation admission opens" }
        restoreAttempted = true
        return attachAuthoritativeStateOrDisable(
            attach = { attach(load, revokeTimeout) },
            report = { problem ->
                logger.warn("Mahjong features are disabled for this session; {} was left unchanged", problem.file)
                dataStatus.report(problem)
            },
        )
    }
}

/**
 * 接上權威狀態。無法讀取時回報，讓世界照常進入、只停用麻將功能。
 *
 * - 失敗時 [attach] 已結束權威寫入、清除本次建立的衍生記憶體並保留原檔：之後的寫入一律以執行階段結束失敗，讀到的是空狀態。
 * - 接上途中已被拆下（[AuthoritativeRuntimeEndedException]）不是資料問題：同樣回傳 false，不回報。
 * - 取消與致命錯誤照常往外傳。
 *
 * @param attach 載入並接上權威狀態。
 * @param report 回報無法讀取的資料。
 * @return 成功接上時為 true。
 */
internal suspend fun attachAuthoritativeStateOrDisable(
    attach: suspend () -> Unit,
    report: (MahjongDataProblem) -> Unit,
): Boolean = try {
    attach()
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: AuthoritativeRuntimeEndedException) {
    false
} catch (exception: Exception) {
    report(
        MahjongDataProblem(
            source = MahjongDataSource.AUTHORITATIVE_STATE,
            file = savedDataDisplayPath(MahjongAuthoritativeSavedData.STORAGE_KEY),
            cause = classifyDataLoadFailure(exception),
        ),
    )
    false
}

/** [AuthoritativeStatePersistence] 的生命週期。 */
private sealed interface PersistenceLifecycle {
    /** 這個階段持有的保存容器。 */
    val container: MahjongAuthoritativeSavedData?
        get() = null

    /** 還沒開始接上。 */
    data object Unstarted : PersistenceLifecycle

    /**
     * 接上中。以參照比較交換。
     *
     * @property container 已讀到的容器；還沒讀到時為 null。
     */
    class Attaching(override val container: MahjongAuthoritativeSavedData?) : PersistenceLifecycle

    /**
     * 已接上。
     *
     * @property container 這個 session 的容器。
     */
    class Attached(override val container: MahjongAuthoritativeSavedData) : PersistenceLifecycle

    /**
     * 已拆下，不能再接上。以參照比較交換。
     *
     * @property container 拆下時持有的容器，讓並行的拆下也能凍結它；沒有時為 null。
     */
    class Detached(override val container: MahjongAuthoritativeSavedData?) : PersistenceLifecycle
}
