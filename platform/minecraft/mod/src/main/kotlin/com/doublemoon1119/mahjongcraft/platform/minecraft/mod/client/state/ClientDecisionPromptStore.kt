package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import kotlin.uuid.Uuid

/** 保存目前只對本機玩家公開的權威操作 prompt。 */
class ClientDecisionPromptStore {
    /** Prompt 所屬遊戲。 */
    var gameId: Uuid? = null
        private set

    /** 最後同步且仍有效的 prompt。 */
    var prompt: PlayerDecisionPromptDto? = null
        private set

    /** 每收到一次權威 prompt 更新就遞增的序號，包含內容沒有改變的重送。清除時不歸零。 */
    var updateSequence: Long = 0L
        private set

    /** 已由玩家明確點擊某個帶有選牌需求的動作、正等待點擊實體牌的 decision key。 */
    private var tileSelectionDecisionKey: String? = null

    /** [tileSelectionDecisionKey] 對應的動作 token。 */
    private var tileSelectionActionToken: String? = null

    /** 進行中的選牌目前還能點選的牌，供實體牌 renderer 把其他手牌調暗。沒有進行中的選牌時為 null。 */
    var selectableTileIds: Set<String>? = null
        private set

    /** 目前 prompt 依規則不能打出的手牌，供實體牌 renderer 調暗。沒有限制時為空。 */
    var undiscardableTileIds: Set<String> = emptySet()
        private set

    /** 套用指定遊戲的 prompt。null 表示該決策只有精簡倒數。 */
    fun apply(gameId: Uuid, prompt: PlayerDecisionPromptDto?) {
        if (this.prompt?.decisionKey != prompt?.decisionKey) endTileSelection()
        this.gameId = gameId
        this.prompt = prompt
        undiscardableTileIds = prompt?.undiscardableTileIds?.toSet().orEmpty()
        updateSequence += 1L
    }

    /** 玩家明確點擊帶有選牌需求的動作卡片後，啟用該動作合法候選牌高亮。 */
    fun beginTileSelection(decisionKey: String, actionToken: String) {
        if (prompt?.decisionKey == decisionKey) {
            tileSelectionDecisionKey = decisionKey
            tileSelectionActionToken = actionToken
        }
    }

    /** 選牌完成或情境失效後清除選取狀態。 */
    fun endTileSelection() {
        tileSelectionDecisionKey = null
        tileSelectionActionToken = null
        selectableTileIds = null
    }

    /** 目前是否正在為某個動作選取實體牌。 */
    fun isTileSelectionActive(): Boolean = prompt?.decisionKey == tileSelectionDecisionKey

    /**
     * 發布進行中的選牌目前還能點選的牌。
     *
     * @param tileIds 可點選的牌張 ID。沒有進行中的選牌時為 null。
     */
    fun publishSelectableTileIds(tileIds: Set<String>?) {
        selectableTileIds = tileIds
    }

    /** 只清除指定遊戲，避免較舊停止封包清掉另一場狀態。 */
    fun stop(gameId: Uuid) {
        if (this.gameId == gameId) clear()
    }

    /** 清除離線或失去決策權後不再有效的資料。 */
    fun clear() {
        gameId = null
        prompt = null
        undiscardableTileIds = emptySet()
        endTileSelection()
    }
}
