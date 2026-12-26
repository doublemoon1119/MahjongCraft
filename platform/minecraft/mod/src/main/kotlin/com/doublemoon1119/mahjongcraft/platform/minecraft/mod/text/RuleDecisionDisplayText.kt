package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistry
import net.minecraft.network.chat.Component

/**
 * 將規則選擇的步驟或選項 ID 轉成顯示名稱。
 *
 * @receiver 規則選擇的顯示名稱註冊表。
 * @param id 步驟或選項的完整 ID。
 * @return 由客戶端依語系解析的名稱。沒有登記時為完整 ID。
 */
fun RuleDecisionDisplayNameRegistry.displayText(id: String): Component = find(id)?.let { Component.translatable(it) } ?: Component.literal(id)
