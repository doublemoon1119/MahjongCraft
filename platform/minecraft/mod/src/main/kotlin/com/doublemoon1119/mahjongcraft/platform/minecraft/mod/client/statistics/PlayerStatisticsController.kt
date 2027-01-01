package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgesPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * 對局數據畫面的條件與查詢。查詢途中改變條件時，等這次查詢結束後以最新的條件再查詢，只顯示最後的結果。
 * 查詢失敗時保留上一次的內容，條件也回到這份內容的條件。不能再查看其他玩家時不再查詢。
 *
 * 改變釘選的徽章時立刻顯示，再送到伺服器保存。途中又改變時只送最新的內容，保存失敗時回到伺服器上的內容。
 *
 * @property query 送出查詢的邊界。
 * @property scope 所屬瀏覽的主執行緒作用域。
 * @property playerId 查看的其他玩家。查看自己時為 null。
 * @param conditions 一開始的條件。
 */
internal class PlayerStatisticsController(
    private val query: ClientPlayerStatisticsQuery,
    private val scope: CoroutineScope,
    val playerId: Uuid? = null,
    conditions: PlayerStatisticsConditions = PlayerStatisticsConditions(),
) {
    /** 目前的內容。 */
    var state = PlayerStatisticsState(conditions = conditions)
        private set

    /** 目前內容的條件。還沒有內容時為 null。 */
    private var loadedConditions: PlayerStatisticsConditions? = null

    /** 目前的內容是否屬於上一次的條件，正在等新條件的結果。 */
    val showsPreviousConditions: Boolean
        get() = state.status == HistoryBrowseStatus.Loading && loadedConditions?.let { it != state.conditions } == true

    /** 進行中的查詢。 */
    private var loading: Job? = null

    /** 伺服器保存的釘選內容。 */
    private var savedPinnedBadgeIds: List<String> = emptyList()

    /** 進行中的保存釘選。 */
    private var pinning: Job? = null

    /**
     * 改變條件並重新查詢。條件沒有改變時不做事。
     *
     * @param conditions 新的條件。
     */
    fun select(conditions: PlayerStatisticsConditions) {
        if (state.accessLost || conditions == state.conditions) return
        state = state.copy(conditions = conditions)
        refresh()
    }

    /** 以目前的條件重新查詢。 */
    fun refresh() {
        if (state.accessLost) return
        state = state.copy(status = HistoryBrowseStatus.Loading)
        if (loading?.isActive == true) return
        loading = scope.launch {
            var answer = query.query(playerId) { state.conditions }
            while (answer.first != state.conditions && !answer.second.endsQuerying) answer = query.query(playerId) { state.conditions }
            state = when (val result = answer.second) {
                is PlayerStatisticsResult.Failed -> state.copy(
                    conditions = loadedConditions ?: state.conditions,
                    status = HistoryBrowseStatus.Failed(result.reason),
                    accessLost = playerId != null && result.reason == HistoryBrowseFailure.ACCESS_DENIED,
                )
                is PlayerStatisticsResult.Loaded -> loaded(result.response)
            }
        }
    }

    /**
     * 成功取得後的內容。
     *
     * @param payload 回覆與徽章。
     * @return 新的內容。
     */
    private fun loaded(payload: PlayerStatisticsPayload): PlayerStatisticsState {
        val response = payload.response
        savedPinnedBadgeIds = payload.badges?.pinnedIds.orEmpty()
        return state.copy(
            // 沒有指定規則時改為伺服器選的規則，之後改變其他條件仍查詢同一個規則。
            conditions = state.conditions.copy(ruleModuleId = response.ruleModuleId ?: state.conditions.ruleModuleId),
            status = HistoryBrowseStatus.Ready,
            response = response,
            sharing = response.sharing?.let { PlayerStatisticsSharing.of(it, query.now()) },
            earnedBadges = payload.badges?.earned.orEmpty(),
            // 還沒保存的改變比這份回覆新。
            pinnedBadgeIds = if (pinning?.isActive == true) state.pinnedBadgeIds else savedPinnedBadgeIds,
        ).also { loadedConditions = it.conditions }
    }

    /**
     * 釘選自己的徽章，排在已經釘選的之後；已經釘選時取消。達到上限時不再增加。
     *
     * @param badgeId 進度的識別碼。
     */
    fun toggleBadgePin(badgeId: String) {
        if (!state.canPinBadges) return
        val pinned = if (badgeId in state.pinnedBadgeIds) state.pinnedBadgeIds - badgeId else state.pinnedBadgeIds + badgeId
        if (pinned.size > StatisticsBadgesPayload.MAX_PINNED) return
        state = state.copy(pinnedBadgeIds = pinned)
        if (pinning?.isActive == true) return
        pinning = scope.launch {
            while (state.pinnedBadgeIds != savedPinnedBadgeIds) {
                when (val result = query.pinBadges { state.pinnedBadgeIds }.second) {
                    is PlayerStatisticsResult.Failed -> state = state.copy(pinnedBadgeIds = savedPinnedBadgeIds, status = HistoryBrowseStatus.Failed(result.reason))
                    is PlayerStatisticsResult.Loaded -> savedPinnedBadgeIds = result.response
                }
            }
        }
    }

    /** 最近一次公開範圍或分享動作失敗的狀態。取得對局數據失敗的狀態不記在這裡。 */
    private var sharingFailure: HistoryBrowseStatus.Failed? = null

    /**
     * 改變自己的公開範圍，或分享、停止分享目前的條件。上一個動作還沒有結果時不做事。
     *
     * @param action 要做的動作。
     */
    fun changeSharing(action: StatisticsSharingActionDto) {
        if (state.isChangingSharing) return
        state = state.copy(isChangingSharing = true)
        scope.launch {
            val result = query.changeSharing(action, state.conditions)
            state = when (result) {
                is PlayerStatisticsResult.Failed -> {
                    val failure = HistoryBrowseStatus.Failed(result.reason)
                    sharingFailure = failure
                    state.copy(isChangingSharing = false, status = failure)
                }
                is PlayerStatisticsResult.Loaded -> state.copy(
                    isChangingSharing = false,
                    sharing = PlayerStatisticsSharing.of(result.response, query.now()),
                    // 只清除上一個公開範圍或分享動作的失敗，取得對局數據的失敗仍要顯示。
                    status = if (state.response != null && state.status === sharingFailure) HistoryBrowseStatus.Ready else state.status,
                )
            }
        }
    }
}
