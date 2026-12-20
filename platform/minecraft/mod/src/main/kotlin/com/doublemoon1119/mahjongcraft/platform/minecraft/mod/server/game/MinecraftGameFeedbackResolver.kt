package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback

/** 將 Minecraft 對局操作結果轉換成不含呈現方式的玩家回饋。 */
internal object MinecraftGameFeedbackResolver {
    /**
     * 將對局操作的 [error] 轉成可呈現的回饋。
     *
     * @param error 對局命令回傳的錯誤種類。
     * @param ruleModuleId 這局採用的規則模組 ID。找不到對局時為 null。
     * @return 對應的玩家回饋，不包含具體呈現方式。
     */
    fun actionError(error: GameError, ruleModuleId: String?): MinecraftPlayerFeedback = when (error) {
        is GameError.MatchAborted -> MinecraftPlayerFeedback.MatchAborted(error.reasonId)
        is GameError.GameNotFound, is GameError.PlayerNotInGame -> MinecraftPlayerFeedback.PlayerNotInGame
        is GameError.Superseded -> MinecraftPlayerFeedback.TableChanged
        is GameError.ForcedAutoPlayActive -> MinecraftPlayerFeedback.ForcedAutoPlayActive
        is GameError.NotPlayersTurn -> MinecraftPlayerFeedback.NotYourTurn
        is GameError.IllegalAction -> MinecraftPlayerFeedback.IllegalGameAction
        is GameError.WallExhausted -> MinecraftPlayerFeedback.WallExhausted(ruleModuleId)
        is GameError.InvalidRuleDecisionSubmission -> MinecraftPlayerFeedback.InvalidRuleDecisionSubmission
        is GameError.UnsupportedAction,
        is GameError.RuleDecisionUnavailable,
        is GameError.InvalidMatchProgression,
        -> MinecraftPlayerFeedback.UnsupportedGameAction
        // 只會由伺服器內部的 ReturnToRoomUseCase 觸發，不會出現在任何玩家指令的回饋路徑上；
        // 這裡沒有專屬訊息，退回同一種通用「動作不支援」回饋只是為了滿足窮舉。
        is GameError.MatchNotOver -> MinecraftPlayerFeedback.UnsupportedGameAction
    }
}
