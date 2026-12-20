package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.standardAssetKey
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys

/**
 * 日麻在 HUD 位置編輯器中的操作面板預覽情境，依切換順序排列。每個情境的卡片都由同一副手牌推得，與對局中會出現的內容一致。
 *
 * - 立直宣告：手牌見 [RiichiHudPreviewHands.RIICHI]，摸到一萬剛好和牌。可以自摸、暗槓九萬，或不和而立直。
 *   立直卡上的牌是打出後仍聽牌的牌。
 * - 九種九牌：手牌見 [RiichiHudPreviewHands.KYUUSHU_KYUUHAI]，第一巡摸到西後有九種么九牌。卡片列出手上的么九牌。
 *
 * @return 情境定義。
 */
internal fun riichiHudPreviewScenarios(): List<HudPreviewScenarioDefinition> = listOf(
    HudPreviewScenarioDefinition(
        id = "mahjongcraft:riichi/riichi",
        translationKey = RiichiTranslationKeys.HUD_PREVIEW_SCENARIO_RIICHI,
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        triggerTileAssetKey = RiichiHudPreviewHands.RIICHI_DRAWN.assetKey(),
        triggerFromLeftPlayer = false,
        actions = listOf(
            HudPreviewAction(RiichiGameAction.Riichi.id, RiichiHudPreviewHands.RIICHI_DISCARD_CHOICES.map { it.assetKey() }),
            HudPreviewAction(BuiltInGameActionIds.KAN_CLOSED, List(KAN_SIZE) { RiichiHudPreviewHands.RIICHI_KAN.assetKey() }),
            HudPreviewAction(BuiltInGameActionIds.TSUMO, listOf(RiichiHudPreviewHands.RIICHI_DRAWN.assetKey())),
        ),
        declarationTileChoiceActionId = RiichiGameAction.Riichi.id,
    ),
    HudPreviewScenarioDefinition(
        id = "mahjongcraft:riichi/kyuushu_kyuuhai",
        translationKey = RiichiTranslationKeys.HUD_PREVIEW_SCENARIO_KYUUSHU_KYUUHAI,
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        triggerTileAssetKey = RiichiHudPreviewHands.KYUUSHU_KYUUHAI_DRAWN.assetKey(),
        triggerFromLeftPlayer = false,
        actions = listOf(
            element = HudPreviewAction(
                actionId = RiichiExhaustiveDrawReason.KyuushuKyuuhai.id,
                previewTileAssetKeys = RiichiHudPreviewHands.KYUUSHU_KYUUHAI.filter { it.isTerminal || it.isHonor }.map { it.assetKey() },
            ),
        ),
    ),
)

/** 預覽情境使用的手牌。 */
internal object RiichiHudPreviewHands {
    /** 立直情境的十四張手牌：一二三萬、七八九萬、九九九萬、五五筒、四五六條，含剛摸到的一萬，已經和牌。 */
    val RIICHI: List<Tile> = listOf(man(1), man(2), man(3), man(7), man(8), man(9), man(9), man(9), man(9)) +
        listOf(pin(5), pin(5), sou(4), sou(5), sou(6))

    /** 立直情境剛摸到的牌。 */
    val RIICHI_DRAWN: Tile = man(1)

    /** 立直情境可以暗槓的牌。 */
    val RIICHI_KAN: Tile = man(9)

    /** 立直情境打出後仍聽牌的牌，依手牌順序排列。 */
    val RIICHI_DISCARD_CHOICES: List<Tile> = listOf(man(1), man(2), man(3), man(7), man(8), man(9), pin(5), sou(4), sou(5), sou(6))

    /** 九種九牌情境的十四張手牌：九種么九牌各一張與五張中張牌，含剛摸到的西。 */
    val KYUUSHU_KYUUHAI: List<Tile> = listOf(man(1), man(3), man(5), man(9), pin(1), pin(4), pin(9), sou(1), sou(6), sou(7), sou(9)) +
        listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West)

    /** 九種九牌情境剛摸到的牌。 */
    val KYUUSHU_KYUUHAI_DRAWN: Tile = Tile.Honor.West
}

/** 一次槓的張數。 */
private const val KAN_SIZE: Int = 4

/** 萬子。 */
private fun man(value: Int): Tile = Tile.Numeric(Tile.Suit.Character, value)

/** 筒子。 */
private fun pin(value: Int): Tile = Tile.Numeric(Tile.Suit.Dot, value)

/** 條子。 */
private fun sou(value: Int): Tile = Tile.Numeric(Tile.Suit.Bamboo, value)

/** 標準牌的素材鍵。預覽手牌只有數牌與字牌。 */
private fun Tile.assetKey(): String = when (this) {
    is Tile.Numeric -> standardAssetKey()
    is Tile.Honor -> standardAssetKey()
    is Tile.Extension -> error("Preview hands use standard tiles only: $this")
}
