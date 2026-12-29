package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import net.minecraft.network.chat.Component

/**
 * 規則的顯示名稱。
 *
 * @param moduleId 規則模組識別碼。
 * @return 已登記的名稱。沒有登記時為識別碼。
 */
internal fun RuleModuleDisplayNameRegistry.nameText(moduleId: String): Component = find(moduleId)?.let(Component::translatable) ?: Component.literal(moduleId)

/**
 * 設定選項的顯示名稱。
 *
 * @param optionId 選項識別碼。
 * @return 已登記的名稱。沒有登記時為識別碼。
 */
internal fun GameConfigEditorSpec.ChoiceEditor.optionText(optionId: String): Component = translationKeyFor(optionId)?.let(Component::translatable) ?: Component.literal(optionId)
