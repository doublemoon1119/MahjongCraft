package com.doublemoon1119.mahjongcraft.format.protocol.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionSubmissionDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GameCommand] 的網路 DTO。跟 [GameActionDto] 一樣獨立鏡射成一份 DTO，而不是直接讓
 * `GameCommand` 本身標 `@Serializable`——這個型別樹裡凡是會上線的型別風格一律統一走顯式 DTO +
 * mapper，不要「有些欄位是 DTO、有些欄位是領域型別」的混搭（即使 `:mahjong-flow-common` 本身已經
 * 依賴 Koin、不是「純」模組，這裡仍刻意不直接標註）。
 */
@Serializable
@SerialName("game_command")
sealed interface GameCommandDto {
    /**
     * SubmitRuleDecision 網路 DTO。
     *
     * @property windowId 提交對象的規則選擇視窗識別碼。
     * @property submission 玩家提交的規則選擇資料。
     */
    @Serializable
    @SerialName("submit_rule_decision")
    data class SubmitRuleDecision(val windowId: String, val submission: RuleDecisionSubmissionDto) : GameCommandDto

    /**
     * Extension 網路 DTO。
     *
     * @property value 由 registry 註冊的擴充遊戲命令 DTO。
     */
    @Serializable
    @SerialName("extension")
    data class Extension(@Polymorphic val value: ExtensionGameCommandDto) : GameCommandDto

    /** 要求玩家摸牌。 */
    @Serializable
    @SerialName("draw")
    data object Draw : GameCommandDto

    /**
     * Discard 網路 DTO。
     *
     * @property tileId 牌的識別碼。
     */
    @Serializable
    @SerialName("discard")
    data class Discard(val tileId: String) : GameCommandDto

    /** 要求玩家以自摸胡牌。 */
    @Serializable
    @SerialName("tsumo")
    data object Tsumo : GameCommandDto

    /**
     * Kan 網路 DTO。
     *
     * @property kanType 槓牌種類。
     * @property tileId 牌的識別碼。
     */
    @Serializable
    @SerialName("kan")
    data class Kan(val kanType: KanTypeDto, val tileId: String) : GameCommandDto

    /**
     * RespondToDiscard 網路 DTO。
     *
     * @property action 玩家選擇的遊戲動作。
     * @property reactionId 要回應的視窗 UUID 字串。
     * @property selectedTileIds 本次使用的本人手牌 UUID 字串。
     */
    @Serializable
    @SerialName("respond_to_discard")
    data class RespondToDiscard(
        val action: GameActionDto,
        val reactionId: String,
        val selectedTileIds: List<String>,
    ) : GameCommandDto

    /**
     * RespondToRobbing 網路 DTO。
     *
     * @property action 玩家選擇的遊戲動作。
     * @property reactionId 要回應的搶和視窗 UUID 字串。
     */
    @Serializable
    @SerialName("respond_to_robbing")
    data class RespondToRobbing(val action: GameActionDto, val reactionId: String) : GameCommandDto

    /**
     * DeclareExhaustiveDraw 網路 DTO。
     *
     * @property reason 要宣告的流局具體原因，由規則模組提供並透過註冊表轉換。
     */
    @Serializable
    @SerialName("declare_exhaustive_draw")
    data class DeclareExhaustiveDraw(val reason: ExhaustiveDrawReasonDto) : GameCommandDto
}
