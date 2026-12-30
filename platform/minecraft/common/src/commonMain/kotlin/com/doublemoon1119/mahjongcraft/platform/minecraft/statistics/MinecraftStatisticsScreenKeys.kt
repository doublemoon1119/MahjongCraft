package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

/** 對局數據畫面的翻譯鍵。 */
object MinecraftStatisticsScreenKeys {
    /** 開啟畫面的按鍵名稱。 */
    const val OPEN_KEY = "key.mahjongcraft.open_statistics"

    /** 對局數據畫面標題。 */
    const val TITLE = "mahjongcraft.statistics_screen.title"

    /** 規則選擇器的標籤。 */
    const val RULE = "mahjongcraft.statistics_screen.rule"

    /** 規則選擇器的說明。 */
    const val RULE_TOOLTIP = "mahjongcraft.statistics_screen.rule.tooltip"

    /** 對局範圍按鈕的標籤。 */
    const val PERIOD = "mahjongcraft.statistics_screen.period"

    /** 對局範圍：全部。 */
    const val PERIOD_ALL = "mahjongcraft.statistics_screen.period.all"

    /** 對局範圍：最近幾場。參數為場數。 */
    const val PERIOD_RECENT = "mahjongcraft.statistics_screen.period.recent"

    /** 對局範圍按鈕的說明。 */
    const val PERIOD_TOOLTIP = "mahjongcraft.statistics_screen.period.tooltip"

    /** 對手篩選按鈕的標籤。 */
    const val HUMANS = "mahjongcraft.statistics_screen.humans"

    /** 對手篩選：全部。 */
    const val HUMANS_ALL = "mahjongcraft.statistics_screen.humans.all"

    /** 對手篩選：至少兩位真人玩家。 */
    const val HUMANS_WITH_OTHERS = "mahjongcraft.statistics_screen.humans.with_other_players"

    /** 對手篩選：沒有 AI。 */
    const val HUMANS_ONLY = "mahjongcraft.statistics_screen.humans.humans_only"

    /** 對手篩選按鈕的說明。 */
    const val HUMANS_TOOLTIP = "mahjongcraft.statistics_screen.humans.tooltip"

    /** 還沒有打完過任何對局。 */
    const val EMPTY = "mahjongcraft.statistics_screen.empty"

    /** 沒有符合條件的對局。 */
    const val EMPTY_FILTERED = "mahjongcraft.statistics_screen.empty.filtered"

    /** 正在由牌譜補算。 */
    const val IMPORTING = "mahjongcraft.statistics_screen.importing"

    /** 伺服器無法使用對局數據資料。 */
    const val UNAVAILABLE = "mahjongcraft.statistics_screen.unavailable"

    /** 項目「鳴牌率」的名稱。 */
    const val CALL_RATE = "mahjongcraft.statistics_screen.call_rate"

    /** 項目「鳴牌率」的說明。 */
    const val CALL_RATE_TOOLTIP = "mahjongcraft.statistics_screen.call_rate.tooltip"

    /** 項目「平均和牌巡數」的名稱。 */
    const val WIN_TURN = "mahjongcraft.statistics_screen.win_turn"

    /** 項目「平均和牌巡數」的說明。 */
    const val WIN_TURN_TOOLTIP = "mahjongcraft.statistics_screen.win_turn.tooltip"

    /** 平均順位。 */
    const val AVERAGE_RANK = "mahjongcraft.statistics_screen.average_rank"

    /** 平均順位的說明。 */
    const val AVERAGE_RANK_TOOLTIP = "mahjongcraft.statistics_screen.average_rank.tooltip"

    /** 和牌率。 */
    const val WIN_RATE = "mahjongcraft.statistics_screen.win_rate"

    /** 和牌率的說明。 */
    const val WIN_RATE_TOOLTIP = "mahjongcraft.statistics_screen.win_rate.tooltip"

    /** 放銃率。 */
    const val DEAL_IN_RATE = "mahjongcraft.statistics_screen.deal_in_rate"

    /** 放銃率的說明。 */
    const val DEAL_IN_RATE_TOOLTIP = "mahjongcraft.statistics_screen.deal_in_rate.tooltip"

    /** 名次比例段落標題。 */
    const val RANKS = "mahjongcraft.statistics_screen.ranks"

    /** 名次。參數為名次。 */
    const val RANK = "mahjongcraft.statistics_screen.rank"

    /** 拿到這個名次的對局數。參數為場數。 */
    const val RANK_MATCHES = "mahjongcraft.statistics_screen.rank.matches"

    /** 最近名次段落標題。參數為場數。 */
    const val RECENT_RANKS = "mahjongcraft.statistics_screen.recent_ranks"

    /** 最近名次圖左側較早的一端。 */
    const val RECENT_RANKS_OLDER = "mahjongcraft.statistics_screen.recent_ranks.older"

    /** 最近名次圖右側最近的一端。 */
    const val RECENT_RANKS_NEWER = "mahjongcraft.statistics_screen.recent_ranks.newer"

    /** 對局數與局數。參數為兩者的數字。 */
    const val TOTALS = "mahjongcraft.statistics_screen.totals"

    /** 詳細資訊段落標題。 */
    const val DETAILS = "mahjongcraft.statistics_screen.details"

    /** 近期最大和牌卡片的標題。 */
    const val RECENT_WIN = "mahjongcraft.statistics_screen.recent_win"

    /** 近期最大和牌的說明，參數為場數。 */
    const val RECENT_WIN_TOOLTIP = "mahjongcraft.statistics_screen.recent_win.tooltip"

    /** 最近幾場沒有和牌，參數為場數。 */
    const val RECENT_WIN_NONE = "mahjongcraft.statistics_screen.recent_win.none"

    /** 和牌的得分。 */
    const val RECENT_WIN_POINTS = "mahjongcraft.statistics_screen.recent_win.points"

    /** 沒有登記標題的規則使用的和牌條目達成次數標題。 */
    const val PATTERNS = "mahjongcraft.statistics_screen.patterns"

    /** 和牌條目達成次數的說明。 */
    const val PATTERNS_TOOLTIP = "mahjongcraft.statistics_screen.patterns.tooltip"

    /** 一個和牌條目的次數。 */
    const val PATTERNS_COUNT = "mahjongcraft.statistics_screen.patterns.count"

    /** 還沒有達成過任何和牌條目。 */
    const val PATTERNS_NONE = "mahjongcraft.statistics_screen.patterns.none"

    /** 自摸率。 */
    const val SELF_DRAW_RATE = "mahjongcraft.statistics_screen.self_draw_rate"

    /** 自摸率的說明。 */
    const val SELF_DRAW_RATE_TOOLTIP = "mahjongcraft.statistics_screen.self_draw_rate.tooltip"

    /** 分享按鈕。 */
    const val SHARE = "mahjongcraft.statistics_screen.share"

    /** 還不能再分享時的按鈕，參數為剩餘秒數。 */
    const val SHARE_COOLDOWN = "mahjongcraft.statistics_screen.share.cooldown"

    /** 已公開玩家的分享說明。 */
    const val SHARE_TOOLTIP = "mahjongcraft.statistics_screen.share.tooltip"

    /** 未公開玩家的分享說明，參數為有效分鐘數。 */
    const val SHARE_PRIVATE_TOOLTIP = "mahjongcraft.statistics_screen.share.private_tooltip"

    /** 分享中的說明，參數為剩餘分鐘數。 */
    const val SHARE_ACTIVE_TOOLTIP = "mahjongcraft.statistics_screen.share.active_tooltip"

    /** 還不能再分享的說明，參數為剩餘秒數。 */
    const val SHARE_COOLDOWN_TOOLTIP = "mahjongcraft.statistics_screen.share.cooldown_tooltip"

    /** 伺服器沒有開放分享的說明。 */
    const val SHARE_DISABLED_TOOLTIP = "mahjongcraft.statistics_screen.share.disabled_tooltip"

    /** 停止分享按鈕。 */
    const val STOP_SHARING = "mahjongcraft.statistics_screen.stop_sharing"

    /** 停止分享的說明。 */
    const val STOP_SHARING_TOOLTIP = "mahjongcraft.statistics_screen.stop_sharing.tooltip"

    /** 公開範圍的標籤。 */
    const val VISIBILITY = "mahjongcraft.statistics_screen.visibility"

    /** 只有自己能查看。 */
    const val VISIBILITY_ONLY_SELF = "mahjongcraft.statistics_screen.visibility.only_self"

    /** 所有玩家都能查看。 */
    const val VISIBILITY_PUBLIC = "mahjongcraft.statistics_screen.visibility.public"

    /** 公開範圍的說明。 */
    const val VISIBILITY_TOOLTIP = "mahjongcraft.statistics_screen.visibility.tooltip"

    /** 開啟玩家清單的按鈕。 */
    const val BROWSE = "mahjongcraft.statistics_screen.browse"

    /** 正在查看別人分享的對局數據。 */
    const val VIEWING_SHARED = "mahjongcraft.statistics_screen.viewing_shared"

    /** 以管理員身分查看未公開的對局數據。 */
    const val VIEWING_ADMIN = "mahjongcraft.statistics_screen.viewing_admin"

    /** 分享已經失效。 */
    const val SHARE_EXPIRED = "mahjongcraft.statistics_screen.share_expired"

    /** 玩家沒有公開對局數據。 */
    const val NOT_PUBLIC = "mahjongcraft.statistics_screen.not_public"

    /** 查詢失敗：沒有權限查看。 */
    const val FAILURE_ACCESS_DENIED = "mahjongcraft.statistics_screen.failure.access_denied"

    /** 查詢失敗：伺服器同時處理的查詢已達上限。 */
    const val FAILURE_BUSY = "mahjongcraft.statistics_screen.failure.busy"

    /** 查詢失敗：連線或世界已變更。 */
    const val FAILURE_DISCONNECTED = "mahjongcraft.statistics_screen.failure.disconnected"

    /** 查詢失敗：伺服器關閉了查閱。 */
    const val FAILURE_QUERY_DISABLED = "mahjongcraft.statistics_screen.failure.query_disabled"

    /** 伺服器沒有記錄新的對局。 */
    const val RECORDING_OFF = "mahjongcraft.statistics_screen.recording_off"

    /** 取得徽章的日期。 */
    const val BADGE_EARNED = "mahjongcraft.statistics_screen.badge.earned"

    /** 點擊後釘選徽章。 */
    const val BADGE_PIN = "mahjongcraft.statistics_screen.badge.pin"

    /** 點擊後取消釘選徽章。 */
    const val BADGE_UNPIN = "mahjongcraft.statistics_screen.badge.unpin"

    /** 還有多少個沒有顯示的徽章。 */
    const val BADGES_MORE = "mahjongcraft.statistics_screen.badges.more"

    /** 點擊後顯示全部徽章。 */
    const val BADGES_EXPAND = "mahjongcraft.statistics_screen.badges.expand"

    /** 點擊後收合徽章。 */
    const val BADGES_COLLAPSE = "mahjongcraft.statistics_screen.badges.collapse"

    /** 玩家清單的標題。 */
    const val SEARCH_TITLE = "mahjongcraft.statistics_screen.search.title"

    /** 玩家清單搜尋欄的提示。 */
    const val SEARCH_HINT = "mahjongcraft.statistics_screen.search.hint"

    /** 查看一位玩家的按鈕。 */
    const val SEARCH_VIEW = "mahjongcraft.statistics_screen.search.view"

    /** 玩家沒有公開。 */
    const val SEARCH_PRIVATE = "mahjongcraft.statistics_screen.search.private"

    /** 玩家還沒有對局數據。 */
    const val SEARCH_NO_DATA = "mahjongcraft.statistics_screen.search.no_data"

    /** 沒有其他線上玩家。 */
    const val SEARCH_EMPTY = "mahjongcraft.statistics_screen.search.empty"

    /** 沒有符合搜尋的玩家。 */
    const val SEARCH_NO_RESULTS = "mahjongcraft.statistics_screen.search.no_results"
}
