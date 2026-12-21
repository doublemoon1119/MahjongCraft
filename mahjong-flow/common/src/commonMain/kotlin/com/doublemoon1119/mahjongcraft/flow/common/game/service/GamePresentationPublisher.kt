package com.doublemoon1119.mahjongcraft.flow.common.game.service

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 把對局中發生的事通知平台呈現層的出口：flow 決定通知的時機與語意內容，平台決定如何呈現。
 *
 * - 此介面提供呈現所需的桌況步驟、牌牆布局、已提交的擲骰結果與各種結算內容。
 * - 實作必須是 best-effort。沒有平台實作、該對局不支援呈現，或呈現本身失敗時都不得拋例外，
 *   呼叫端的權威狀態變更不受影響。
 * - 新局呈現依序發布座位（有時）、牌牆、完整擲骰記錄，最後發布初次發牌。初次發牌的呈現也包含這一局的桌上物件、局況與玩家資訊。
 *   一個開局的座位必須在牌牆之前發布，同一開局只發布一次座位；牌牆即使沒有實體牌牆也一律發布。
 * - 平台在初次發牌收到前可收集同批請求，再依自己的時間線交付，不能以動畫回寫權威結果。
 * - 對局呈現都屬於一場：場地 `gameId` 加上場次 `matchId`。平台在實際改動桌面或送出封包前確認場地仍是這一場，
 *   不是就略過。已確認過的一段工作照常完成，之後新場的開局重設桌面。
 * - 牌牆、擲骰、發牌、桌況步驟與清牌另外屬於一個開局世代（`openingGeneration`，取自產生這次呈現的提交）。平台同樣確認場地目前的
 *   對局仍是這個開局世代，例如同一場在原地換上另一個開局之後，舊開局尚未執行的呈現不再改動桌面。
 * - 換局時開局世代不變，所以一個開局由開局世代加上局（`TableState.roundSerial`）識別：座位、牌牆與擲骰帶 `roundSerial`，
 *   初次發牌以它的桌況的局為準。
 * - 局的結果（和牌演出、和牌慶祝、和牌結算與流局結算）也帶開局世代與局，取自產生結果的那次提交，讓平台可以分辨結果屬於
 *   哪一局。
 * - 對局從場地移除（中止、回房或其他移除路徑）之後，以 [clearRemovedMatch] 清除被移除的那一場留下的資源。
 */
interface GamePresentationPublisher {
    /**
     * 在提交新一局之前預備開局呈現：持有期間平台把這張牌桌當作呈現忙碌，等這一局的呈現排入、由呈現自己的忙碌標記接手後再釋放。
     * 這樣新局提交後、呈現開始前，自動推進不會先行動或結算局前流程。預設 no-op。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @return 預備。呼叫端在呈現排入後、或提交失敗時釋放。
     */
    fun reserveOpening(gameId: Uuid, matchId: Uuid): PresentationReservation = PresentationReservation.NONE

    /**
     * 在提交本局結算之前預備結算呈現：持有期間平台把這張牌桌當作呈現忙碌。呼叫端持有到局末接續返回或工作退出為止，
     * 期間結算呈現排入後由呈現自己的忙碌標記接續。
     * 這樣結算提交後、呈現開始前，接續流程不會先開啟本局結算後的規則選擇或換局。預設 no-op。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @return 預備。呼叫端在局末接續返回或工作退出時釋放，包括提交失敗與取消。
     */
    fun reserveRoundConclusion(gameId: Uuid, matchId: Uuid): PresentationReservation = PresentationReservation.NONE

    /**
     * 通知平台呈現一次流局結算。預設 no-op。
     *
     * 發布端不執行 [preparation]，由平台在處理這次呈現時執行。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次結算所屬的開局世代，取自產生結算的那次提交。
     * @param roundSerial 這次結算所屬的局（`TableState.roundSerial`），取自產生結算的那次提交。
     * @param preparation 建立流局結算呈現資料的準備。
     */
    fun publishExhaustiveDrawSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        preparation: ExhaustiveDrawSettlementPreparation,
    ) = Unit

    /**
     * 通知平台在整場對局結束後呈現最終排行，完成後才可返回房間。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param request 終局排行呈現資料。
     */
    fun publishMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest) = Unit

    /**
     * 通知平台 [playerId] 開始從立牌中選擇多張牌（`tileSelection`／`rule decision` 的 `maxCount > 1`）。平台可據此
     * 提供確認選擇的操作。只需要選一張時不呼叫。
     *
     * - 呈現生效時對局已不在等 [playerId] 做 [decision] 時不呈現。
     * - 已有同一決策的呈現時不重複呈現。
     *
     * 預設 no-op。
     *
     * @param gameId 對局識別碼。
     * @param playerId 開始選牌的玩家識別碼。
     * @param decision 選牌所屬的決策，也決定呈現所屬的場次。
     * @param decisionKey 平台發給玩家、用來辨識 [decision] 的鍵。結束時以同一個鍵找到這次的呈現。
     */
    fun publishTileSelectionStarted(gameId: Uuid, playerId: Uuid, decision: PlayerDecisionIdentity, decisionKey: String) = Unit

    /**
     * 通知平台 [playerId] 在 [decision] 的多張選牌已送出。只結束這個決策的呈現，不論對局現在在等哪個決策；較新決策的呈現
     * 不受影響。沒有這個決策的呈現時應為 no-op。
     *
     * 預設 no-op。
     *
     * @param gameId 對局識別碼。
     * @param playerId 已送出選牌的玩家識別碼。
     * @param decision 選牌所屬的決策，也決定呈現所屬的場次。
     * @param decisionKey 開始時使用的同一個鍵。
     */
    fun publishTileSelectionEnded(gameId: Uuid, playerId: Uuid, decision: PlayerDecisionIdentity, decisionKey: String) = Unit

    /**
     * 通知平台依輪次呈現本局全部權威擲骰結果。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     * @param roundSerial 這次呈現所屬的局（`TableState.roundSerial`），與開局世代一起識別開局。
     * @param rolls 依擲骰順序排列的記錄。每筆指定實際擲骰者與個別點數。
     */
    fun publishOpeningRolls(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        rolls: List<OpeningDiceRoll>,
    )

    /**
     * 通知平台本局牌牆結構。
     *
     * - [wall] 的組裝格位是牌牆剛完成組裝時的基本格位，最終布局是規則決定的開門後位置。平台可用兩者呈現開門過程，
     *   不必從保留區集合反推規則專有的位移。
     * - [dealerSeatIndex] 讓平台以莊家座位為基準換算各面牌牆的位置。
     * - 新開局（[isNewOpening] 為 `true`）時一律呼叫；[wall] 為 `null` 表示這個開局沒有實體牌牆，平台仍以它作為開局的牌牆步驟，
     *   可在這一步清除桌上既有的牌張呈現。
     * - 恢復既有桌況（[isNewOpening] 為 `false`）時，[wall] 不為 `null` 表示照它重建牌牆，`null` 表示清除桌上的牌牆。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     * @param roundSerial 這次呈現所屬的局（`TableState.roundSerial`），與開局世代一起識別開局。
     * @param wall 本局實體牌牆的組裝格位與最終布局。沒有實體牌牆時為 `null`。
     * @param dealerSeatIndex 目前莊家在 `TableState.players` 的固定座位 index。
     * @param reservedWallTileIds [wall] 之中屬於規則保留區的牌 Uuid 子集合。沒有實體牌牆時傳空集合。
     * @param openingDiceCounts 各輪的骰子數量，供平台安排開門前的擲骰時間。沒有擲骰時傳空清單。
     * @param isNewOpening 這次是新開局還是恢復既有桌況；恢復時傳 `false`。
     *   有實體牌牆的新開局，平台可據此呈現從組裝格位到最終布局的開門過程。
     * @param revealedTileIds [reservedWallTileIds] 之中，牌牆建立當下就公開的牌 Uuid 子集合。
     *   - 例如日麻開局就翻開的第一張寶牌指示牌。呼叫端從組件結果挑出已公開且正面朝上的牌。
     *   - 不支援此概念的規則傳空集合。
     *   - 動作後才追加公開的牌由 [publishTableSteps] 的桌況得出。
     */
    fun publishWallStructure(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        wall: OpeningWallStructure?,
        dealerSeatIndex: Int,
        reservedWallTileIds: Set<Uuid>,
        openingDiceCounts: List<Int>,
        isNewOpening: Boolean = true,
        revealedTileIds: Set<Uuid> = emptySet(),
    )

    /**
     * 通知平台一次權威交易中依序發生的步驟。
     *
     * - 平台比較每一步與上一次呈現的桌況，自行算出牌在區域之間的移動、同一區內的位置調整、
     *   姿態與公開狀態的改變，以及桌上物件、局況與玩家資訊。
     * - [TableStep.events] 只說明這一步發生的事。
     * - 平台依序呈現，前一步完成後才開始下一步，跨玩家也一樣。同一步的變化同時發生。
     * - 一批步驟都屬於同一局。
     *
     * 開局與換局的初次發牌改用 [publishInitialDeal]。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     * @param steps 依發生順序排列的步驟。最後一步通常是這次交易提交的權威桌況，等待搶和時是宣告完成的候選桌況。
     */
    fun publishTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>)

    /**
     * 同 [publishTableSteps]，但這批步驟不擋遊戲流程：
     *
     * - 不等其他同類的呈現，立即開始，與它們同時播放。
     * - 播放期間玩家照常操作，決策計時照常進行，自動推進與 AI 也照常行動。
     * - 之後排定的一般呈現等這批步驟播完才開始。
     *
     * 只適合不改變輪到誰、也不需要玩家等它播完的變化，例如規則選擇中玩家一選好就把選出的牌放到面前。預設與
     * [publishTableSteps] 相同。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     * @param steps 依發生順序排列的步驟。
     */
    fun publishConcurrentTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>) {
        publishTableSteps(gameId, matchId, openingGeneration, steps)
    }

    /**
     * 通知平台本局開局（或換局）的初次發牌。
     *
     * - 一次帶齊所有座位的最終手牌，讓各座位同一批的發牌可以同時進行。
     * - 發牌完成後的變化一律改用 [publishTableSteps]，並從 [tableState] 接續比較。
     * - 平台同時依 [tableState] 呈現這一局的桌上物件、局況與玩家資訊。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     * @param tableState 發牌完成後的權威桌況。各座位立牌的順序是發牌完成後的最終牌序，莊家由它決定。
     * @param handTileIdsBySeatIndex 每個座位最終手牌的完整牌 Uuid 列表，依發牌順序排列，鍵為 `TableState.players` 的固定
     * 座位 index。決定每一批發到哪些牌。規則不支援開門流程（沒有牌牆／擲骰）時呼叫端不應呼叫這個方法。
     * @param dealBatchSizes 依序發牌的批次大小列表，由呼叫端依規則設定的 `dealBatchSizes()` 算出。
     * 平台不驗證總和是否等於各座位手牌張數。
     * @param openingDiceCounts 各輪的骰子數量，供平台安排發牌前的擲骰時間。沒有擲骰時傳空清單。
     */
    fun publishInitialDeal(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        tableState: TableState,
        handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        dealBatchSizes: List<Int>,
        openingDiceCounts: List<Int>,
    )

    /**
     * 清除這一場所有玩家的立牌、摸牌位與副露呈現，例如替換成除錯情境之前。對局移除後改用 [clearRemovedMatch]。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     */
    fun clearPlayerTiles(gameId: Uuid, matchId: Uuid, openingGeneration: Long)

    /**
     * 對局從場地移除之後，清除 [matchId] 這一場留下的呈現資源：桌上的實體、排程中的演出與平台記憶體中的狀態。
     *
     * - 每次移除恰好呼叫一次，不論場地之後是否已開新場。
     * - 平台只動這一場的資源，晚到也不影響場地上較新的對局。
     *
     * @param venueId 對局所在的場地。
     * @param matchId 被移除的場次。
     */
    fun clearRemovedMatch(venueId: Uuid, matchId: Uuid)

    /**
     * 通知平台本場對局開局的座位安排。只在開局時呼叫一次，在這個開局的 [publishWallStructure] 之前。之後連莊、過莊開新局
     * 不會再次呼叫，風位輪轉是規則概念。規則要求局間換位時改由 [publishSeatOrderChanged] 通知。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代，取自產生這次呈現的那次提交。
     * @param roundSerial 這次呈現所屬的局（`TableState.roundSerial`），與開局世代一起識別開局。
     * @param seatedPlayerIds 依 `TableState.players` 座位順序排列的玩家 Uuid 清單。
     */
    fun publishGameStarted(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>)

    /**
     * 通知平台規則在局與局之間讓玩家換了座位。在下一局的 [publishWallStructure] 之前呼叫，每次換位一次。座位沒變時不呼叫。
     *
     * 平台應讓座位改變的玩家移到新座位，即使他們正坐在這張桌子的舊座位上。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 下一局的開局世代，取自產生這次呈現的那次提交。
     * @param roundSerial 下一局（`TableState.roundSerial`），與開局世代一起識別開局。
     * @param seatedPlayerIds 依新的 `TableState.players` 座位順序排列的玩家 Uuid 清單。
     */
    fun publishSeatOrderChanged(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>)

    /**
     * 通知平台這次胡牌成立的贏家，平台據此呈現胡牌演出。
     *
     * 呼叫時機：贏家結算完成、既有事件廣播之後——自摸（`DeclareTsumoUseCase`）緊接在廣播 [GameAction.Tsumo] 之後。
     * 榮和／搶槓（`RespondToDiscardUseCase`／`RespondToRobbingUseCase`）在既有事件廣播之後，一次包含這次所有贏家。
     *
     * 不攜帶贏家手牌的完整內容，手牌如何排列由平台依規則模組的牌序決定。
     *
     * @param gameId 對局 Uuid。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次胡牌所屬的開局世代，取自產生結果的那次提交。
     * @param roundSerial 這次胡牌所屬的局（`TableState.roundSerial`），取自產生結果的那次提交。
     * @param request 胡牌張、是否自摸與各贏家的展示理由。榮和／搶槓時胡牌張位在放銃者的牌河或副露。
     */
    fun publishWinCelebration(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinCelebrationRequest)

    /**
     * 通知平台在胡牌演出之後呈現各贏家詳情與共用分數排行。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次胡牌所屬的開局世代，取自產生結果的那次提交。
     * @param roundSerial 這次胡牌所屬的局（`TableState.roundSerial`），取自產生結果的那次提交。
     * @param request 胡牌結算呈現資料。
     * @param earlierWinSettlements 本局較早、留到本局結束才列出的胡牌結算，依胡牌先後排在 [request] 之前呈現。
     */
    fun publishWinSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        request: WinSettlementPresentationRequest,
        earlierWinSettlements: List<WinSettlementPresentationRequest> = emptyList(),
    ) = Unit

    /**
     * 通知平台一次完整的胡牌呈現：胡牌演出與結算**依序**呈現。
     *
     * 跟分別呼叫 [publishWinCelebration] 與 [publishWinSettlement] 的關鍵差異是**順序是 API 契約**：
     * 實作必須保證結算排在胡牌演出結束之後才開始，不得依賴兩次獨立非同步呼叫的先後順序。
     *
     * 分別呼叫的那兩個方法保留給不成對的呼叫點（例如流局特殊結果只需要結算）。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次胡牌所屬的開局世代，取自產生結果的那次提交。
     * @param roundSerial 這次胡牌所屬的局（`TableState.roundSerial`），取自產生結果的那次提交。
     * @param request 胡牌演出與結算的完整呈現資料。
     */
    fun publishWinPresentation(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinPresentationRequest) = Unit
}
