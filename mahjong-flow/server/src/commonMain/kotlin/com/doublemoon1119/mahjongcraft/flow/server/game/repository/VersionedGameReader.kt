package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlin.uuid.Uuid

/** 包裝其他倉庫或測試用的內部 [GameRepository] 實作提供的版本讀取，供流程以版本作為中止依據。[GameRepositoryImpl] 直接提供。 */
internal interface VersionedGameReader {
    /**
     * 同一刻讀取場地的完整權威對局與它的版本。
     *
     * @param gameId 場地。
     * @return 對局與版本。
     */
    suspend fun getGameVersioned(gameId: Uuid): VersionedGame

    /**
     * 只在權威對局仍在等 [reading] 讀到的那一個決策時（見 [GameExpectation.SameDecision]）讓 [command] 寫入這一局。
     *
     * 範圍的規則與 [GameRepository.withExpectedGame] 相同，只是比對的條件不同：
     * - [command] 對這一局的權威寫入，在同一個交易內、執行修改區塊之前比對條件，不符時不寫入，結果為 [ExpectedGameResult.Stale]。
     * - 沒有經過交易內比對就正常返回時，以版本讀取確認條件。
     * - 最多寫入一次，第二次丟出 [ExpectedGameWrittenTwiceException]。
     *
     * 實作必須真的在交易內比對，版本讀取與寫入出自同一個權威狀態來源。包裝其他倉庫的實作直接轉交給被包裝的倉庫。
     *
     * @param T [command] 的回傳型別。
     * @param reading 決策時的讀取點。
     * @param command 至多寫入這一局一次的命令。
     * @return [command] 的結果，或過期。
     */
    suspend fun <T> withExpectedDecision(reading: GameReading, command: suspend () -> T): ExpectedGameResult<T>
}

/**
 * 同一刻讀取場地的完整權威對局與它的版本，見 [VersionedGameReader]。
 *
 * @param gameId 場地。
 * @return 對局與版本。
 * @throws IllegalStateException 這個倉庫沒有提供版本讀取時。協調器與本局收尾用例需要版本讀取，注入的倉庫必須是
 *   [GameRepositoryImpl] 或提供 [VersionedGameReader] 的包裝。
 */
internal suspend fun GameRepository.getGameVersioned(gameId: Uuid): VersionedGame = getGameVersionedOrNull(gameId) ?: error("${this::class.simpleName} does not provide versioned reads")

/**
 * 同 [getGameVersioned]，這個倉庫沒有提供版本讀取時回傳 null，供可以退回值比對的呼叫端使用。
 *
 * @param gameId 場地。
 * @return 對局與版本。沒有提供版本讀取時為 null。
 */
internal suspend fun GameRepository.getGameVersionedOrNull(gameId: Uuid): VersionedGame? = when (this) {
    is GameRepositoryImpl -> readVersioned(gameId)
    is VersionedGameReader -> getGameVersioned(gameId)
    else -> null
}

/**
 * 同 [VersionedGameReader.withExpectedDecision]。
 *
 * @param T [command] 的回傳型別。
 * @param reading 決策時的讀取點。
 * @param command 至多寫入這一局一次的命令。
 * @return [command] 的結果，或過期。
 * @throws IllegalStateException 這個倉庫沒有提供版本讀取時，見 [getGameVersioned]。
 */
internal suspend fun <T> GameRepository.withExpectedDecision(reading: GameReading, command: suspend () -> T): ExpectedGameResult<T> = when (this) {
    is GameRepositoryImpl -> withExpectedDecisionOf(reading, command)
    is VersionedGameReader -> withExpectedDecision(reading, command)
    else -> error("${this::class.simpleName} does not provide versioned reads")
}

/**
 * 同一刻讀取場地的權威對局與它的版本，作為之後條件式操作的讀取點。
 *
 * @param gameId 場地。
 * @return 讀取點。場地沒有對局時為 null。
 * @throws IllegalStateException 這個倉庫沒有提供版本讀取時，見 [getGameVersioned]。
 */
internal suspend fun GameRepository.readGame(gameId: Uuid): GameReading? = getGameVersioned(gameId).let { read -> read.game?.let { GameReading(it, read.version) } }
