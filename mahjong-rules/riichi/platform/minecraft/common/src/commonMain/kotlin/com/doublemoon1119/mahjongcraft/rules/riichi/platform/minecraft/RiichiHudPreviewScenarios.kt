package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys

/**
 * 日麻在 HUD 位置編輯器中的操作面板預覽情境，依切換順序排列。
 *
 * - 立直宣告：自己摸到一萬，可以立直、暗槓或自摸。立直卡上的牌是宣告後可打出的牌。
 * - 九種九牌：自己摸到東，可以宣告九種九牌或立直。這是最長的按鈕列。
 *
 * @return 情境定義。
 */
internal fun riichiHudPreviewScenarios(): List<HudPreviewScenarioDefinition> = listOf(
    HudPreviewScenarioDefinition(
        id = "mahjongcraft:riichi/riichi",
        translationKey = RiichiTranslationKeys.HUD_PREVIEW_SCENARIO_RIICHI,
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        triggerTileAssetKey = "m1",
        triggerFromLeftPlayer = false,
        actions = listOf(
            HudPreviewAction(RiichiGameAction.Riichi.id, RIICHI_DISCARD_CHOICES),
            HudPreviewAction(BuiltInGameActionIds.KAN_CLOSED, listOf("m9", "m9", "m9", "m9")),
            HudPreviewAction(BuiltInGameActionIds.TSUMO, listOf("m1")),
        ),
        declarationTileChoiceActionId = RiichiGameAction.Riichi.id,
    ),
    HudPreviewScenarioDefinition(
        id = "mahjongcraft:riichi/kyuushu_kyuuhai",
        translationKey = RiichiTranslationKeys.HUD_PREVIEW_SCENARIO_KYUUSHU_KYUUHAI,
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        triggerTileAssetKey = "east",
        triggerFromLeftPlayer = false,
        actions = listOf(
            HudPreviewAction(
                actionId = RiichiExhaustiveDrawReason.KyuushuKyuuhai.id,
                previewTileAssetKeys = listOf("m1", "m9", "p1", "p9", "s1", "s9", "east", "south", "west", "north", "white_dragon", "green_dragon"),
            ),
            HudPreviewAction(RiichiGameAction.Riichi.id, RIICHI_DISCARD_CHOICES),
        ),
    ),
)

/** 立直卡的範例牌：宣告立直後可以打出的牌。 */
private val RIICHI_DISCARD_CHOICES: List<String> = listOf("m1", "m4", "m7", "p2", "p5", "p8", "s3", "s6", "s9")
