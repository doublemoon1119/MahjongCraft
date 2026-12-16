package com.doublemoon1119.mahjongcraft.format.protocol.command

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GameAction] 的網路 DTO。[ExhaustiveDraw.reason] 是開放型別
 * （見 [ExhaustiveDrawReasonDto]），透過 registry 轉換，不是窮舉 `when`。
 */
@Serializable
@SerialName("game_action")
sealed interface GameActionDto {
    /** 對局已開始。 */
    @Serializable
    @SerialName("game_started")
    data object GameStarted : GameActionDto

    /** 新的一局已開始。 */
    @Serializable
    @SerialName("round_started")
    data object RoundStarted : GameActionDto

    /** 對局已結束。 */
    @Serializable
    @SerialName("match_ended")
    data object MatchEnded : GameActionDto

    /**
     * DiceRolled 網路 DTO。
     *
     * @property rollIndex 本局中的零基底擲骰索引。
     * @property playerId 實際擲骰玩家 UUID 字串。
     * @property dice 逐顆骰子結果。
     */
    @Serializable
    @SerialName("dice_rolled")
    data class DiceRolled(val rollIndex: Int, val playerId: String, val dice: List<Int>) : GameActionDto

    /** 玩家摸牌。 */
    @Serializable
    @SerialName("draw")
    data object Draw : GameActionDto

    /**
     * Discard 網路 DTO。
     *
     * @property tileId 牌的識別碼。
     */
    @Serializable
    @SerialName("discard")
    data class Discard(val tileId: String) : GameActionDto

    /**
     * Chi 網路 DTO。
     *
     * @property tileId 牌的識別碼。
     * @property withTiles 鳴牌所使用的牌識別碼。
     */
    @Serializable
    @SerialName("chi")
    data class Chi(val tileId: String, val withTiles: List<String>) : GameActionDto

    /**
     * Pon 網路 DTO。
     *
     * @property tileId 牌的識別碼。
     * @property withTiles 鳴牌所使用的牌識別碼。
     */
    @Serializable
    @SerialName("pon")
    data class Pon(val tileId: String, val withTiles: List<String>) : GameActionDto

    /**
     * Kan 網路 DTO。
     *
     * @property kanType 槓牌種類。
     * @property tileId 牌的識別碼。
     * @property withTiles 鳴牌所使用的牌識別碼。
     */
    @Serializable
    @SerialName("kan")
    data class Kan(val kanType: KanTypeDto, val tileId: String, val withTiles: List<String>) : GameActionDto

    /**
     * Ron 網路 DTO。
     *
     * @property tileId 牌的識別碼。
     */
    @Serializable
    @SerialName("ron")
    data class Ron(val tileId: String) : GameActionDto

    /** 玩家以自摸胡牌。 */
    @Serializable
    @SerialName("tsumo")
    data object Tsumo : GameActionDto

    /**
     * Extension 網路 DTO。
     *
     * @property value 由 registry 註冊的擴充遊戲動作 DTO。
     */
    @Serializable
    @SerialName("extension")
    data class Extension(@Polymorphic val value: ExtensionGameActionDto) : GameActionDto

    /** 玩家放棄本次可選反應。 */
    @Serializable
    @SerialName("pass")
    data object Pass : GameActionDto

    /**
     * ExhaustiveDraw 網路 DTO。
     *
     * @property reason 本次流局的具體原因，由規則模組提供並透過註冊表轉換。
     */
    @Serializable
    @SerialName("exhaustive_draw")
    data class ExhaustiveDraw(val reason: ExhaustiveDrawReasonDto) : GameActionDto
}
