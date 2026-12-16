package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.ExhaustedWallRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 伺服器端桌況數據倉庫。
 *
 * 負責管理伺服器運行期間遊戲狀態的存取與追蹤。
 */
interface GameRepository {
    /**
     * 持有 [venueId] 的寫入執行 [block]：持有期間同一個場地沒有其他寫入。[block] 內對這個場地的寫入把收到的證明交給 `held`。
     *
     * @param T [block] 的結果型別。
     * @param venueId 場地。
     * @param block 持有寫入時執行的動作，收到這次寫入的證明。
     * @return [block] 的結果。
     * @throws IllegalStateException 目前的協程已持有任何場地的寫入時。
     */
    @RawAuthoritativeWrite
    suspend fun <T> writeVenue(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T

    /**
     * 加入離開場地的場次的接收者，排在先前登記的接收者之後，見 [DepartedMatchListener]。
     *
     * @param listener 接收者。
     */
    fun addDepartedMatchListener(listener: DepartedMatchListener)

    /** 取得包含流程設定的完整權威 [Game]。 */
    suspend fun getGame(gameId: Uuid): Game?

    /**
     * 取得目前所有進行中對局的 Uuid。
     *
     * 供需要定期巡邏所有對局的呼叫端使用（例如逾時排程每次心跳都要推進所有對局的自動操作，
     * 不能只依賴「這次心跳剛好有玩家逾時」——已進入強制自動操作或全員皆為 AI 的對局，一旦沒有
     * 真人決策計時器可等，就不會再出現在任何逾時事件裡，需要有獨立於計時器之外的心跳持續推進）。
     */
    suspend fun getAllGameIds(): Set<Uuid>

    /**
     * 目前權威狀態的載入代數。每次載入替換權威狀態時前進。
     *
     * 在 [updateGame] 等交易的區塊內呼叫時，結果就是該交易讀到的狀態所屬的代數：區塊與載入替換互斥執行。
     */
    fun loadGeneration(): Long

    /**
     * 獲取指定遊戲 ID 的 [TableState]。
     *
     * @param gameId 遊戲的唯一識別碼。
     * @return 遊戲桌狀態物件，若不存在則回傳 null。
     */
    suspend fun getTableState(gameId: Uuid): TableState?

    /**
     * 直接設置或更新遊戲桌狀態，用於建立測試局面。
     *
     * - 不替本局收尾掛上待完成流程，也不檢查它們。
     * - 局序改變時移除屬於舊局、帶實例的本局收尾待完成流程。
     *
     * @param state 要管理的狀態物件。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     */
    @RawAuthoritativeWrite
    suspend fun setTableState(state: TableState, held: VenueWriteProof? = null)

    /**
     * 移除指定遊戲的狀態。不交出被移除那一場的呈現清理；移除進行中的對局時，呼叫端要把被移除的場次交給
     * [GamePresentationPublisher.clearRemovedMatch]。
     *
     * @param gameId 遊戲的唯一識別碼。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     */
    @RawAuthoritativeWrite
    suspend fun removeTableState(gameId: Uuid, held: VenueWriteProof? = null)

    /**
     * 以原子方式讀取並更新包含桌況與流程 runtime 狀態的完整 [Game]。
     *
     * @param T 呼叫端自訂的回傳型別。
     * @param gameId 欲更新的遊戲唯一識別碼。
     * @param history 根據交易前後的完整遊戲與 [block] 的結果建立本次交易的事實。未提供時不產生事實。
     *   僅在遊戲狀態實際改變時呼叫。是否寫入歷史由記錄政策決定。
     * @param afterReleased 寫入實際採用時，在交易鎖內以實際採用的遊戲（指定過決策修訂；移除時為 null）與 [block] 的結果
     *   取得在交易鎖釋放後執行的動作，回傳 null 時不做事。動作不受呼叫端取消影響。寫入沒有改變狀態時不呼叫。
     *   規則見 [AuthoritativeStateUpdate.afterReleased]。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     * @param unavailableWrite 場地不可用時仍可寫入的操作，見 [AuthoritativeStateUpdate.unavailableVenueWrite]。null 時沿用協程情境的許可。
     * @param block 根據目前完整遊戲計算欲寫入的遊戲與回傳結果。遊戲為 null 時代表移除；移除進行中的對局時，呼叫端要把
     *   被移除的場次交給 [GamePresentationPublisher.clearRemovedMatch]。回傳遊戲的
     *   [Game.decisionRevision] 不採用，由提交時指定，只差這個值的遊戲視為沒有改變。
     * @return [block] 計算出的結果。
     * @throws RuleContractViolationException 候選的本局收尾待完成流程不合法時，見 [updateGameConcluding]。
     */
    @RawAuthoritativeWrite
    suspend fun <T> updateGame(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
        afterReleased: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        held: VenueWriteProof? = null,
        unavailableWrite: UnavailableVenueWrite? = null,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): T = updateGameConcluding(
        gameId = gameId,
        history = history,
        afterReleased = afterReleased,
        held = held,
        unavailableWrite = unavailableWrite,
        block = block,
    ).result

    /**
     * 同 [updateGame]，另外回傳這筆寫入新掛上的本局收尾待完成流程。
     *
     * 採用候選之前、建立事實之前，替結束本局的寫入掛上收尾待完成流程並檢查其合法性。寫入被採用且新掛上帶實例的待完成流程時：
     *
     * - 協程情境有這個場地的 [RoundConclusionClaimScope] 時，在交易內、通知其他接收者之前登記給它。
     * - 回傳這次的憑據。
     *
     * [block]、收尾登記與組件驗證是規則執行的邊界：丟出的失敗原樣往外傳，並把交易讀到的對局與版本記為規則失敗的依據，
     * 見 [RuleFailureLedger]。寫入守門的拒絕與牌譜事實的失敗不附。
     *
     * @param T 呼叫端自訂的回傳型別。
     * @param gameId 欲更新的遊戲唯一識別碼。
     * @param history 同 [updateGame]。事實看到的是已掛上待完成流程的對局。
     * @param source 這筆寫入的來源，決定登記時的摘要檢查。
     * @param afterReleased 同 [updateGame]。
     * @param afterUnchanged 寫入沒有改變狀態時，在交易鎖內以目前的遊戲與 [block] 的結果取得在交易鎖釋放後執行的動作，規則同
     *   [afterReleased]。供沒有改變狀態也要排入呈現的寫入使用。
     * @param exhaustedWall 從 [block] 的結果取出它回報的牌山已摸完。回報符合 [ExhaustedWallRecording] 的條件時，這筆寫入改為只掛上
     *   [PendingGameTransition.ResolveExhaustedWall]：不看 [source]，只有這裡能掛上它，不套用命令的完成標記，
     *   回執標為 [VenueWriteKind.EXHAUSTED_WALL]，[block] 的結果照常回傳。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     * @param unavailableWrite 場地不可用時仍可寫入的操作，見 [AuthoritativeStateUpdate.unavailableVenueWrite]。null 時沿用協程情境的許可。
     * @param block 同 [updateGame]。
     * @return [block] 的結果與憑據。
     * @throws RuleContractViolationException 候選的本局收尾待完成流程不合法時，整筆不寫入。
     */
    @RawAuthoritativeWrite
    suspend fun <T> updateGameConcluding(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
        source: RoundConclusionWriteSource = RoundConclusionWriteSource.REGULAR,
        afterReleased: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        afterUnchanged: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        exhaustedWall: (T) -> GameError.WallExhausted? = { null },
        held: VenueWriteProof? = null,
        unavailableWrite: UnavailableVenueWrite? = null,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): ConcludingWrite<T>

    /**
     * 以原子方式讀取並更新指定遊戲的桌況，確保「讀取現況、驗證業務規則、寫回」整個流程不被其他並發呼叫插入。
     *
     * 用於取代「先 [getTableState] 再 [setTableState]」的寫法，避免多個請求同時操作同一遊戲時，
     * 因各自持有過期的讀取結果而覆蓋彼此的變更（check-then-act 競態條件）。
     *
     * @param T 呼叫端自訂的回傳型別，通常用於攜帶驗證結果（如 [Outcome]）。
     * @param gameId 欲更新的遊戲唯一識別碼。
     * @param history 根據交易前後的桌況與 [block] 的結果建立本次交易的事實。未提供時不產生事實。
     *   僅在桌況實際改變時呼叫。是否寫入歷史由記錄政策決定。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     * @param block 根據目前的桌況（不存在時為 null）計算「欲寫入的新狀態」與「回傳給呼叫端的結果」。
     *              回傳的桌況為 null 時代表該遊戲應被移除。若無需變更，回傳原本傳入的桌況即可（等同無操作）。
     * @return [block] 計算出的結果。
     * @throws RuleContractViolationException 候選的本局收尾待完成流程不合法時，見 [updateGameConcluding]。
     */
    @RawAuthoritativeWrite
    suspend fun <T> update(
        gameId: Uuid,
        history: (TableState?, TableState?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
        held: VenueWriteProof? = null,
        block: suspend (TableState?) -> Pair<TableState?, T>,
    ): T = updateConcluding(gameId, history, held = held, block = block).result

    /**
     * 同 [update]，另外回傳這筆寫入新掛上的本局收尾待完成流程，見 [updateGameConcluding]。
     *
     * @param T 呼叫端自訂的回傳型別。
     * @param gameId 欲更新的遊戲唯一識別碼。
     * @param history 同 [update]。
     * @param afterReleased 同 [updateGame]。
     * @param afterUnchanged 同 [updateGameConcluding]。
     * @param held 呼叫端已持有這個場地的寫入時交出的證明，見 [VenueWriteProof]。null 時倉庫自己取得場地的寫入。
     * @param block 同 [update]。
     * @return [block] 的結果與憑據。
     */
    @RawAuthoritativeWrite
    suspend fun <T> updateConcluding(
        gameId: Uuid,
        history: (TableState?, TableState?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
        afterReleased: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        afterUnchanged: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        held: VenueWriteProof? = null,
        block: suspend (TableState?) -> Pair<TableState?, T>,
    ): ConcludingWrite<T>

    /**
     * 只在 [gameId] 的權威遊戲仍是 [expectedGame] 時讓 [command] 寫入這一局。
     *
     * - [command] 執行期間對這一局的權威寫入（[updateGame]、[update]、[setTableState]、[removeTableState]、[clearAll]），
     *   會在同一個交易內、執行修改區塊之前比對目前的遊戲與 [expectedGame]。
     * - 不符時不寫入，並以例外中止 [command]，結果為 [ExpectedGameResult.Stale]。
     * - [command] 沒有經過交易內比對就正常返回（例如在寫入前就拒絕）時，返回前讀取權威遊戲；已不是 [expectedGame] 時結果同樣為
     *   [ExpectedGameResult.Stale]。已在交易內比對通過的結果不受之後的外部寫入影響。
     * - [command] 對這一局最多寫入一次。第二次寫入丟出 [ExpectedGameWrittenTwiceException]，此時第一次寫入可能已經提交。
     * - 範圍只涵蓋 [command] 本身，不影響其他遊戲的寫入，也不能巢狀使用。
     * - [command] 與它同步呼叫的銜接、回呼對這一局的權威寫入都必須經過這個倉庫，不得直接寫入權威狀態，否則不受比對與寫入次數限制。
     *
     * @param T [command] 的回傳型別。
     * @param gameId 受條件限制的遊戲。
     * @param expectedGame 預期的權威遊戲。
     * @param command 至多寫入這一局一次的命令。
     * @return [command] 的結果，或過期。
     */
    @RawAuthoritativeWrite
    suspend fun <T> withExpectedGame(gameId: Uuid, expectedGame: Game, command: suspend () -> T): ExpectedGameResult<T>
}
