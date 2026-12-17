package com.doublemoon1119.mahjongcraft.platform.minecraft.api.hud.v0

/**
 * HUD 位置編輯器中，操作面板可切換的一個預覽情境。
 *
 * 編輯器以情境的範例內容畫出真實的操作面板，讓玩家看到這條規則最常出現或最長的按鈕列，例如日麻的立直宣告。
 * 範例不必是真正合法的牌局。
 *
 * @property id 情境識別碼，格式為 `namespace:path`。
 * @property translationKey 情境名稱的翻譯鍵，顯示在編輯器的情境切換按鈕上。
 * @property ruleModuleId 決定動作用語的規則。null 時使用中立用語。
 * @property triggerTileAssetKey 觸發這次決策的牌面素材鍵。
 * @property triggerFromLeftPlayer 觸發牌是否由左手邊的玩家打出。`false` 代表自己摸到這張牌。
 * @property actions 面板上的動作卡，不含跳過。顯示順序與對局中相同，依規則為各動作登記的用語排序，不依這份清單的順序。
 * @property declarationTileChoiceActionId 卡片上的牌是「宣告後可打出的牌」的動作，例如日麻的立直。設定時，
 * 「如何開始」說明宣告選牌時，可以用這個情境的這張卡當範例。[actions] 中必須正好有一張這個動作的卡，而且卡上至少有一張牌。
 */
data class HudPreviewScenarioDefinition(
    val id: String,
    val translationKey: String,
    val ruleModuleId: String?,
    val triggerTileAssetKey: String,
    val triggerFromLeftPlayer: Boolean,
    val actions: List<HudPreviewAction>,
    val declarationTileChoiceActionId: String? = null,
) {
    init {
        require(translationKey.isNotBlank()) { "Scenario translation key must not be blank: $id" }
        require(triggerTileAssetKey.isNotBlank()) { "Scenario trigger tile must not be blank: $id" }
        require(actions.isNotEmpty()) { "Scenario must have at least one action: $id" }
        if (declarationTileChoiceActionId != null) {
            val cards = actions.filter { it.actionId == declarationTileChoiceActionId }
            require(cards.size == 1) { "Scenario $id must have exactly one $declarationTileChoiceActionId card, found ${cards.size}" }
            require(cards.single().previewTileAssetKeys.isNotEmpty()) {
                "The $declarationTileChoiceActionId card of $id must show the tiles that can be discarded"
            }
        }
    }
}
