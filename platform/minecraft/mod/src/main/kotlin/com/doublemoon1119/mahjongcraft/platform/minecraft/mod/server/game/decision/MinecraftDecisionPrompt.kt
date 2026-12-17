package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto

/**
 * Minecraft 平台的決策提示，以線路內容判斷相等。
 *
 * @property dto 送到客戶端的提示內容。
 */
data class MinecraftDecisionPrompt(val dto: PlayerDecisionPromptDto) : ObserverDecisionPrompt
