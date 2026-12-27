package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0.HudPreviewScenarioDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPlayerRelationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.hud.HudPreviewScenarioRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudBounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.draggedHudRatio
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.hudCoordinate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionCard
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.DecisionCardLayout
import kotlin.math.roundToInt

/**
 * 可拖曳的 HUD 配置區塊。
 *
 * @property translationKey 區塊名稱翻譯鍵。
 * @property adjustsHorizontally 這個區塊是否可調整水平位置。固定水平置中的動態寬度面板為 `false`，
 * 拖曳時只更新垂直比例。
 * @property hasScenarios 編輯器能否切換這個 HUD 的預覽情境。平常的操作面板與滑鼠模式的操作按鈕有情境。
 * @property mouseModeElement 滑鼠模式中的哪一個 HUD。平常顯示的 HUD 為 null。
 */
internal enum class HudElement(
    val translationKey: String,
    val adjustsHorizontally: Boolean,
    val hasScenarios: Boolean = false,
    val mouseModeElement: MouseModeHudElement? = null,
) {
    /** 操作面板。寬度隨候選動作數量變動，固定水平置中。 */
    DECISION(
        translationKey = MinecraftClientConfigScreenKeys.HUD_LAYOUT_DECISION_PANEL,
        adjustsHorizontally = false,
        hasScenarios = true,
    ),

    /** 一般倒數與等待提醒。兩軸皆可調整。 */
    COMPACT(
        translationKey = MinecraftClientConfigScreenKeys.HUD_LAYOUT_COMPACT_PROMPT,
        adjustsHorizontally = true,
    ),

    /** 手牌分析。寬度隨分析內容變動，固定水平置中。 */
    ANALYSIS(
        translationKey = MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS,
        adjustsHorizontally = false,
    ),

    /** 自動操作狀態。整組共用一個位置，兩軸皆可調整。 */
    AUTOMATIC_CONTROL(
        translationKey = MinecraftClientConfigScreenKeys.HUD_LAYOUT_AUTOMATIC_CONTROL_STATUS,
        adjustsHorizontally = true,
    ),

    /** 滑鼠模式的操作按鈕。兩軸皆可調整。 */
    MOUSE_ACTIONS(
        translationKey = MouseModeHudElement.ACTIONS.translationKey,
        adjustsHorizontally = true,
        hasScenarios = true,
        mouseModeElement = MouseModeHudElement.ACTIONS,
    ),

    /** 滑鼠模式的倒數。兩軸皆可調整。 */
    MOUSE_COUNTDOWN(
        translationKey = MouseModeHudElement.COUNTDOWN.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.COUNTDOWN,
    ),

    /** 滑鼠模式的手牌分析。兩軸皆可調整。 */
    MOUSE_HAND_ANALYSIS(
        translationKey = MouseModeHudElement.HAND_ANALYSIS.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.HAND_ANALYSIS,
    ),

    /** 滑鼠模式的本局資訊。兩軸皆可調整。 */
    MOUSE_ROUND_INFO(
        translationKey = MouseModeHudElement.ROUND_INFO.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.ROUND_INFO,
    ),

    /** 滑鼠模式的自動操作清單。兩軸皆可調整。 */
    MOUSE_AUTOMATIC_CONTROL(
        translationKey = MouseModeHudElement.AUTOMATIC_CONTROL.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.AUTOMATIC_CONTROL,
    ),

    /** 滑鼠模式的對面那一家的資訊。兩軸皆可調整。 */
    MOUSE_PLAYER_ACROSS(
        translationKey = MouseModeHudElement.PLAYER_ACROSS.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.PLAYER_ACROSS,
    ),

    /** 滑鼠模式的左邊那一家的資訊。兩軸皆可調整。 */
    MOUSE_PLAYER_LEFT(
        translationKey = MouseModeHudElement.PLAYER_LEFT.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.PLAYER_LEFT,
    ),

    /** 滑鼠模式的右邊那一家的資訊。兩軸皆可調整。 */
    MOUSE_PLAYER_RIGHT(
        translationKey = MouseModeHudElement.PLAYER_RIGHT.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.PLAYER_RIGHT,
    ),

    /** 滑鼠模式的自己的資訊。兩軸皆可調整。 */
    MOUSE_PLAYER_SELF(
        translationKey = MouseModeHudElement.PLAYER_SELF.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.PLAYER_SELF,
    ),

    /** 滑鼠模式的設定按鈕。兩軸皆可調整。 */
    MOUSE_SETTINGS_BUTTON(
        translationKey = MouseModeHudElement.SETTINGS_BUTTON.translationKey,
        adjustsHorizontally = true,
        mouseModeElement = MouseModeHudElement.SETTINGS_BUTTON,
    ),

    ;

    /** 這個區塊屬於編輯器的哪一頁。 */
    val page: HudLayoutPage get() = if (mouseModeElement == null) HudLayoutPage.STANDARD else HudLayoutPage.MOUSE_MODE
}

/**
 * 編輯器的一頁，平常與滑鼠模式的 HUD 分開編輯。
 *
 * @property translationKey 頁面名稱翻譯鍵。
 */
internal enum class HudLayoutPage(val translationKey: String) {
    /** 平常顯示的 HUD。 */
    STANDARD(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PAGE_STANDARD),

    /** 滑鼠模式中顯示的 HUD。 */
    MOUSE_MODE(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PAGE_MOUSE_MODE),
    ;

    /** 這一頁的全部 HUD 區塊。 */
    val elements: List<HudElement> get() = HudElement.entries.filter { it.page == this }
}

/**
 * 非作用中 HUD 的兩種可見性。
 *
 * @property translationKey 選項名稱翻譯鍵。
 */
internal enum class HudPreviewVisibility(val translationKey: String) {
    /** 只顯示外框與名稱。 */
    OUTLINE(MinecraftClientConfigScreenKeys.HUD_LAYOUT_VISIBILITY_OUTLINE),

    /** 完全隱藏。 */
    HIDDEN(MinecraftClientConfigScreenKeys.HUD_LAYOUT_VISIBILITY_HIDDEN),
}

/**
 * 操作面板可切換的代表性預覽情境。
 *
 * 每個情境是一份與正式對局相同格式的範例決策提示。編輯器以它畫出真實的操作面板，預覽尺寸也由實際操作面板的版面
 * （[DecisionCardLayout]）計算，因此編輯器中的位置與遊戲中面板的位置一致。
 *
 * - 第一個是 MahjongCraft 內建的中立情境 [CALL]。
 * - 之後是規則與擴充登記的情境（[HudPreviewScenarioDefinition]），依登記順序排列。
 *
 * @property id 情境識別碼。
 * @property translationKey 情境名稱翻譯鍵。
 * @property prompt 情境的範例決策提示。
 */
internal data class HudPreviewScenario(
    val id: String,
    val translationKey: String,
    val prompt: PlayerDecisionPromptDto,
) {
    /**
     * 這個情境在 [screenWidth] × [screenHeight] 畫面上的操作面板版面。不含標題文字寬度與倒數寬度。
     *
     * 編輯器量測到實際文字後的尺寸優先，這裡只在尚未量測時提供預覽尺寸。
     *
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 範例操作面板版面。
     */
    fun layout(screenWidth: Int, screenHeight: Int): DecisionCardLayout = DecisionCardLayout(
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        cards = prompt.actions
            .filterNot { it.actionId == BuiltInGameActionIds.PASS }
            .map { DecisionCard(previewTileCount = it.previewTileAssetKeys.size, hasClaimedTileMarker = it.claimedTileIndex != null) },
        headerTextWidth = 0,
        triggerLineCount = 1,
        triggerTextWidth = 0,
        hasTriggerTile = true,
        panelRatioY = 0.0,
        timerWidth = 0,
    )

    companion object {
        /** 吃、碰、槓：上家打出五條，手上有三張五條與三、四、六條各一張，可以碰、明槓或兩種吃。用語不依任何規則。 */
        val CALL: HudPreviewScenario = HudPreviewScenario(
            id = "mahjongcraft:call",
            translationKey = MinecraftClientConfigScreenKeys.HUD_LAYOUT_SCENARIO_CALL,
            prompt = previewPrompt(
                triggerTileAssetKey = "s5",
                fromLeftPlayer = true,
                actions = listOf(
                    previewAction(BuiltInGameActionIds.PON, listOf("s5", "s5", "s5")),
                    previewAction(BuiltInGameActionIds.KAN_OPEN, listOf("s5", "s5", "s5", "s5")),
                    previewAction(BuiltInGameActionIds.CHI, listOf("s4", "s5", "s6"), claimedTileIndex = 1),
                    previewAction(BuiltInGameActionIds.CHI, listOf("s3", "s4", "s5"), claimedTileIndex = 2),
                    previewAction(BuiltInGameActionIds.PASS, emptyList()),
                ),
                ruleModuleId = null,
            ),
        )

        /**
         * 編輯器可切換的全部情境：內建的 [CALL] 在前，之後依登記順序排列 [registry] 中的情境。
         *
         * @param registry 擴充登記的情境。
         * @return 依切換順序排列的情境。
         */
        fun all(registry: HudPreviewScenarioRegistry): List<HudPreviewScenario> = listOf(CALL) + registry.scenarios.map(::of)

        /**
         * 「如何開始」的宣告選牌範例：依登記順序第一個帶宣告選牌動作的情境中，只留下那張動作卡與跳過。
         *
         * @param registry 擴充登記的情境。
         * @return 範例決策提示。沒有情境帶宣告選牌動作時為 null。
         */
        fun declarationTileChoiceExample(registry: HudPreviewScenarioRegistry): PlayerDecisionPromptDto? {
            val definition = registry.firstDeclarationTileChoiceScenario() ?: return null
            val action = definition.actions.single { it.actionId == definition.declarationTileChoiceActionId }
            return previewPrompt(
                triggerTileAssetKey = definition.triggerTileAssetKey,
                fromLeftPlayer = definition.triggerFromLeftPlayer,
                actions = listOf(action.toDto(), previewAction(BuiltInGameActionIds.PASS, emptyList())),
                ruleModuleId = definition.ruleModuleId,
            )
        }

        /**
         * 把登記的情境定義轉成預覽用的決策提示。面板最後固定加上跳過。
         *
         * @param definition 情境定義。
         * @return 預覽情境。
         */
        private fun of(definition: HudPreviewScenarioDefinition): HudPreviewScenario = HudPreviewScenario(
            id = definition.id,
            translationKey = definition.translationKey,
            prompt = previewPrompt(
                triggerTileAssetKey = definition.triggerTileAssetKey,
                fromLeftPlayer = definition.triggerFromLeftPlayer,
                actions = definition.actions.map { it.toDto() } + previewAction(BuiltInGameActionIds.PASS, emptyList()),
                ruleModuleId = definition.ruleModuleId,
            ),
        )

        /** 把登記的動作卡轉成預覽用的動作 DTO。 */
        private fun HudPreviewAction.toDto(): PlayerDecisionActionDto = previewAction(
            actionId = actionId,
            previewTileAssetKeys = previewTileAssetKeys,
            claimedTileIndex = claimedTileIndex,
        )
    }
}

/**
 * 預覽情境的範例決策提示。來自上家捨牌時附上來源玩家，否則是自己摸到 [triggerTileAssetKey]。
 *
 * @param triggerTileAssetKey 觸發決策的牌面素材鍵。
 * @param fromLeftPlayer 是否由左手邊玩家打出觸發牌。
 * @param actions 範例決策動作。
 * @param ruleModuleId 決定動作用語的規則。null 時使用中立用語。
 * @param triggerPlayerName 打出觸發牌的範例玩家名稱。
 * @return 用於預覽的決策提示 DTO。
 */
internal fun previewPrompt(
    triggerTileAssetKey: String,
    fromLeftPlayer: Boolean,
    actions: List<PlayerDecisionActionDto>,
    ruleModuleId: String?,
    triggerPlayerName: String = PREVIEW_TRIGGER_PLAYER_NAME,
): PlayerDecisionPromptDto = PlayerDecisionPromptDto(
    matchId = null,
    decisionKey = "hud_layout_preview",
    ruleModuleId = ruleModuleId,
    actions = actions,
    triggerTileAssetKey = triggerTileAssetKey,
    triggerPlayerId = if (fromLeftPlayer) PREVIEW_TRIGGER_PLAYER_ID else null,
    triggerPlayerName = if (fromLeftPlayer) triggerPlayerName else null,
    triggerPlayerRelation = if (fromLeftPlayer) DecisionPlayerRelationDto.LEFT else null,
    triggerActionId = if (fromLeftPlayer) BuiltInGameActionIds.DISCARD else null,
    ruleDecision = null,
    discardAnalyses = emptyList(),
    undiscardableTileIds = emptyList(),
)

/**
 * 預覽情境的一張動作卡。
 *
 * @param actionId 動作識別碼。
 * @param previewTileAssetKeys 動作卡顯示的牌面素材鍵。
 * @param claimedTileIndex 被鳴取牌在牌列中的索引。沒有鳴取牌時為 null。
 * @return 用於預覽的動作 DTO。
 */
internal fun previewAction(
    actionId: String,
    previewTileAssetKeys: List<String>,
    claimedTileIndex: Int? = null,
): PlayerDecisionActionDto = PlayerDecisionActionDto(
    token = actionId,
    actionId = actionId,
    referenceTileAssetKey = null,
    previewTileAssetKeys = previewTileAssetKeys,
    claimedTileIndex = claimedTileIndex,
    tileSelection = null,
)

/** 鳴牌情境中打出觸發牌的範例玩家 UUID。 */
private const val PREVIEW_TRIGGER_PLAYER_ID: String = "00000000-0000-0000-0000-000000000000"

/** 鳴牌情境中打出觸發牌的範例玩家名稱。 */
private const val PREVIEW_TRIGGER_PLAYER_NAME: String = "Alex"

/**
 * HUD 預覽框在目前畫面尺寸下的實際像素尺寸。
 *
 * @property width 寬度。
 * @property height 高度。
 */
internal data class MahjongHudPreviewSize(
    val width: Int,
    val height: Int,
)

/**
 * HUD 位置編輯器的全部可測試狀態與狀態轉換，與 `Screen` 的繪製及原版 widget 完全分離——編輯器本身
 * 只負責把滑鼠事件轉成這裡的呼叫，再依回傳的新狀態重繪。
 *
 * 所有轉換都回傳新的實例而不就地修改，確保「拖曳 → 放開 → 復原」這類序列可以直接以值比較驗證。
 *
 * @property baseline 最近一次成功套用的配置。
 * @property draft 目前編輯中的配置草稿。
 * @property selectedElement 目前取得完整預覽與拖曳焦點的 HUD。
 * @property scenario 操作面板目前使用的尺寸預覽情境。
 * @property otherHudVisibility 所有未選取 HUD 共用的預覽方式。
 * @property measuredSizes 各 HUD 以範例內容在目前畫面上量到的實際尺寸。量測需要文字寬高，由編輯器畫面在每次
 * 繪製時寫入，尚未量測的 HUD 退回內建預設尺寸。
 * @property mouseModeBounds 滑鼠模式各個 HUD 在示範牌桌上的範圍，會避開手牌與彼此。還沒計算時依設定的比例放置。
 * @property mouseModeButtons 滑鼠模式全部操作按鈕合起來的範圍，按鈕多時比放置的範圍寬。還沒計算時為 null。
 * @property controlsManuallyHidden 玩家是否手動隱藏所有編輯器控制項。
 * @property dragging 目前被拖曳的 HUD 區塊。`null` 代表沒有拖曳進行中。
 * @property dragOffsetX 拖曳起點相對 HUD 左上角的 X。
 * @property dragOffsetY 拖曳起點相對 HUD 左上角的 Y。
 */
internal data class MahjongHudLayoutEditorModel(
    val baseline: MahjongHudLayoutConfig,
    val draft: MahjongHudLayoutConfig = baseline,
    val selectedElement: HudElement = HudElement.DECISION,
    val scenario: HudPreviewScenario = HudPreviewScenario.CALL,
    val otherHudVisibility: HudPreviewVisibility = HudPreviewVisibility.HIDDEN,
    val measuredSizes: Map<HudElement, MahjongHudPreviewSize> = emptyMap(),
    val mouseModeBounds: Map<HudElement, MahjongHudBounds> = emptyMap(),
    val mouseModeButtons: MahjongHudBounds? = null,
    val controlsManuallyHidden: Boolean = false,
    val dragging: HudElement? = null,
    val dragOffsetX: Double = 0.0,
    val dragOffsetY: Double = 0.0,
) {
    /** 草稿與最近一次套用的配置是否不同，決定套用與復原按鈕是否可用。 */
    val hasUnsavedChanges: Boolean
        get() = draft != baseline

    /** 目前編輯的頁面。 */
    val page: HudLayoutPage
        get() = selectedElement.page

    /** 目前頁面的草稿是否仍是預設配置，決定重設按鈕是否可用。 */
    val isDefault: Boolean
        get() = draft == reset().draft

    /** 只有未手動隱藏且未拖曳時顯示編輯器控制項。 */
    val controlsVisible: Boolean
        get() = !controlsManuallyHidden && dragging == null

    /**
     * 依畫面大小限制單一預覽框尺寸，確保極小解析度下仍留有可見邊界。
     *
     * @param element 要量測的 HUD 區塊。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 以像素表示且至少為 1×1 的預覽尺寸。
     */
    fun previewSize(
        element: HudElement,
        screenWidth: Int,
        screenHeight: Int,
    ): MahjongHudPreviewSize {
        val (preferredWidth, preferredHeight) = measuredSizes[element]?.let { it.width to it.height } ?: when (element) {
            HudElement.DECISION -> scenario.layout(screenWidth, screenHeight).let { it.panelWidth to it.groupHeight }
            HudElement.COMPACT -> COMPACT_PREVIEW_WIDTH to COMPACT_PREVIEW_HEIGHT
            HudElement.ANALYSIS -> ANALYSIS_PREVIEW_WIDTH to ANALYSIS_PREVIEW_HEIGHT
            HudElement.AUTOMATIC_CONTROL -> AUTOMATIC_CONTROL_PREVIEW_WIDTH to AUTOMATIC_CONTROL_PREVIEW_HEIGHT
            else -> MOUSE_MODE_PREVIEW_WIDTH to MOUSE_MODE_PREVIEW_HEIGHT
        }
        return MahjongHudPreviewSize(
            width = minOf(preferredWidth, screenWidth - PREVIEW_SCREEN_MARGIN).coerceAtLeast(1),
            height = minOf(preferredHeight, screenHeight - PREVIEW_SCREEN_MARGIN).coerceAtLeast(1),
        )
    }

    /**
     * 取得一個預覽框目前的完整 bounds。不可調整水平位置的區塊固定水平置中。
     *
     * @param element 要取得範圍的 HUD 區塊。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 預覽框的畫面座標範圍。
     */
    fun bounds(
        element: HudElement,
        screenWidth: Int,
        screenHeight: Int,
    ): MahjongHudBounds {
        mouseModeBounds[element]?.let { return it }
        val size = previewSize(
            element = element,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
        )
        val left = if (element.adjustsHorizontally) {
            hudCoordinate(
                ratio = horizontalRatio(element),
                screenSize = screenWidth,
                elementSize = size.width,
            )
        } else {
            (screenWidth - size.width) / 2
        }
        return MahjongHudBounds(
            left = left,
            top = hudCoordinate(
                ratio = verticalRatio(element),
                screenSize = screenHeight,
                elementSize = size.height,
            ),
            width = size.width,
            height = size.height,
        )
    }

    /**
     * 一個 HUD 區塊看得到、可以拖曳的範圍。除了按鈕很多時的滑鼠模式操作按鈕，都與 [bounds] 相同。
     *
     * @param element 要取得範圍的 HUD 區塊。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 看得到的畫面座標範圍。
     */
    fun visibleBounds(element: HudElement, screenWidth: Int, screenHeight: Int): MahjongHudBounds = mouseModeButtons?.takeIf { element == HudElement.MOUSE_ACTIONS }
        ?: bounds(element, screenWidth, screenHeight)

    /**
     * 找出畫面座標命中的 HUD 區塊。
     *
     * - 平常的頁面以目前選取的區塊優先，其他區塊只在未被隱藏時可命中。
     * - 滑鼠模式的頁面全部區塊都可命中，重疊時選較小的。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 命中的區塊。沒有命中任何區塊時為 `null`。
     */
    fun hitTest(
        mouseX: Double,
        mouseY: Double,
        screenWidth: Int,
        screenHeight: Int,
    ): HudElement? {
        if (page == HudLayoutPage.MOUSE_MODE) {
            return page.elements.associateWith { visibleBounds(it, screenWidth, screenHeight) }
                .filterValues { it.contains(mouseX, mouseY) }
                .minByOrNull { (_, area) -> area.width * area.height }
                ?.key
        }
        val candidates = buildList {
            add(selectedElement)
            if (otherHudVisibility != HudPreviewVisibility.HIDDEN) {
                page.elements.filterTo(this) { it != selectedElement }
            }
        }
        return candidates.firstOrNull {
            bounds(
                element = it,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
            ).contains(mouseX, mouseY)
        }
    }

    /**
     * 開始拖曳指定區塊，並記錄游標相對該區塊左上角的位移，使拖曳不會瞬間跳動。
     *
     * @param element 要拖曳的區塊。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 開始拖曳後的新模型狀態。
     */
    fun beginDrag(
        element: HudElement,
        mouseX: Double,
        mouseY: Double,
        screenWidth: Int,
        screenHeight: Int,
    ): MahjongHudLayoutEditorModel {
        val bounds = bounds(
            element = element,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
        )
        return copy(
            selectedElement = element,
            dragging = element,
            dragOffsetX = mouseX - bounds.left,
            dragOffsetY = mouseY - bounds.top,
        )
    }

    /**
     * 依目前游標位置更新草稿。只寫入該區塊允許調整的軸，且比例本身即受
     * [draggedHudRatio] 限制，因此 bounds 永遠不會超出畫面。沒有拖曳進行中時原樣回傳。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 更新草稿後的新狀態。沒有拖曳時為原狀態。
     */
    fun dragTo(
        mouseX: Double,
        mouseY: Double,
        screenWidth: Int,
        screenHeight: Int,
    ): MahjongHudLayoutEditorModel {
        val element = dragging ?: return this
        val size = bounds(
            element = element,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
        )
        val (previousX, previousY) = element.mouseModeElement?.let(draft.mouseMode::positionOf) ?: (0.0 to 0.0)
        val horizontal = draggedHudRatio(
            coordinate = (mouseX - dragOffsetX).roundToInt(),
            screenSize = screenWidth,
            elementSize = size.width,
            previous = previousX,
        )
        val vertical = draggedHudRatio(
            coordinate = (mouseY - dragOffsetY).roundToInt(),
            screenSize = screenHeight,
            elementSize = size.height,
            previous = previousY,
        )
        val updated = when (element) {
            HudElement.DECISION -> draft.copy(decisionPanelY = vertical)
            HudElement.COMPACT -> draft.copy(compactPromptX = horizontal, compactPromptY = vertical)
            HudElement.ANALYSIS -> draft.copy(discardAnalysisY = vertical)
            HudElement.AUTOMATIC_CONTROL -> draft.copy(
                automaticControlStatusX = horizontal,
                automaticControlStatusY = vertical,
            )
            else -> element.mouseModeElement?.let { draft.copy(mouseMode = draft.mouseMode.withPosition(it, x = horizontal, y = vertical)) } ?: draft
        }
        return copy(draft = updated)
    }

    /** 結束拖曳，恢復控制項顯示。 */
    fun endDrag(): MahjongHudLayoutEditorModel = copy(dragging = null)

    /** 將目前頁面重設為預設配置，另一頁不變。 */
    fun reset(): MahjongHudLayoutEditorModel = copy(
        draft = when (page) {
            HudLayoutPage.STANDARD -> MahjongHudLayoutConfig(mouseMode = draft.mouseMode)
            HudLayoutPage.MOUSE_MODE -> draft.copy(mouseMode = MouseModeHudLayoutConfig())
        },
    )

    /**
     * 換到另一頁，選取該頁的第一個 HUD 區塊。
     *
     * @param page 要編輯的頁面。
     * @return 更新選取狀態後的新模型。頁面相同時不變。
     */
    fun selectPage(page: HudLayoutPage): MahjongHudLayoutEditorModel = if (page == this.page) this else copy(selectedElement = page.elements.first())

    /** 將草稿還原為最近一次成功套用的配置。 */
    fun undo(): MahjongHudLayoutEditorModel = copy(draft = baseline)

    /** 記錄草稿已成功保存，成為新的比較基準。 */
    fun markApplied(): MahjongHudLayoutEditorModel = copy(baseline = draft)

    /**
     * 選取要編輯的 HUD 區塊。
     *
     * @param element 要選取的 HUD 區塊。
     * @return 更新選取狀態後的新模型。
     */
    fun selectElement(element: HudElement): MahjongHudLayoutEditorModel = copy(selectedElement = element)

    /**
     * 切換操作面板的預覽情境。舊情境量到的操作面板尺寸隨之失效，等待重新量測。
     *
     * @param scenario 要顯示的預覽情境。
     * @return 更新情境及量測快取後的新模型。
     */
    fun selectScenario(scenario: HudPreviewScenario): MahjongHudLayoutEditorModel = copy(
        scenario = scenario,
        measuredSizes = measuredSizes - HudElement.DECISION,
    )

    /**
     * 記錄 [element] 以範例內容量到的實際尺寸，讓預覽框與實際 HUD 一樣大。
     *
     * @param element 已量測的 HUD 區塊。
     * @param size 該區塊目前的像素尺寸。
     * @return 更新量測尺寸後的新模型。
     */
    fun withMeasuredSize(element: HudElement, size: MahjongHudPreviewSize): MahjongHudLayoutEditorModel = copy(measuredSizes = measuredSizes + (element to size))

    /**
     * 記錄滑鼠模式各個 HUD 在示範牌桌上的範圍。
     *
     * @param bounds 各個 HUD 放置的範圍。
     * @param buttons 全部操作按鈕合起來的範圍。
     * @return 更新範圍後的新模型。
     */
    fun withMouseModeBounds(bounds: Map<HudElement, MahjongHudBounds>, buttons: MahjongHudBounds): MahjongHudLayoutEditorModel = copy(mouseModeBounds = bounds, mouseModeButtons = buttons)

    /**
     * 切換未選取 HUD 的預覽方式。
     *
     * @param visibility 未選取 HUD 的顯示方式。
     * @return 更新可見性後的新模型。
     */
    fun selectVisibility(visibility: HudPreviewVisibility): MahjongHudLayoutEditorModel = copy(otherHudVisibility = visibility)

    /**
     * 設定控制項是否被玩家手動隱藏。
     *
     * @param hidden 是否隱藏編輯器控制項。
     * @return 更新控制項可見性狀態後的新模型。
     */
    fun withControlsHidden(hidden: Boolean): MahjongHudLayoutEditorModel = copy(controlsManuallyHidden = hidden)

    /**
     * 取得指定區塊目前的水平位置比例。
     *
     * @param element 要查詢的 HUD 區塊。
     * @return 位置比例。不可水平調整的區塊為置中比例。
     */
    fun horizontalRatio(element: HudElement): Double = when (element) {
        HudElement.COMPACT -> draft.compactPromptX
        HudElement.AUTOMATIC_CONTROL -> draft.automaticControlStatusX
        else -> element.mouseModeElement?.let { draft.mouseMode.positionOf(it).first } ?: CENTER_RATIO
    }

    /**
     * 取得指定區塊目前的垂直位置比例。
     *
     * @param element 要查詢的 HUD 區塊。
     * @return 位置比例。
     */
    fun verticalRatio(element: HudElement): Double = when (element) {
        HudElement.DECISION -> draft.decisionPanelY
        HudElement.COMPACT -> draft.compactPromptY
        HudElement.ANALYSIS -> draft.discardAnalysisY
        HudElement.AUTOMATIC_CONTROL -> draft.automaticControlStatusY
        else -> element.mouseModeElement?.let { draft.mouseMode.positionOf(it).second } ?: CENTER_RATIO
    }

    /** 編輯器的吸附與預覽尺寸常數。 */
    internal companion object {
        /** 畫面中線比例。 */
        internal const val CENTER_RATIO = 0.5

        /** 預覽框與畫面邊界之間至少保留的總留白。 */
        internal const val PREVIEW_SCREEN_MARGIN = 16

        /** 一般倒數與等待提醒的預覽寬度。 */
        internal const val COMPACT_PREVIEW_WIDTH = 190

        /** 一般倒數與等待提醒的預覽高度。 */
        internal const val COMPACT_PREVIEW_HEIGHT = 46

        /** 手牌分析的預覽寬度。 */
        internal const val ANALYSIS_PREVIEW_WIDTH = 220

        /** 手牌分析的預覽高度。 */
        internal const val ANALYSIS_PREVIEW_HEIGHT = 72

        /** 尚未量測到文字寬高時，自動操作狀態的預覽寬度。 */
        internal const val AUTOMATIC_CONTROL_PREVIEW_WIDTH = 96

        /** 尚未量測到文字寬高時，自動操作狀態的預覽高度。 */
        internal const val AUTOMATIC_CONTROL_PREVIEW_HEIGHT = 44

        /** 尚未量測到內容時，滑鼠模式 HUD 的預覽寬度。 */
        internal const val MOUSE_MODE_PREVIEW_WIDTH = 96

        /** 尚未量測到內容時，滑鼠模式 HUD 的預覽高度。 */
        internal const val MOUSE_MODE_PREVIEW_HEIGHT = 32
    }
}
