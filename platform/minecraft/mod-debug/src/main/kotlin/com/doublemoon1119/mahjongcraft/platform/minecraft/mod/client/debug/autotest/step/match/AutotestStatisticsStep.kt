package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonHand
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonMeld
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.hasKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withSmallInterface
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInResourcePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.PlayerStatisticsQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.badgeKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.displayOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.rootAdvancementId
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import org.koin.core.context.GlobalContext
import java.nio.file.Files
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 對局數據畫面：以指令開啟，依規則與對手篩選，展開役種達成次數，並在小視窗與沒有符合的對局時截圖。取得徽章後展開與釘選，接著分享、公開，並從玩家清單與分享查看另一位玩家。
 *
 * 接著依伺服器停止記錄、關閉查閱與更換主題的狀態各截圖一次，最後檢查依對局數據判定的進度。
 *
 * 直接在伺服器的對局數據資料庫加入本機玩家的對局，數字固定，不必真的打完很多場。
 */
internal object AutotestStatisticsStep : AutotestStep {
    override val id: String = "statistics"

    /** 更換主題重新載入資源時遊戲會暫停，不能在加速中進行。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        val attached = AutotestWorldServices.runtime().services.matchStatistics.store != null
        if (!context.check("The statistics database is attached", attached)) return
        context.client.setScreen(null)
        var earned = emptyList<String>()
        try {
            store().importCompleted(matches(context.playerId()))
            screens().openFromCommand()
            if (!context.awaitMatches("The statistics list the played rules", RIICHI, matchCount = null)) return
            if (!context.show(RIICHI, StatisticsHumanFilterDto.ALL, minimum = RIICHI_RANKS.size)) return
            context.screenshot("statistics-riichi")
            context.withSmallInterface { context.screenshot("statistics-small") }
            context.showPatterns()
            if (!context.show(THREE_PLAYER_RIICHI, StatisticsHumanFilterDto.ALL, minimum = THREE_PLAYER_RANKS.size)) return
            context.screenshot("statistics-three-player")
            if (!context.show(THREE_PLAYER_RIICHI, StatisticsHumanFilterDto.HUMANS_ONLY, minimum = 0)) return
            context.screenshot("statistics-no-match")
            earned = context.earnBadges()
            context.runBadges(earned)
            context.runSharing()
            context.runServerSettings()
            context.runTheme()
            context.revokeBadges(earned)
            earned = emptyList()
            context.checkAchievements()
        } finally {
            queries().automationTreatsWorldAsShared = false
            withContext(NonCancellable) { context.revokeBadges(earned) }
            context.client.setScreen(null)
        }
    }

    /** 展開役種達成次數並捲到最下方，在一般與小視窗各截圖一次。 */
    private suspend fun AutotestContext.showPatterns() {
        val shown = screens().automationResponse()?.statistics
        if (!check("The recent wins include the largest one", shown?.recentLargestWin?.points == LARGEST_POINTS, "${shown?.recentLargestWin}")) return
        if (!check("The win patterns are counted", shown?.patternCounts?.size == LARGE_YAKU.size, "${shown?.patternCounts}")) return
        screens().automationShowPatterns()
        screenshot("statistics-patterns")
        withSmallInterface {
            screens().automationShowPatterns()
            screenshot("statistics-patterns-small")
        }
    }

    /**
     * 讓本機玩家取得日麻與不分規則的全部挑戰與目標類進度。
     *
     * @return 這次取得的進度，不含原本就有的。
     */
    private suspend fun AutotestContext.earnBadges(): List<String> = onServer { server ->
        val player = server.playerList.players.first()
        val earned = server.advancements.allAdvancements.filter { advancement ->
            displayOf(advancement)?.badgeKind != null &&
                rootAdvancementId(server, advancement)?.toString() in BADGE_ROOTS &&
                !player.advancements.getOrStartProgress(advancement).isDone
        }
        earned.forEach { advancement ->
            player.advancements.getOrStartProgress(advancement).remainingCriteria.toList().forEach { player.advancements.award(advancement, it) }
        }
        earned.map { it.id.toString() }
    }

    /**
     * 收回測試取得的進度。
     *
     * @param ids 進度的識別碼。
     */
    private suspend fun AutotestContext.revokeBadges(ids: List<String>) {
        if (ids.isEmpty()) return
        onServer { server ->
            val player = server.playerList.players.first()
            server.advancements.allAdvancements.filter { it.id.toString() in ids }.forEach { advancement ->
                player.advancements.getOrStartProgress(advancement).completedCriteria.toList().forEach { player.advancements.revoke(advancement, it) }
            }
        }
    }

    /**
     * 以滑鼠展開與釘選徽章，重新開啟後釘選仍在最前面。
     *
     * @param earned 剛才取得的進度。
     */
    private suspend fun AutotestContext.runBadges(earned: List<String>) {
        if (!reopen()) return
        val shown = screens().automationBadges().orEmpty()
        if (!check("The earned advancements are shown as badges", earned.isNotEmpty() && shown.containsAll(earned), "${earned.size} earned, ${shown.size} shown")) return
        screenshot("statistics-badges")
        screenshotBadgeTooltip("statistics-badges-more", badgeId = null)
        screenshotBadgeTooltip("statistics-badge-tooltip", badgeId = shown.first())
        val pinned = listOf(shown.last(), shown[shown.size / 2])
        if (!check("The last badges are hidden at first", pinned.all { screens().automationBadge(it) == null }) || !clickBadge(badgeId = null)) return
        if (!check("All badges are shown after expanding", waitUntil { shown.all { screens().automationBadge(it) != null } })) return
        screenshot("statistics-badges-expanded")
        withSmallInterface { screenshot("statistics-badges-expanded-small") }
        pinned.forEach { if (!clickBadge(it)) return }
        if (!check("The pins are saved in order", waitUntil { store().readPinnedBadgeIds(playerId()) == pinned }, "${store().readPinnedBadgeIds(playerId())}")) return
        if (!clickBadge(badgeId = null)) return
        if (!reopen()) return
        if (!check("The pinned badges come first", screens().automationBadges()?.take(pinned.size) == pinned, "${screens().automationBadges()}")) return
        screenshot("statistics-badges-pinned")
        withSmallInterface { screenshot("statistics-badges-small") }
    }

    /**
     * 以滑鼠點擊徽章或「+N」。
     *
     * @param badgeId 進度的識別碼。null 時為「+N」或收合按鈕。
     * @return 畫面上有這個徽章時為 true。
     */
    private fun AutotestContext.clickBadge(badgeId: String?): Boolean {
        val badge = screens().automationBadge(badgeId)
        badge?.let { AutotestMouse.click(client, it.x, it.y) }
        AutotestMouse.moveAway(client)
        return check("The badge can be clicked", badge != null, badgeId ?: "the toggle")
    }

    /**
     * 游標停在徽章或「+N」時截圖。
     *
     * @param name 截圖名稱。
     * @param badgeId 進度的識別碼。null 時為「+N」。
     */
    private suspend fun AutotestContext.screenshotBadgeTooltip(name: String, badgeId: String?) {
        val badge = screens().automationBadge(badgeId)
        if (!check("The badge has a tooltip", badge?.tooltip.orEmpty().size > 1, "$badge") || badge == null) return
        try {
            AutotestCursor.placeAt(client, badge.x, badge.y)
            screenshot(name)
        } finally {
            AutotestCursor.release()
        }
    }

    /**
     * 寫入離線玩家的進度檔。
     *
     * @param playerId 離線玩家。
     * @param ids 完成的進度。
     */
    private suspend fun AutotestContext.saveOfflineBadges(playerId: Uuid, ids: List<String>) = onServer { server ->
        val directory = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR)
        Files.createDirectories(directory)
        val entries = ids.joinToString { """"$it": {"criteria": {"test": "2026-01-02 12:00:00 +0000"}, "done": true}""" }
        Files.writeString(directory.resolve("$playerId.json"), "{$entries}")
    }

    /** 分享與停止分享自己的對局數據，再查看另一位離線玩家。單人世界視為已經開放給其他玩家。 */
    private suspend fun AutotestContext.runSharing() {
        queries().automationTreatsWorldAsShared = true
        if (!reopen()) return
        AutotestRuntime.clearChat()
        if (!changeSharing("The match data is shared", StatisticsSharingActionDto.SHARE) { it.remainingShare != null && !it.isPublic }) return
        client.setScreen(null)
        if (!check("The share is announced in chat", waitUntil { AutotestRuntime.peekChat().any { it.hasKey(MinecraftMessageKeys.STATISTICS_SHARED) } })) return
        screenshot("statistics-chat", keepChat = true)
        if (!reopen()) return
        if (!check("The share outlives the screen", screens().automationSharing()?.remainingShare != null)) return
        screenshot("statistics-shared")
        withSmallInterface { screenshot("statistics-shared-small") }
        if (!changeSharing("The share is stopped", StatisticsSharingActionDto.STOP_SHARING) { it.remainingShare == null }) return
        if (!changeSharing("The match data is public", StatisticsSharingActionDto.MAKE_PUBLIC) { it.isPublic }) return
        if (!changeSharing("The match data is private again", StatisticsSharingActionDto.MAKE_PRIVATE) { !it.isPublic }) return
        client.setScreen(null)

        val names = AutotestWorldServices.runtime().services.playerIdentityStore
        val others = listOf("AutotestAlice", "AutotestBob").associateWith { Uuid.random() }
        onServer { others.forEach { (name, id) -> names.remember(id, name) } }
        val alice = others.getValue("AutotestAlice")
        store().importCompleted(others.values.flatMap(::matches))
        store().writeVisibility(alice, PlayerStatisticsVisibility.PUBLIC)
        saveOfflineBadges(alice, OFFLINE_BADGES)
        store().writePinnedBadgeIds(alice, OFFLINE_BADGES.takeLast(1))
        screens().automationSearch("Autotest")
        val found = awaitOutcome("the other players") {
            screens().automationPlayers()?.takeIf { it.size >= others.size }?.let { AutotestWaitOutcome.Ready(it) } ?: AutotestWaitOutcome.Pending("The players are loading")
        }
        val rows = (found as? AutotestWaitResult.Ready)?.value.orEmpty()
        if (!check("The search finds offline players with match data", rows.map { it.name }.containsAll(others.keys), "$found")) return
        screenshot("statistics-players")
        screens().automationOpenShared(alice, RIICHI)
        if (!awaitMatches("The match data of another player opens", RIICHI, RIICHI_RANKS.size)) return
        if (!check("The badges of an offline player are shown", screens().automationBadges() == OFFLINE_BADGES.reversed(), "${screens().automationBadges()}")) return
        screenshot("statistics-other-player")
        store().writeVisibility(alice, PlayerStatisticsVisibility.ONLY_SELF)
    }

    /** 伺服器停止記錄時仍可查看並說明原因，關閉查閱時說明無法查看。結束時還原設定。 */
    private suspend fun AutotestContext.runServerSettings() {
        val configState = onServer { server -> AutotestWorldServices.services(server).configState }
        val original = configState.current
        try {
            onServer { configState.replace(original.copy(statistics = original.statistics.copy(enabled = false))) }
            if (!reopen()) return
            if (!check("The answer says that recording is off", screens().automationResponse()?.recordingEnabled == false)) return
            screenshot("statistics-recording-off")
            client.setScreen(null)
            onServer { configState.replace(original.copy(statistics = original.statistics.copy(queryEnabled = false))) }
            screens().openFromCommand()
            if (!check("The query is refused while queries are off", waitUntil { screens().automationFailed() })) return
            screenshot("statistics-query-off")
        } finally {
            withContext(NonCancellable) {
                client.setScreen(null)
                onServer { configState.replace(original) }
            }
        }
    }

    /** 以加入的對局檢查累計進度：役滿和牌次數已經達到，立直次數還不夠。 */
    private suspend fun AutotestContext.checkAchievements() {
        AutotestWorldServices.runtime().services.statisticsTotals.checkAchievements(playerId())
        check("The yakuman wins grant their advancement", waitUntil { onServer { it.hasAdvancement(YAKUMAN_ADVANCEMENT) } })
        check("The riichi wins are not enough for their advancement", !onServer { it.hasAdvancement(RIICHI_ADVANCEMENT) })
    }

    /**
     * 本機玩家是否已經取得進度。在伺服器主執行緒呼叫。
     *
     * @param id 進度的識別碼。
     * @return 是否取得。沒有這個進度時為 false。
     */
    private fun MinecraftServer.hasAdvancement(id: String): Boolean {
        val advancement = advancements.allAdvancements.find { it.id.toString() == id } ?: return false
        return playerList.players.first().advancements.getOrStartProgress(advancement).isDone
    }

    /** 換上內建主題後開啟畫面與玩家清單，結束時還原原本的外觀。 */
    private suspend fun AutotestContext.runTheme() {
        val title = BuiltInResourcePack.WOODEN.title.string
        val theme = GlobalContext.get().get<ResourcePackSelection>().themes().find { it.title.string == title }
        if (!check("The built-in theme is listed for the statistics", theme != null) || theme == null) return
        try {
            if (!switchTheme(theme.id) || !reopen()) return
            screenshot("statistics-theme")
            withSmallInterface { screenshot("statistics-theme-small") }
            screens().automationSearch("Autotest")
            if (!check("The players load with the theme", waitUntil { !screens().automationPlayers().isNullOrEmpty() })) return
            screenshot("statistics-theme-players")
        } finally {
            withContext(NonCancellable) {
                client.setScreen(null)
                switchTheme(null)
            }
        }
    }

    /**
     * 更換主題並等資源載入完成。
     *
     * @param theme 主題的資源包識別碼。null 表示預設外觀。
     * @return 套用成功時為 true。
     */
    private suspend fun AutotestContext.switchTheme(theme: String?): Boolean {
        client.setScreen(null)
        var result: ThemeSwitchResult? = null
        val started = GlobalContext.get().get<ThemeSwitcher>().switchTo(theme) { result = it }
        waitUntil { !started || result != null && client.overlay == null }
        return check("The theme changes to ${theme ?: "the default look"}", result == ThemeSwitchResult.APPLIED, "result $result")
    }

    /**
     * 關閉畫面後重新開啟，選回日麻。
     *
     * @return 取得日麻的對局數據時為 true。
     */
    private suspend fun AutotestContext.reopen(): Boolean {
        client.setScreen(null)
        screens().openFromCommand()
        return awaitMatches("The statistics open again", RIICHI, matchCount = null) && show(RIICHI, StatisticsHumanFilterDto.ALL, minimum = RIICHI_RANKS.size)
    }

    /**
     * 改變公開或分享狀態並等待結果。
     *
     * @param what 檢查的內容。
     * @param action 動作。
     * @param expected 動作之後應有的狀態。
     * @return 符合時為 true。
     */
    private suspend fun AutotestContext.changeSharing(what: String, action: StatisticsSharingActionDto, expected: (PlayerStatisticsScreenController.AutomationSharing) -> Boolean): Boolean {
        screens().automationChangeSharing(action)
        val changed = awaitOutcome("the sharing state") {
            screens().automationSharing()?.let { AutotestWaitOutcome.Ready(it) } ?: AutotestWaitOutcome.Pending("The sharing state is changing")
        }
        return check(what, (changed as? AutotestWaitResult.Ready)?.value?.let(expected) == true, "$changed")
    }

    /**
     * 改變條件並確認對局數與伺服器的資料庫相同。
     *
     * @param rule 規則模組 ID。
     * @param humans 對手篩選。
     * @param minimum 至少應有的對局數。為 0 時不應該有對局。
     * @return 顯示預期的對局數時為 true。
     */
    private suspend fun AutotestContext.show(rule: String, humans: StatisticsHumanFilterDto, minimum: Int): Boolean {
        val stored = store().readStatistics(playerId(), PlayerStatisticsQuery(ruleModuleId = rule, humans = humans.toDomain())).matchCount
        if (!check("The database has the added matches", if (minimum == 0) stored == 0 else stored >= minimum, "$stored of $minimum")) return false
        if (!check("The statistics accept $rule and $humans", screens().automationFilter(ruleModuleId = rule, humans = humans, recentOnly = false))) return false
        return awaitMatches("The statistics show $stored matches of $rule with $humans", rule, stored)
    }

    /**
     * 等到對局數據載入並檢查內容。
     *
     * @param what 檢查的內容。
     * @param rule 應該打過的規則。
     * @param matchCount 預期的對局數。不檢查時為 null。
     * @return 符合時為 true。
     */
    private suspend fun AutotestContext.awaitMatches(what: String, rule: String, matchCount: Int?): Boolean {
        val loaded = awaitOutcome("the player statistics") {
            screens().automationResponse()?.let { AutotestWaitOutcome.Ready(it) } ?: AutotestWaitOutcome.Pending("The statistics are loading")
        }
        val response = (loaded as? AutotestWaitResult.Ready)?.value
        val shown = response?.statistics?.matchCountByRank?.values?.sum()
        return check(what, response != null && rule in response.playedRuleModuleIds && (matchCount == null || shown == matchCount && response.ruleModuleId == rule), "$loaded")
    }

    /** @return 本機玩家的識別碼。 */
    private fun AutotestContext.playerId(): Uuid = checkNotNull(client.player).uuid.toKotlinUuid()

    /** @return 伺服器的對局數據資料庫。 */
    private fun store(): MatchStatisticsStore = checkNotNull(AutotestWorldServices.runtime().services.matchStatistics.store)

    /**
     * 本機玩家打完的對局：四人日麻與三人日麻，同桌都有 AI。
     *
     * @param playerId 本機玩家。
     * @return 對局數據。
     */
    private fun matches(playerId: Uuid): List<CompletedMatchStatistics> = RIICHI_RANKS.mapIndexed { index, rank -> match(playerId, RIICHI, playerCount = 4, rank = rank, age = index) } +
        THREE_PLAYER_RANKS.mapIndexed { index, rank -> match(playerId, THREE_PLAYER_RIICHI, playerCount = 3, rank = rank, age = index) }

    /**
     * 建立一場對局的對局數據。
     *
     * @param playerId 本機玩家。
     * @param rule 規則模組 ID。
     * @param playerCount 玩家人數。
     * @param rank 本機玩家的名次。
     * @param age 由近到遠的順序。
     * @return 對局數據。
     */
    private fun match(playerId: Uuid, rule: String, playerCount: Int, rank: Int, age: Int) = CompletedMatchStatistics(
        matchId = Uuid.random(),
        ruleModuleId = rule,
        endedAtEpochMillis = NEWEST_END - age,
        playerCount = playerCount,
        roundCount = ROUNDS,
        players = listOf(
            element = PlayerMatchStatistics(
                playerId = playerId,
                wonRoundCount = playerCount - rank + 1,
                selfDrawnRoundCount = 1,
                dealtInRoundCount = rank - 1,
                finalRank = rank,
                finalScore = 0,
                items = items(rule, wins = playerCount - rank + 1),
                patternCounts = LARGE_YAKU.take(LARGE_YAKU.size - age % LARGE_YAKU.size).associate { RiichiWinSettlementIds.yaku(it) to 1 },
                largestWin = if (age == LARGEST_AGE) largeWin() else null,
            ),
        ),
    )

    /**
     * 有一組暗槓與赤寶牌的倍滿自摸。
     *
     * @return 和牌的牌面與詳情。
     */
    internal fun largeWin(): StatisticsWonHand {
        fun tiles(suit: Tile.Suit, vararg values: Int) = values.map { TileFaceView(Tile.Numeric(suit, it)) }
        return StatisticsWonHand(
            size = LARGEST_POINTS,
            points = LARGEST_POINTS,
            standingTiles = tiles(Tile.Suit.Character, 2, 3, 4, 6, 7) + tiles(Tile.Suit.Dot, 3, 4, 5) + tiles(Tile.Suit.Bamboo, 5, 5),
            winningTile = TileFaceView(Tile.Numeric(Tile.Suit.Character, 8)),
            melds = listOf(StatisticsWonMeld(tiles = tiles(Tile.Suit.Bamboo, 8, 8, 8, 8), faceDownIndexes = setOf(0, 3))),
            detailFields = listOf(
                WinSettlementDetailField(
                    id = RiichiWinSettlementIds.HAN_FU_FIELD,
                    value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(RiichiWinSettlementIds.HAN, 8), WinSettlementQuantity(RiichiWinSettlementIds.FU, 40))),
                ),
                WinSettlementDetailField(
                    id = RiichiWinSettlementIds.YAKU_FIELD,
                    value = WinSettlementDetailValue.Entries(LARGE_YAKU.map { RiichiWinSettlementIds.yakuEntry(it, han = 1) } + RiichiWinSettlementIds.yakuEntry(RiichiYakuType.Dora, han = 4)),
                ),
            ),
        )
    }

    /**
     * 一場對局中各統計項目的累計。
     *
     * @param rule 規則模組 ID。
     * @param wins 和牌的局數。
     * @return 以項目 ID 索引的累計。
     */
    private fun items(rule: String, wins: Int): Map<String, PlayerStatisticsItemCount> = GlobalContext.get().get<PlayerStatisticsItemRegistry>().itemsOf(rule).associate { item ->
        item.id to when (item) {
            is PlayerStatisticsItem.RoundShare -> PlayerStatisticsItemCount(total = 3, base = ROUNDS.toLong())
            is PlayerStatisticsItem.WinAverage -> PlayerStatisticsItemCount(total = wins * AVERAGE_VALUE, base = wins.toLong())
            is PlayerStatisticsItem.WinCount -> PlayerStatisticsItemCount(total = wins.toLong(), base = wins.toLong())
            is PlayerStatisticsItem.MatchShare -> PlayerStatisticsItemCount(total = 0, base = 1)
        }
    }

    /** @return 伺服器的對局數據查詢。 */
    private fun queries(): PlayerStatisticsQueryService = AutotestWorldServices.runtime().services.statisticsQueries

    /** @return 對局數據畫面的入口。 */
    private fun screens(): PlayerStatisticsScreenController = GlobalContext.get().get()

    /** 以役滿和牌 10 次的進度。 */
    private const val YAKUMAN_ADVANCEMENT = "mahjongcraft:riichi/ten_yakuman_wins"

    /** 以立直和牌 100 次的進度。 */
    private const val RIICHI_ADVANCEMENT = "mahjongcraft:riichi/hundred_riichi_wins"

    /** 日麻與不分規則的進度分頁。 */
    private val BADGE_ROOTS = setOf("mahjongcraft:riichi/root", "mahjongcraft:mahjong/root")

    /** 離線玩家取得的進度，沒有釘選時依這個順序排列。 */
    private val OFFLINE_BADGES = listOf(RIICHI_ADVANCEMENT, YAKUMAN_ADVANCEMENT)

    /** 四人日麻的規則模組 ID。 */
    private const val RIICHI = "mahjongcraft:riichi"

    /** 三人日麻的規則模組 ID。 */
    private const val THREE_PLAYER_RIICHI = "mahjongcraft:riichi_three_player"

    /** 最近一場結束的 UTC 毫秒時間戳。 */
    private const val NEWEST_END = 1_700_000_000_000L

    /** 每場的局數。 */
    private const val ROUNDS = 10

    /** 最大和牌的得分。 */
    private const val LARGEST_POINTS = 16_000

    /** 最大和牌所在的對局，由近到遠的順序。 */
    private const val LARGEST_AGE = 2

    /** 最大和牌成立的役種。 */
    internal val LARGE_YAKU = listOf(RiichiYakuType.Riichi, RiichiYakuType.MenzenTsumo, RiichiYakuType.Tanyao, RiichiYakuType.Ippatsu)

    /** 平均項目每次和牌的數值。 */
    private const val AVERAGE_VALUE = 9L

    /** 四人日麻各場的名次，最近的在前。 */
    private val RIICHI_RANKS = listOf(1, 3, 2, 1, 4, 2, 2, 1, 3, 1, 4, 2)

    /** 三人日麻各場的名次，最近的在前。 */
    private val THREE_PLAYER_RANKS = listOf(2, 1, 3, 1)
}
