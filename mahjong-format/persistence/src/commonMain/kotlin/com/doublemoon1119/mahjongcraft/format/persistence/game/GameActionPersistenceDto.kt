package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [GameAction] 的完整 persistence DTO。 */
@Serializable
@SerialName("game_action")
sealed interface GameActionPersistenceDto {
    /** [GameAction.GameStarted] 的 persistence DTO。 */
    @Serializable
    @SerialName(HistoryActionTypeKeys.GAME_STARTED)
    data object GameStarted : GameActionPersistenceDto

    /** [GameAction.RoundStarted] 的 persistence DTO。 */
    @Serializable
    @SerialName(HistoryActionTypeKeys.ROUND_STARTED)
    data object RoundStarted : GameActionPersistenceDto

    /** [GameAction.MatchEnded] 的 persistence DTO。 */
    @Serializable
    @SerialName(HistoryActionTypeKeys.MATCH_ENDED)
    data object MatchEnded : GameActionPersistenceDto

    /**
     * [GameAction.DiceRolled] 的 persistence DTO。
     *
     * @property rollIndex 本局中的零基底擲骰索引。
     * @property playerId 實際擲骰玩家 UUID 字串。
     * @property dice 逐顆骰子結果。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.DICE_ROLLED)
    data class DiceRolled(val rollIndex: Int, val playerId: String, val dice: List<Int>) : GameActionPersistenceDto

    /** [GameAction.Draw] 的 persistence DTO。 */
    @Serializable
    @SerialName(HistoryActionTypeKeys.DRAW)
    data object Draw : GameActionPersistenceDto

    /**
     * [GameAction.Discard] 的 persistence DTO。
     *
     * @property tileId 相關牌張的識別碼。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.DISCARD)
    data class Discard(val tileId: String) : GameActionPersistenceDto

    /**
     * [GameAction.Chi] 的 persistence DTO。
     *
     * @property tileId 相關牌張的識別碼。
     * @property withTileIds 動作同時使用的其他牌張識別碼。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.CHI)
    data class Chi(val tileId: String, val withTileIds: List<String>) : GameActionPersistenceDto

    /**
     * [GameAction.Pon] 的 persistence DTO。
     *
     * @property tileId 相關牌張的識別碼。
     * @property withTileIds 動作同時使用的其他牌張識別碼。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.PON)
    data class Pon(val tileId: String, val withTileIds: List<String>) : GameActionPersistenceDto

    /**
     * [GameAction.Kan] 的 persistence DTO。
     *
     * @property kanType 槓的種類。
     * @property tileId 相關牌張的識別碼。
     * @property withTileIds 動作同時使用的其他牌張識別碼。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.KAN)
    data class Kan(
        val kanType: KanTypePersistenceDto,
        val tileId: String,
        val withTileIds: List<String>,
    ) : GameActionPersistenceDto

    /**
     * [GameAction.Ron] 的 persistence DTO。
     *
     * @property tileId 相關牌張的識別碼。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.RON)
    data class Ron(val tileId: String) : GameActionPersistenceDto

    /** [GameAction.Tsumo] 的 persistence DTO。 */
    @Serializable
    @SerialName(HistoryActionTypeKeys.TSUMO)
    data object Tsumo : GameActionPersistenceDto

    /**
     * [GameAction.Extension] 的 persistence DTO。
     *
     * @property value 保存的型別化值。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.EXTENSION)
    data class Extension(val value: TypedPersistenceDto) : GameActionPersistenceDto

    /** [GameAction.Pass] 的 persistence DTO。 */
    @Serializable
    @SerialName(HistoryActionTypeKeys.PASS)
    data object Pass : GameActionPersistenceDto

    /**
     * [GameAction.ExhaustiveDraw] 的 persistence DTO。
     *
     * @property reason 流局或動作的原因資料。
     */
    @Serializable
    @SerialName(HistoryActionTypeKeys.EXHAUSTIVE_DRAW)
    data class ExhaustiveDraw(val reason: TypedPersistenceDto) : GameActionPersistenceDto
}
