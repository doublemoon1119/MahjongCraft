package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.DecisionStatusDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TablePropDescriberRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementRuleTemplateBindingDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriberDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.BuiltInMinecraftTileAppearanceIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftRuleTileAppearanceDefinition
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys

/**
 * 依規則模組 ID 登記的日麻 Minecraft 呈現，讓使用日麻規則元件的規則模組沿用日麻的牌面、結算版面、語音、局況資訊、
 * 動作用語、決策狀態與桌面物件。
 *
 * 這裡只登記綁定到規則模組的項目。它們引用的共用內容，例如日麻結算模板、局況行文字與赤五貼圖，由
 * [RiichiMinecraftMahjongExtension] 登記一次。供託由桌況的日麻供託組件提供。
 */
object RiichiFamilyMinecraftPresentation {
    /**
     * 登記預設牌面外觀。
     *
     * @param registry 牌面資源 registry。
     * @param ruleModuleId 要登記的規則模組 ID。
     */
    fun registerTileAppearance(registry: MinecraftTileAssetRegistrar, ruleModuleId: String) {
        registry.register(MinecraftRuleTileAppearanceDefinition(ruleModuleId, BuiltInMinecraftTileAppearanceIds.DEFAULT))
    }

    /**
     * 綁定日麻和牌結算模板。
     *
     * @param registry 和牌結算呈現 registry。
     * @param ruleModuleId 要綁定的規則模組 ID。
     */
    fun registerWinSettlementTemplate(registry: WinSettlementPresentationTemplateRegistrar, ruleModuleId: String) {
        registry.register(WinSettlementRuleTemplateBindingDefinition(ruleModuleId, RiichiWinSettlementTemplates.RIICHI_KEY))
    }

    /**
     * 依動作 ID 登記宣告語音。
     *
     * @param registry 動作語音 registry。
     * @param ruleModuleId 要登記的規則模組 ID。
     */
    fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar, ruleModuleId: String) {
        listOf(
            BuiltInGameActionSoundIds.CHI to RiichiGameActionVoiceSoundIds.CHII,
            BuiltInGameActionSoundIds.PON to RiichiGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to RiichiGameActionVoiceSoundIds.KAN,
            RiichiGameAction.Riichi.id to RiichiGameActionVoiceSoundIds.RIICHI,
            BuiltInGameActionSoundIds.RON to RiichiGameActionVoiceSoundIds.RON,
            BuiltInGameActionSoundIds.TSUMO to RiichiGameActionVoiceSoundIds.TSUMO,
        ).forEach { (actionId, soundId) ->
            registry.register(
                definition = GameActionSoundDefinition(
                    ruleModuleId = ruleModuleId,
                    actionId = actionId,
                    presentation = GameActionSoundPresentation(soundId),
                ),
            )
        }
    }

    /**
     * 登記局況資訊：場風、局數與本場數，供託不為零時的立直棒數量，以及活牌剩餘張數。
     *
     * @param registry 局況資訊 registry。
     * @param ruleModuleId 要登記的規則模組 ID。
     */
    fun registerRoundInfo(registry: RoundInfoLineDisplayRegistrar, ruleModuleId: String) {
        registry.register(RoundInfoLineProviderDefinition(ruleModuleId, RiichiRoundInfoLines))
    }

    /**
     * 登記立直與九種九牌的動作用語，接在核心動作（自摸為 4）之後。[includesPullNorth] 為 true 時另登記拔北。
     *
     * @param registry 動作用語 registry。
     * @param ruleModuleId 要登記的規則模組 ID。
     * @param includesPullNorth 規則是否可以拔北。
     */
    fun registerGameActionVocabulary(
        registry: GameActionVocabularyRegistrar,
        ruleModuleId: String,
        includesPullNorth: Boolean,
    ) {
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = ruleModuleId,
                actionId = RiichiGameAction.Riichi.id,
                vocabulary = GameActionVocabulary(
                    labelKey = RiichiTranslationKeys.ACTION_RIICHI,
                    order = RIICHI_ACTION_ORDER,
                    descriptionKey = RiichiTranslationKeys.ACTION_RIICHI_DESCRIPTION,
                    replayMarker = GameActionReplayMarker.DECLARATION,
                ),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = ruleModuleId,
                actionId = RiichiExhaustiveDrawReason.KyuushuKyuuhai.id,
                vocabulary = GameActionVocabulary(
                    labelKey = RiichiTranslationKeys.ACTION_KYUUSHU_KYUUHAI,
                    order = KYUUSHU_KYUUHAI_ACTION_ORDER,
                    descriptionKey = RiichiTranslationKeys.ACTION_KYUUSHU_KYUUHAI_DESCRIPTION,
                ),
            ),
        )
        listOf(
            BuiltInGameActionIds.CHI to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_CHI, RiichiTranslationKeys.ACTION_CHI_MESSAGE, order = 0),
            BuiltInGameActionIds.PON to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_PON, RiichiTranslationKeys.ACTION_PON_MESSAGE, order = 1),
            BuiltInGameActionIds.KAN_OPEN to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_KAN, RiichiTranslationKeys.ACTION_KAN_OPEN_MESSAGE, order = 2),
            BuiltInGameActionIds.KAN_CLOSED to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_KAN, RiichiTranslationKeys.ACTION_KAN_CLOSED_MESSAGE, order = 2),
            BuiltInGameActionIds.KAN_ADDED to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_KAN, RiichiTranslationKeys.ACTION_KAN_ADDED_MESSAGE, order = 2),
            BuiltInGameActionIds.RON to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_RON, RiichiTranslationKeys.ACTION_RON_MESSAGE, order = 3),
            BuiltInGameActionIds.TSUMO to RiichiCoreActionWording(RiichiTranslationKeys.ACTION_TSUMO, RiichiTranslationKeys.ACTION_TSUMO_MESSAGE, order = 4),
        ).forEach { (actionId, wording) ->
            registry.register(
                definition = GameActionVocabularyDefinition(
                    ruleModuleId = ruleModuleId,
                    actionId = actionId,
                    vocabulary = GameActionVocabulary(labelKey = wording.labelKey, messageKey = wording.messageKey, order = wording.order),
                ),
            )
        }
        if (!includesPullNorth) return
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = ruleModuleId,
                actionId = RiichiGameAction.PullNorth.id,
                vocabulary = GameActionVocabulary(
                    labelKey = RiichiTranslationKeys.ACTION_PULL_NORTH,
                    order = PULL_NORTH_ACTION_ORDER,
                    descriptionKey = RiichiTranslationKeys.ACTION_PULL_NORTH_DESCRIPTION,
                    replayMarker = GameActionReplayMarker.MELD,
                ),
            ),
        )
    }

    /**
     * 登記振聽與和牌限制等捨牌分析狀態的名稱。
     *
     * @param registry 決策狀態名稱 registry。
     * @param ruleModuleId 要登記的規則模組 ID。
     */
    fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar, ruleModuleId: String) {
        listOf(
            RiichiDiscardReadinessAnalyzer.StatusIds.DISCARD_FURITEN to RiichiTranslationKeys.HUD_FURITEN_DISCARD,
            RiichiDiscardReadinessAnalyzer.StatusIds.TEMPORARY_FURITEN to RiichiTranslationKeys.HUD_FURITEN_TEMPORARY,
            RiichiDiscardReadinessAnalyzer.StatusIds.PERMANENT_FURITEN to RiichiTranslationKeys.HUD_FURITEN_PERMANENT,
            RiichiDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to RiichiTranslationKeys.HUD_WIN_TSUMO_ONLY,
            RiichiDiscardReadinessAnalyzer.StatusIds.WIN_NO_YAKU to RiichiTranslationKeys.HUD_WIN_NO_YAKU,
            RiichiDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to RiichiTranslationKeys.HUD_WIN_BELOW_MINIMUM,
        ).forEach { (statusId, translationKey) ->
            registry.register(DecisionStatusDisplayNameDefinition(ruleModuleId, statusId, translationKey))
        }
    }

    /**
     * 登記立直棒等日麻桌面物件。
     *
     * @param registry 桌面物件說明 registry。
     * @param ruleModuleId 要登記的規則模組 ID。
     */
    fun registerTableProps(registry: TablePropDescriberRegistrar, ruleModuleId: String) {
        registry.register(TablePropDescriberDefinition(ruleModuleId, RiichiTableProps))
    }
}

/** 日麻的局況行。供託為零時省略供託行。 */
internal object RiichiRoundInfoLines : RoundInfoLineProvider {
    override fun buildLines(tableState: TableState): List<RoundInfoLine> = listOfNotNull(
        RoundInfoLine(
            key = RIICHI_TITLE_KEY,
            args = listOf(
                RoundInfoArgument.WindValue(tableState.prevalentWind),
                RoundInfoArgument.Number(tableState.localRoundNumber),
                RoundInfoArgument.Number(tableState.comboCount),
            ),
        ),
        stickPotLine(tableState),
        wallRemainingLine(tableState),
    )

    override fun buildTableLines(tableState: TableState): List<RoundInfoLine> = listOfNotNull(
        RoundInfoLine(
            key = RIICHI_TABLE_ROUND_KEY,
            args = listOf(RoundInfoArgument.WindValue(tableState.prevalentWind), RoundInfoArgument.Number(tableState.localRoundNumber)),
        ),
        RoundInfoLine(RIICHI_TABLE_REPEAT_KEY, listOf(RoundInfoArgument.Number(tableState.comboCount))),
        stickPotLine(tableState),
        wallRemainingLine(tableState),
    )

    /** 寶牌指示牌。裏寶牌在和牌時才公開，不計算在內。 */
    override fun maximumFaceUpWallTiles(tableState: TableState): Int = RiichiWallProgress.MAX_DORA_INDICATOR_COUNT

    /**
     * 累積供託的立直棒數量行。
     *
     * @param tableState 目前桌況。
     * @return 供託行。沒有供託時為 null。
     */
    private fun stickPotLine(tableState: TableState): RoundInfoLine? {
        val stickPotCount = tableState.riichiPotPoints() / RIICHI_STICK_POINTS
        return RoundInfoLine(RIICHI_STICK_POT_KEY, listOf(RoundInfoArgument.Number(stickPotCount))).takeIf { stickPotCount > 0 }
    }

    /**
     * 剩餘張數行。
     *
     * @param tableState 目前桌況。
     * @return 剩餘張數行。
     */
    private fun wallRemainingLine(tableState: TableState): RoundInfoLine = RoundInfoLine(
        key = BuiltInRoundInfoLineKeys.WALL_REMAINING,
        args = listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount)),
    )
}

/** 場風、局數與本場數組成的標題行 key。 */
internal const val RIICHI_TITLE_KEY: String = "mahjongcraft:riichi/round_title"

/** 桌面局況面板的場風與局數行 key。 */
internal const val RIICHI_TABLE_ROUND_KEY: String = "mahjongcraft:riichi/table_round"

/** 桌面局況面板的本場數行 key。 */
internal const val RIICHI_TABLE_REPEAT_KEY: String = "mahjongcraft:riichi/table_repeat"

/** 0.4.0 保存的牌譜使用的剩餘張數行 key，只用來顯示那些牌譜。 */
internal const val RIICHI_WALL_REMAINING_KEY: String = "mahjongcraft:riichi/wall_remaining"

/** 累積供託立直棒數量行的 key。 */
internal const val RIICHI_STICK_POT_KEY: String = "mahjongcraft:riichi/stick_pot"

/** 立直在操作卡中的順序。 */
private const val RIICHI_ACTION_ORDER: Int = 5

/** 九種九牌在操作卡中的順序。 */
private const val KYUUSHU_KYUUHAI_ACTION_ORDER: Int = 6

/** 拔北在操作卡中的順序。 */
private const val PULL_NORTH_ACTION_ORDER: Int = 7

/**
 * 核心動作的日麻說法。操作卡順序與共用預設相同。
 *
 * @property labelKey 操作卡名稱的翻譯鍵。
 * @property messageKey 聊天訊息的翻譯鍵。
 * @property order 操作卡排序值。
 */
private data class RiichiCoreActionWording(
    val labelKey: String,
    val messageKey: String,
    val order: Int,
)
