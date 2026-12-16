package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import kotlin.uuid.Uuid

/**
 * 候選動作所屬的場地與決策。
 *
 * @property gameId 場地識別碼。
 * @property identity 列出候選動作時對局正在等玩家做的決策。
 */
internal data class ActionDecision(val gameId: Uuid, val identity: PlayerDecisionIdentity)
