package com.doublemoon1119.mahjongcraft.platform.minecraft.extension

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CommonStatisticsItems
import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefaultDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.ai.v0.AiStrategyDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlDisplayOrders
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.DecisionStatusDisplayNameDefaultDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSourceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiCharacterRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiStrategyDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AutomaticControlDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MatchSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PlayerPortraitSourceRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PlayerStatisticsItemDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PublicPlayerIndicatorDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoomMemberAppearanceSourceRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleWordingRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileEmojiRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileLabelRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.RoomMemberAppearanceSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.RoomMemberAppearanceSourceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementFieldIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.MatchSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.text.v0.BuiltInRuleWordingIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.text.v0.RuleWordingDefaultDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileAssetDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileEmojiDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabelColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabelDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabelText
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.blackTextOnRedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.redText
import com.doublemoon1119.mahjongcraft.platform.minecraft.automatic.BuiltInMinecraftAutomaticControlIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.portraitSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.BUILT_IN_MATCH_SETTLEMENT_TEMPLATE_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.BuiltInWinSettlementTemplates
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementTextKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftFlowerTileKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftHudKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileStyles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileLabelRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY

/**
 * MahjongCraft 不屬於任何規則的內建 Minecraft 呈現。所有規則中立的內建登記都寫在這裡。
 *
 * [MinecraftMahjongExtensionBootstrap] 在所有 extension 之前登記它，啟動報告將它的登記列為內建來源。
 * 登記方式與其他 extension 相同，不具有覆寫或繞過重複 key 驗證的特權。
 */
object BuiltInMinecraftMahjongExtension : MinecraftMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("builtin")

    override fun registerAiCharacters(registry: AiCharacterRegistrar) {
        registry.register(BuiltInAiCharacters.TILE_MASCOT)
    }

    override fun registerRoomMemberAppearanceSources(registry: RoomMemberAppearanceSourceRegistrar) {
        registry.register(
            definition = RoomMemberAppearanceSourceDefinition(
                providerId = BuiltInAiCharacters.ROOM_MODEL_SOURCE_ID,
                priority = -100,
                provider = { context ->
                    if (context.isAi && context.hasLiveModel) {
                        RoomMemberAppearanceSource.WorldEntityModel
                    } else {
                        context.character?.preview?.let { RoomMemberAppearanceSource.ActorPreview(it.capabilityId) }
                    }
                },
            ),
        )
    }

    override fun registerPlayerPortraitSources(registry: PlayerPortraitSourceRegistrar) {
        registry.register(
            definition = PlayerPortraitSourceDefinition(
                providerId = BuiltInAiCharacters.PORTRAIT_SOURCE_ID,
                priority = -100,
                provider = { context -> context.character?.face?.portraitSource },
            ),
        )
    }

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        registry.register(BuiltInMinecraftTileAppearances.DEFAULT)
        registry.register(BuiltInMinecraftTileAppearances.TRANSPARENT)
        BuiltInMinecraftTileStyles.TRANSPARENT.forEach(registry::register)
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.SPRING, "flower_spring"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.SUMMER, "flower_summer"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.AUTUMN, "flower_autumn"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.WINTER, "flower_winter"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.PLUM, "flower_plum"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.ORCHID, "flower_orchid"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.CHRYSANTHEMUM, "flower_chrysanthemum"))
        registry.register(MinecraftTileAssetDefinition(FlowerTiles.BAMBOO, "flower_bamboo"))
    }

    /** 花牌以文字列出時（例如牌譜的補花紀錄）顯示牌名。 */
    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registry.register(TileDisplayNameDefinition(FlowerTiles.SPRING, MinecraftFlowerTileKeys.SPRING))
        registry.register(TileDisplayNameDefinition(FlowerTiles.SUMMER, MinecraftFlowerTileKeys.SUMMER))
        registry.register(TileDisplayNameDefinition(FlowerTiles.AUTUMN, MinecraftFlowerTileKeys.AUTUMN))
        registry.register(TileDisplayNameDefinition(FlowerTiles.WINTER, MinecraftFlowerTileKeys.WINTER))
        registry.register(TileDisplayNameDefinition(FlowerTiles.PLUM, MinecraftFlowerTileKeys.PLUM))
        registry.register(TileDisplayNameDefinition(FlowerTiles.ORCHID, MinecraftFlowerTileKeys.ORCHID))
        registry.register(TileDisplayNameDefinition(FlowerTiles.CHRYSANTHEMUM, MinecraftFlowerTileKeys.CHRYSANTHEMUM))
        registry.register(TileDisplayNameDefinition(FlowerTiles.BAMBOO, MinecraftFlowerTileKeys.BAMBOO))
    }

    override fun registerAiStrategyDisplayNames(registry: AiStrategyDisplayNameRegistrar) {
        registry.register(AiStrategyDisplayNameDefinition(RandomAiStrategy.KEY, MinecraftMessageKeys.AI_STRATEGY_RANDOM))
        registry.register(AiStrategyDisplayNameDefinition(BuiltInAiStrategyKeys.BEGINNER, MinecraftMessageKeys.AI_STRATEGY_BEGINNER))
        registry.register(AiStrategyDisplayNameDefinition(BuiltInAiStrategyKeys.INTERMEDIATE, MinecraftMessageKeys.AI_STRATEGY_INTERMEDIATE))
        registry.register(AiStrategyDisplayNameDefinition(BuiltInAiStrategyKeys.ADVANCED, MinecraftMessageKeys.AI_STRATEGY_ADVANCED))
    }

    override fun registerAutomaticControlDisplays(registry: AutomaticControlDisplayRegistrar) {
        registry.register(
            definition = AutomaticControlDisplayDefinition(
                controlId = BuiltInMinecraftAutomaticControlIds.AUTO_SORT_HAND,
                display = AutomaticControlDisplay(
                    labelTranslationKey = MinecraftClientConfigScreenKeys.AUTO_SORT_HAND,
                    descriptionTranslationKey = MinecraftClientConfigScreenKeys.AUTO_SORT_HAND_DESCRIPTION,
                    displayOrder = BuiltInAutomaticControlDisplayOrders.AUTO_SORT_HAND,
                ),
            ),
        )
        registry.register(
            definition = AutomaticControlDisplayDefinition(
                controlId = BuiltInAutomaticControlIds.AUTO_WIN,
                display = AutomaticControlDisplay(
                    labelTranslationKey = BuiltInAutomaticControlTranslationKeys.AUTO_WIN,
                    descriptionTranslationKey = BuiltInAutomaticControlTranslationKeys.AUTO_WIN_DESCRIPTION,
                    displayOrder = BuiltInAutomaticControlDisplayOrders.AUTO_WIN,
                ),
            ),
        )
        registry.register(
            definition = AutomaticControlDisplayDefinition(
                controlId = BuiltInAutomaticControlIds.DECLINE_CALLS,
                display = AutomaticControlDisplay(
                    labelTranslationKey = BuiltInAutomaticControlTranslationKeys.DECLINE_CALLS,
                    descriptionTranslationKey = BuiltInAutomaticControlTranslationKeys.DECLINE_CALLS_DESCRIPTION,
                    displayOrder = BuiltInAutomaticControlDisplayOrders.DECLINE_CALLS,
                ),
            ),
        )
        registry.register(
            definition = AutomaticControlDisplayDefinition(
                controlId = BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
                display = AutomaticControlDisplay(
                    labelTranslationKey = BuiltInAutomaticControlTranslationKeys.AUTO_TSUMOGIRI,
                    descriptionTranslationKey = BuiltInAutomaticControlTranslationKeys.AUTO_TSUMOGIRI_DESCRIPTION,
                    displayOrder = BuiltInAutomaticControlDisplayOrders.AUTO_TSUMOGIRI,
                ),
            ),
        )
    }

    /**
     * 34 種基本牌、八張花牌與未知牌的 asset key 對應的 Unicode「Mahjong Tiles」區塊字元（U+1F000~U+1F02F）。這組字元由
     * `assets/minecraft/font/default.json`（見 `platform/minecraft/common/src/jvmMain/resources`）註冊成自訂 bitmap 字型，
     * 讓文字內容直接顯示成牌面貼圖。規則專屬牌（例如日麻的赤五）由該規則的 extension 登記同一區塊的字元。
     */
    override fun registerTileEmojis(registry: TileEmojiRegistrar) {
        registry.register(TileEmojiDefinition("east", "🀀"))
        registry.register(TileEmojiDefinition("south", "🀁"))
        registry.register(TileEmojiDefinition("west", "🀂"))
        registry.register(TileEmojiDefinition("north", "🀃"))
        registry.register(TileEmojiDefinition("red_dragon", "🀄"))
        registry.register(TileEmojiDefinition("green_dragon", "🀅"))
        registry.register(TileEmojiDefinition("white_dragon", "🀆"))
        registry.register(TileEmojiDefinition("m1", "🀇"))
        registry.register(TileEmojiDefinition("m2", "🀈"))
        registry.register(TileEmojiDefinition("m3", "🀉"))
        registry.register(TileEmojiDefinition("m4", "🀊"))
        registry.register(TileEmojiDefinition("m5", "🀋"))
        registry.register(TileEmojiDefinition("m6", "🀌"))
        registry.register(TileEmojiDefinition("m7", "🀍"))
        registry.register(TileEmojiDefinition("m8", "🀎"))
        registry.register(TileEmojiDefinition("m9", "🀏"))
        registry.register(TileEmojiDefinition("s1", "🀐"))
        registry.register(TileEmojiDefinition("s2", "🀑"))
        registry.register(TileEmojiDefinition("s3", "🀒"))
        registry.register(TileEmojiDefinition("s4", "🀓"))
        registry.register(TileEmojiDefinition("s5", "🀔"))
        registry.register(TileEmojiDefinition("s6", "🀕"))
        registry.register(TileEmojiDefinition("s7", "🀖"))
        registry.register(TileEmojiDefinition("s8", "🀗"))
        registry.register(TileEmojiDefinition("s9", "🀘"))
        registry.register(TileEmojiDefinition("p1", "🀙"))
        registry.register(TileEmojiDefinition("p2", "🀚"))
        registry.register(TileEmojiDefinition("p3", "🀛"))
        registry.register(TileEmojiDefinition("p4", "🀜"))
        registry.register(TileEmojiDefinition("p5", "🀝"))
        registry.register(TileEmojiDefinition("p6", "🀞"))
        registry.register(TileEmojiDefinition("p7", "🀟"))
        registry.register(TileEmojiDefinition("p8", "🀠"))
        registry.register(TileEmojiDefinition("p9", "🀡"))
        registry.register(TileEmojiDefinition("flower_plum", "🀣"))
        registry.register(TileEmojiDefinition("flower_orchid", "🀤"))
        registry.register(TileEmojiDefinition("flower_bamboo", "🀥"))
        registry.register(TileEmojiDefinition("flower_chrysanthemum", "🀦"))
        registry.register(TileEmojiDefinition("flower_spring", "🀧"))
        registry.register(TileEmojiDefinition("flower_summer", "🀨"))
        registry.register(TileEmojiDefinition("flower_autumn", "🀩"))
        registry.register(TileEmojiDefinition("flower_winter", "🀪"))
        registry.register(TileEmojiDefinition(UNKNOWN_TILE_ASSET_KEY, "🀯"))
    }

    /**
     * 34 種基本牌與八張花牌的牌面角落標籤。基本牌的標籤供非中文圈玩家開啟輔助標籤時使用。
     *
     * - 內建映射與第三方映射共用 [TileLabelRegistry.register]，不能覆寫或繞過重複 key 驗證。
     * - [UNKNOWN_TILE_ASSET_KEY] 與尚未提供標籤的牌種一律不註冊。呈現端 [TileLabelRegistry.find] 回傳 `null` 時不顯示標籤。
     * - 基本牌只有右上角標籤，左上角固定不顯示。
     * - 顏色：牌面本身印成紅色的牌（紅中，以及例如日麻的赤五）用黑字，其餘用紅字。
     * - 數牌只顯示點數數字，不標花色字母，花色已由牌面的餅／條／萬圖案表達。
     * - 字牌用字母縮寫：東南西北為 E/S/W/N，紅中為 R，發為 G，白為 Wh。白用兩個字母，避免跟西風的 `W` 混淆。
     * - 花牌的左上與右上各有一個標籤：春夏秋冬右上是紅色中文字、左上是黑色數字，梅蘭菊竹右上是紅色數字、左上是黑色中文字。
     *   數字是各組由 1 到 4 的順序。
     * - 花牌的標籤標記 [TileLabel.forced]，無視玩家本機開關、永遠顯示：八張花牌的圖案只有配色不同，要靠標籤分辨。
     */
    override fun registerTileLabels(registry: TileLabelRegistrar) {
        // 萬子
        registry.register(TileLabelDefinition("m1", redText("1")))
        registry.register(TileLabelDefinition("m2", redText("2")))
        registry.register(TileLabelDefinition("m3", redText("3")))
        registry.register(TileLabelDefinition("m4", redText("4")))
        registry.register(TileLabelDefinition("m5", redText("5")))
        registry.register(TileLabelDefinition("m6", redText("6")))
        registry.register(TileLabelDefinition("m7", redText("7")))
        registry.register(TileLabelDefinition("m8", redText("8")))
        registry.register(TileLabelDefinition("m9", redText("9")))

        // 條子
        registry.register(TileLabelDefinition("s1", redText("1")))
        registry.register(TileLabelDefinition("s2", redText("2")))
        registry.register(TileLabelDefinition("s3", redText("3")))
        registry.register(TileLabelDefinition("s4", redText("4")))
        registry.register(TileLabelDefinition("s5", redText("5")))
        registry.register(TileLabelDefinition("s6", redText("6")))
        registry.register(TileLabelDefinition("s7", redText("7")))
        registry.register(TileLabelDefinition("s8", redText("8")))
        registry.register(TileLabelDefinition("s9", redText("9")))

        // 餅子
        registry.register(TileLabelDefinition("p1", redText("1")))
        registry.register(TileLabelDefinition("p2", redText("2")))
        registry.register(TileLabelDefinition("p3", redText("3")))
        registry.register(TileLabelDefinition("p4", redText("4")))
        registry.register(TileLabelDefinition("p5", redText("5")))
        registry.register(TileLabelDefinition("p6", redText("6")))
        registry.register(TileLabelDefinition("p7", redText("7")))
        registry.register(TileLabelDefinition("p8", redText("8")))
        registry.register(TileLabelDefinition("p9", redText("9")))

        // 風牌
        registry.register(TileLabelDefinition("east", redText("E")))
        registry.register(TileLabelDefinition("south", redText("S")))
        registry.register(TileLabelDefinition("west", redText("W")))
        registry.register(TileLabelDefinition("north", redText("N")))

        // 三元牌：紅中牌面本身印刷成紅色，跟赤牌歸為同一種黑字規則
        registry.register(TileLabelDefinition("red_dragon", blackTextOnRedTile("R")))
        registry.register(TileLabelDefinition("green_dragon", redText("G")))
        registry.register(TileLabelDefinition("white_dragon", redText("Wh")))

        // 四季花牌：右上紅色中文字、左上黑色數字，依春夏秋冬排序
        registry.register(TileLabelDefinition("flower_spring", seasonalFlower(chinese = "春", order = "1")))
        registry.register(TileLabelDefinition("flower_summer", seasonalFlower(chinese = "夏", order = "2")))
        registry.register(TileLabelDefinition("flower_autumn", seasonalFlower(chinese = "秋", order = "3")))
        registry.register(TileLabelDefinition("flower_winter", seasonalFlower(chinese = "冬", order = "4")))

        // 四君子花牌：右上紅色數字、左上黑色中文字，依梅蘭菊竹排序
        registry.register(TileLabelDefinition("flower_plum", plantFlower(chinese = "梅", order = "1")))
        registry.register(TileLabelDefinition("flower_orchid", plantFlower(chinese = "蘭", order = "2")))
        registry.register(TileLabelDefinition("flower_chrysanthemum", plantFlower(chinese = "菊", order = "3")))
        registry.register(TileLabelDefinition("flower_bamboo", plantFlower(chinese = "竹", order = "4")))
    }

    /** 通用 fallback 模板與共用欄位。 */
    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registry.register(BuiltInWinSettlementTemplates.GENERIC)
        registry.register(
            // 不攤牌的贏家沒有手牌，欄位不存在，版面可以整行省略。
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.COMPLETE_HAND) { snapshot ->
                snapshot.tileAssetKeys.takeIf { it.isNotEmpty() }?.let(PresentationValue::TileListValue)
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.COMPLETE_HAND_GROUPS) { snapshot ->
                snapshot.tileGroups.takeIf { groups -> groups.any { it.isNotEmpty() } }?.let(PresentationValue::TileGroupsValue)
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.OUTCOME_TITLE) { snapshot ->
                PresentationValue.TextValue(snapshot.winActionLabelKey)
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.WINNER_POSITION) { snapshot ->
                if (snapshot.winnerCount > 1) {
                    PresentationValue.TextValue("(%s/%s)", listOf(snapshot.winnerPosition.toString(), snapshot.winnerCount.toString()))
                } else {
                    null
                }
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.WINNER_SUMMARY) { snapshot ->
                if (snapshot.isTsumo) {
                    PresentationValue.TextValue("%s", listOf(snapshot.winnerDisplayName))
                } else {
                    PresentationValue.TextValue(
                        translationKey = WinSettlementTextKeys.RON_RELATIONSHIP,
                        arguments = listOf(snapshot.winnerDisplayName, snapshot.responsiblePlayerDisplayName.orEmpty()),
                    )
                }
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.WINNER_IDENTITY) { snapshot ->
                PresentationValue.PlayerIdentityValue(snapshot.winnerId, snapshot.winnerDisplayName, snapshot.winnerIsAi)
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.RESPONSIBLE_PLAYER_IDENTITY) { snapshot ->
                snapshot.responsiblePlayerId?.let { id ->
                    PresentationValue.PlayerIdentityValue(
                        playerId = id,
                        displayName = snapshot.responsiblePlayerDisplayName.orEmpty(),
                        isAi = snapshot.responsiblePlayerIsAi == true,
                    )
                }
            },
        )
        registry.register(WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.PAYMENT_SUMMARY) { null })
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.WINNING_TILE) { snapshot ->
                snapshot.winningTileAssetKey?.let(PresentationValue::TileValue)
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(BuiltInWinSettlementFieldIds.TOTAL_SCORE) { snapshot ->
                PresentationValue.TextValue(WinSettlementTextKeys.TOTAL_SCORE, listOf(snapshot.totalScore.toString()))
            },
        )
    }

    override fun registerMatchSettlementPresentationTemplates(registry: MatchSettlementPresentationTemplateRegistrar) {
        registry.register(
            template = MatchSettlementPresentationTemplate(
                key = BUILT_IN_MATCH_SETTLEMENT_TEMPLATE_KEY,
                titleTranslationKey = MinecraftMessageKeys.MATCH_SETTLEMENT_TITLE,
            ),
        )
    }

    /** 不屬於任何規則的局況行：第幾局與牌牆剩餘張數。 */
    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registry.register(RoundInfoLineDisplayDefinition(BuiltInRoundInfoLineKeys.ROUND_NUMBER, RoundInfoLineDisplay(MinecraftMessageKeys.ROUND_INFO_ROUND_NUMBER)))
        registry.register(RoundInfoLineDisplayDefinition(BuiltInRoundInfoLineKeys.WALL_REMAINING, RoundInfoLineDisplay(MinecraftMessageKeys.ROUND_INFO_WALL_REMAINING)))
    }

    override fun registerPublicPlayerIndicatorDisplays(registry: PublicPlayerIndicatorDisplayRegistrar) {
        registry.register(
            definition = PublicPlayerIndicatorDisplayDefinition(
                id = BuiltInPaymentReasonIds.PAO,
                display = PublicPlayerIndicatorDisplay(MinecraftMessageKeys.PLAYER_INDICATOR_PAO, colorRgb = PAO_PAYMENT_REASON_COLOR),
            ),
        )
        listOf(
            BuiltInPaymentReasonIds.WIN to MinecraftMessageKeys.PAYMENT_REASON_WIN,
            BuiltInPaymentReasonIds.DEAL_IN to MinecraftMessageKeys.PAYMENT_REASON_DEAL_IN,
            BuiltInPaymentReasonIds.SELF_DRAWN_ON to MinecraftMessageKeys.PAYMENT_REASON_SELF_DRAWN_ON,
            BuiltInPaymentReasonIds.STICK_POT to MinecraftMessageKeys.PAYMENT_REASON_STICK_POT,
            BuiltInPaymentReasonIds.COMBO_BONUS to MinecraftMessageKeys.PAYMENT_REASON_COMBO_BONUS,
        ).forEach { (id, translationKey) ->
            registry.register(PublicPlayerIndicatorDisplayDefinition(id, PublicPlayerIndicatorDisplay(translationKey)))
        }
    }

    /** 摸完提示與牌譜槓動作的中立用語。說法不同的規則以同一個文字 ID 覆寫。 */
    override fun registerRuleWordings(registry: RuleWordingRegistrar) {
        registry.register(RuleWordingDefaultDefinition(BuiltInRuleWordingIds.WALL_EXHAUSTED, MinecraftMessageKeys.WALL_EXHAUSTED))
        registry.register(RuleWordingDefaultDefinition(BuiltInRuleWordingIds.HISTORY_KAN, MinecraftHistoryScreenKeys.ROUND_ACTION_KAN))
    }

    /** 核心動作的中立預設用語與操作卡順序。說法不同的規則登記同一個動作 ID 即可覆寫，不需要改動呈現程式。 */
    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.CHI,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_CHI, MinecraftMessageKeys.GAME_ACTION_CHI, order = 0),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.PON,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_PON, MinecraftMessageKeys.GAME_ACTION_PON, order = 1),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.KAN_OPEN,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_KAN_OPEN, MinecraftMessageKeys.GAME_ACTION_KAN_OPEN, order = 2),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.KAN_CLOSED,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_KAN_CLOSED, MinecraftMessageKeys.GAME_ACTION_KAN_CLOSED, order = 2),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.KAN_ADDED,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_KAN_ADDED, MinecraftMessageKeys.GAME_ACTION_KAN_ADDED, order = 2),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.RON,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_RON, MinecraftMessageKeys.GAME_ACTION_RON, order = 3),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.TSUMO,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_TSUMO, MinecraftMessageKeys.GAME_ACTION_TSUMO, order = 4),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.PASS,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_PASS, MinecraftMessageKeys.GAME_ACTION_PASS),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = BuiltInGameActionIds.DISCARD,
                vocabulary = GameActionVocabulary(MinecraftHudKeys.ACTION_DISCARD, MinecraftMessageKeys.GAME_ACTION_DISCARD),
            ),
        )
    }

    /** 中立預設：和牌資格沒有特殊限制。 */
    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        registry.register(DecisionStatusDisplayNameDefaultDefinition(WaitingTileAvailabilityIds.WIN_AVAILABLE, MinecraftHudKeys.WIN_AVAILABILITY_AVAILABLE))
    }

    /** 所有規則共同的統計項目。 */
    override fun registerPlayerStatisticsItemDisplays(registry: PlayerStatisticsItemDisplayRegistrar) {
        registry.register(PlayerStatisticsItemDisplayDefinition(CommonStatisticsItems.CALL_RATE, PlayerStatisticsItemDisplay(MinecraftStatisticsScreenKeys.CALL_RATE, MinecraftStatisticsScreenKeys.CALL_RATE_TOOLTIP)))
        registry.register(PlayerStatisticsItemDisplayDefinition(CommonStatisticsItems.WIN_TURN, PlayerStatisticsItemDisplay(MinecraftStatisticsScreenKeys.WIN_TURN, MinecraftStatisticsScreenKeys.WIN_TURN_TOOLTIP)))
    }
}

/** 包牌付款原因的文字顏色。與分數增減的紅綠色區隔。 */
private const val PAO_PAYMENT_REASON_COLOR: Int = 0xFFB05C

/**
 * 建立四季花牌標籤：右上紅色中文字、左上黑色排序數字，永遠顯示（理由見 [BuiltInMinecraftMahjongExtension.registerTileLabels]）。
 *
 * @param chinese 花牌的中文字。
 * @param order 春夏秋冬順序中的數字。
 * @return 永遠顯示的季節花牌標籤。
 */
private fun seasonalFlower(chinese: String, order: String): TileLabel = TileLabel(
    topLeft = TileLabelText(order, TileLabelColor.BLACK),
    topRight = TileLabelText(chinese, TileLabelColor.RED),
    forced = true,
)

/**
 * 建立四君子花牌標籤：右上紅色排序數字、左上黑色中文字，永遠顯示（理由見 [BuiltInMinecraftMahjongExtension.registerTileLabels]）。
 *
 * @param chinese 花牌的中文字。
 * @param order 梅蘭菊竹順序中的數字。
 * @return 永遠顯示的四君子花牌標籤。
 */
private fun plantFlower(chinese: String, order: String): TileLabel = TileLabel(
    topLeft = TileLabelText(chinese, TileLabelColor.BLACK),
    topRight = TileLabelText(order, TileLabelColor.RED),
    forced = true,
)
