package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.BundledMinecraftMahjongExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.literalText
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [GameAction.toDisplayText] 的單元測試類別。純函式，不需要 [net.minecraft.server.level.ServerPlayer]。 */
class GameActionDisplayTextTest {

    private val displayNameRegistry = TileDisplayNameRegistryImpl().apply { BundledMinecraftMahjongExtensions.all.forEach { it.registerTileDisplayNames(this) } }
    private val ruleModuleId = RiichiRuleModuleIds.RIICHI
    private val actionVocabulary = GameActionVocabularyRegistryImpl().apply {
        BuiltInMinecraftMahjongExtension.registerGameActionVocabulary(this)
        RiichiMinecraftMahjongExtension.registerGameActionVocabulary(this)
    }
    private val exhaustiveDrawReasonDisplayNameRegistry = ExhaustiveDrawReasonDisplayNameRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerExhaustiveDrawReasonDisplayNames(this) }
    private val assetRegistry = MinecraftTileAssetRegistryImpl().apply { BundledMinecraftMahjongExtensions.all.forEach { it.registerTileAssets(this) } }
    private val emojiRegistry = TileEmojiRegistryImpl().apply {
        BuiltInMinecraftMahjongExtension.registerTileEmojis(this)
        BundledMinecraftMahjongExtensions.all.forEach { it.registerTileEmojis(this) }
    }
    private val fiveDot = TileFaceView(Tile.Numeric(Tile.Suit.Dot, 5))

    /** 驗證帶牌面的動作（例如打出）組出「動作 + 牌面」文字，牌面本身也正確解析（含 emoji 前綴）。 */
    @Test
    fun `discard action includes resolved tile as argument`() {
        val content = GameAction.Discard(Uuid.random())
            .toDisplayText(fiveDot, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
        assertEquals("mahjongcraft.message.game_action_discard", content.key)
        val tileArg = content.args.single() as Component
        assertEquals("🀝 ", literalText(tileArg.contents))
        val tileArgContent = tileArg.siblings.single().contents as TranslatableContents
        assertEquals("mahjongcraft.message.tile_suit_dot", tileArgContent.key)
    }

    /** 驗證不涉及特定牌面的動作（自摸）不需要 referenceTile 也能組出文字。 */
    @Test
    fun `tsumo action does not require a reference tile`() {
        val content = GameAction.Tsumo.toDisplayText(
            referenceTile = null,
            ruleModuleId = ruleModuleId,
            actionVocabularyRegistry = actionVocabulary,
            displayNameRegistry = displayNameRegistry,
            tileAssetRegistry = assetRegistry,
            tileEmojiRegistry = emojiRegistry,
            exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNameRegistry,
        ).contents as TranslatableContents
        assertEquals("mahjongcraft.riichi.action.tsumo.message", content.key)
    }

    /** 驗證三種槓型各自對應日麻不同的翻譯 key，不會被混淆成同一種槓。 */
    @Test
    fun `each kan type maps to its own key`() {
        val openKey = (
            GameAction.Kan(GameAction.KanType.OPEN_KAN, Uuid.random(), emptyList())
                .toDisplayText(fiveDot, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
            ).key
        val closedKey = (
            GameAction.Kan(GameAction.KanType.CLOSED_KAN, Uuid.random(), emptyList())
                .toDisplayText(fiveDot, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
            ).key
        val addedKey = (
            GameAction.Kan(GameAction.KanType.ADDED_KAN, Uuid.random(), emptyList())
                .toDisplayText(fiveDot, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
            ).key

        assertEquals("mahjongcraft.riichi.action.kan_open.message", openKey)
        assertEquals("mahjongcraft.riichi.action.kan_closed.message", closedKey)
        assertEquals("mahjongcraft.riichi.action.kan_added.message", addedKey)
    }

    /** 驗證九種九牌顯示成專屬文字，不是通用流局 fallback。 */
    @Test
    fun `kyuushu kyuuhai resolves its dedicated key`() {
        val content = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)
            .toDisplayText(null, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
        assertEquals("mahjongcraft.riichi.action.kyuushu_kyuuhai", content.key)
    }

    /** 驗證規則登記自己的用語時覆寫中立預設，沒有登記的規則沿用預設。 */
    @Test
    fun `a rule overrides the default wording of an action`() {
        actionVocabulary.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
                actionId = BuiltInGameActionIds.RON,
                vocabulary = GameActionVocabulary(labelKey = "example.hud.win", messageKey = "example.message.win"),
            ),
        )

        val taiwanKey = (
            GameAction.Ron(Uuid.random())
                .toDisplayText(fiveDot, TaiwanRuleModuleIds.TAIWAN, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
            ).key
        val riichiKey = (
            GameAction.Ron(Uuid.random())
                .toDisplayText(fiveDot, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
            ).key

        val unregisteredKey = (
            GameAction.Ron(Uuid.random())
                .toDisplayText(fiveDot, "example:rule", actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
            ).key

        assertEquals("example.message.win", taiwanKey)
        assertEquals("mahjongcraft.riichi.action.ron.message", riichiKey)
        assertEquals("mahjongcraft.message.game_action_ron", unregisteredKey)
    }

    /** 驗證非九種九牌的流局原因退回通用 fallback 文字。 */
    @Test
    fun `other exhaustive draw reasons fall back to the generic key`() {
        val otherReason = object : ExhaustiveDrawReason {
            override val id: String = "test:other_draw"
        }
        val content = GameAction.ExhaustiveDraw(otherReason)
            .toDisplayText(null, ruleModuleId, actionVocabulary, displayNameRegistry, assetRegistry, emojiRegistry, exhaustiveDrawReasonDisplayNameRegistry).contents as TranslatableContents
        assertEquals("mahjongcraft.message.game_action_exhaustive_draw", content.key)
    }
}
