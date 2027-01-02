package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPendingWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.TableHelperWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.time.DebugRealTimeClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverDirectory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data.MahjongScoringStickItemStackData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data.MahjongTileItemStackData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable.Companion.playerId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.HistoryGenerationController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationStartResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtures
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.STANDARD_TILE_ASSET_KEYS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import org.koin.core.Koin
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.util.concurrent.Executor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

/**
 * 跨 Minecraft 版本開啟地圖的升級測試：較舊版本建立地圖，較新版本開啟同一份地圖，MahjongCraft 的資料要保留。
 *
 * - 只在帶 [PHASE_PROPERTY] 的專用伺服器上執行，由 `autotestUpgradeCreate` 與 `autotestUpgradeCheck` 任務啟動，與一般的伺服器自動測試分開。
 * - `create`：機器人放下一張牌桌、開房、補滿 AI，坐莊開局並停在等它出牌；再把麻將牌與每種點棒放進一個箱子與它的背包。
 *   另外產生一場打完的牌譜，並替機器人加入一場對局數據。記下這一場的進度、物品內容、牌譜與對局數據後關機，關機時原版保存地圖與玩家資料。
 * - `check`：開機時立刻讀出那一場，再確認牌桌方塊、這一場保存的房間成員與進度、MahjongCraft 的資料仍有載入，箱子與重新加入的機器人背包中每一格的牌面與面額，以及牌譜與對局數據，
 *   都與建立時相同。
 * - 每一段把檢查寫成報告（[AutotestUpgradeReport]），遇到沒通過的檢查就停下並關機；判定在伺服器程序結束後由驗收任務依報告進行。
 *
 * @property koin 取得牌桌的規則設定。
 * @property phase 這次執行的段落。
 * @property clock 等待紀錄使用的時鐘。
 */
internal class AutotestUpgradeRunner(private val koin: Koin, private val phase: String, private val clock: Clock = DebugRealTimeClock.utc) {
    /** 記錄升級測試進度的 logger。 */
    private val logger = mahjongCraftLogger(AutotestUpgradeRunner::class)

    /** 這一段的檢查，依發生順序。 */
    private val checks = mutableListOf<AutotestCheck>()

    /** 第一次開啟的存檔服務。還沒開啟或已清理時為 null。 */
    @Volatile
    private var world: WorldEntryServices? = null

    /** 第一次開啟的存檔的牌譜生成。還沒開啟時為 null。 */
    @Volatile
    private var historyGeneration: HistoryGenerationController? = null

    /** 這一段的測試工作。還沒開始時為 null。 */
    @Volatile
    private var job: Job? = null

    /** 伺服器已經開始停止或存檔已清理時為 true，之後的等待以失敗結束。 */
    @Volatile
    private var stopping = false

    /** 檢查那一段開機時立刻讀出的那一場。建立那一段，或建立的內容讀不到時為 null。 */
    private var restoredGame: Game? = null

    /** 這一段讀到或寫下的地圖內容。 */
    private var content: AutotestUpgradeWorld? = null

    /** 這一段的步驟是否跑完。 */
    private var finished = false

    /**
     * 向載入器登記伺服器 started 與 stopping 的監聽器。需要在本體登記之後呼叫。
     *
     * @param events 載入器的伺服器事件。
     */
    fun register(events: ServerEvents) {
        AutotestErrorLog.install()
        events.onServerStarted { server -> if (server.isDedicatedServer) start(server) }
        events.onServerStopping { server ->
            if (!server.isDedicatedServer) return@onServerStopping
            stopping = true
            job?.cancel()
        }
    }

    /**
     * 記下第一次開啟的存檔服務，存檔清理時取消測試工作。
     *
     * @param runtime 正在組裝的存檔執行環境。
     * @param generation 這次存檔的牌譜生成。
     */
    fun attachWorld(runtime: WorldRuntime, generation: HistoryGenerationController) {
        if (!runtime.server.isDedicatedServer || world != null) return
        historyGeneration = generation
        world = runtime.services
        runtime.resources.onReleased {
            stopping = true
            job?.cancel()
        }
    }

    /**
     * 讀出建立的內容，再在伺服器主執行緒上執行這一段的步驟，最後寫出報告並關機。
     *
     * @param server 目前伺服器。
     */
    private fun start(server: MinecraftServer) {
        val services = checkNotNull(world) { "The upgrade test has no world for the started server" }
        val runId = Files.readString(outputDirectory(server).resolve(RUN_ID_FILE)).trim()
        // 檢查那一段在第一個遊戲刻之前讀出那一場，之後機器人重新加入時牌局可能繼續進行。
        if (phase == PHASE_CHECK) {
            content = runCatching { readCreated(server).world }.getOrNull()
            restoredGame = content?.let { runBlocking { services.gameRepository.getGame(Uuid.parse(it.table.tableId)) } }
        }
        val pendingWaits = AutotestPendingWaits(runId = runId, target = target(), phase = "upgrade-$phase", clock = clock, write = null)
        val context = AutotestServerContext(stepId = phase, pendingWaits = pendingWaits, lifetime = { "The server is stopping".takeIf { stopping } }, gameTime = { server.overworld().gameTime })
        logger.info("Upgrade test {} phase started for run {}", phase, runId)
        job = CoroutineScope(SupervisorJob() + (server as Executor).asCoroutineDispatcher()).launch {
            try {
                if (phase == PHASE_CREATE) context.create(server, services) else context.verify(server, services)
                finished = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                context.check("The $phase phase runs without an exception", passed = false, detail = failure.stackTraceToString())
            } finally {
                val errors = AutotestErrorLog.drain()
                context.check("MahjongCraft logged no errors", errors.isEmpty(), errors.joinToString(" | ").takeIf(String::isNotEmpty))
                checks += context.checks
                write(server, runId)
                logger.info("Upgrade test {} phase finished; stopping the server", phase)
                server.halt(false)
            }
        }
    }

    /**
     * 建立那一段：擺桌開局、停在等機器人出牌，把麻將物品放進箱子與機器人背包並記下內容。
     *
     * @param server 目前伺服器。
     * @param services 這次開啟的存檔服務。
     */
    private suspend fun AutotestServerContext.create(server: MinecraftServer, services: WorldEntryServices) {
        val bot = AutotestBotPlayer.join(server, BOT_NAME)
        val archive = generateArchive(services) ?: return
        val statistics = services.matchStatistics.store
        if (!check("The statistics database is attached", statistics != null) || statistics == null) return
        statistics.importCompleted(listOf(completedMatch(bot.playerId())))
        val table = AutotestServerTable(rule = RULE, botName = BOT_NAME, position = TABLE_POSITION, seedNumbers = listOf(SEED_NUMBER))
        val tableId = table.place(bot)
        if (!check("$BOT_NAME places a table", tableId != null) || tableId == null) return
        val located = awaitCheck("The table location is registered", "the location of table $tableId") {
            if (services.tableLocationRegistry.get(tableId) != null) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Not registered yet")
        }
        if (located == null) return
        val rooms = AutotestServerTable.rooms(services)
        if (!awaitJob("$BOT_NAME opens a room", rooms.createFromScreen(tableId, bot))) return
        val config = table.gameConfig(koin, checkNotNull(services.roomRepository.getRoom(tableId)).gameConfig)
        if (!awaitJob("The room uses $RULE", rooms.updateConfig(bot, config))) return
        for (count in 2..config.ruleConfig.maxPlayers) {
            if (!awaitJob("AI player ${count - 1} joins", rooms.addAi(bot, AutotestServerTable.AI_STRATEGY))) return
        }
        val members = checkNotNull(services.roomRepository.getRoom(tableId)).playerIds
        if (!check("The room is full", members.size == config.ruleConfig.maxPlayers, "members $members")) return
        // 機器人坐莊，第一個要做決定的就是它；牌局停在等它出牌，記錄後到關機前不會再前進。
        val matchId = Uuid.random()
        val started = rooms.start(player = bot, seatOrder = listOf(bot.playerId()) + (members - bot.playerId()), matchSeed = table.matchSeed(0), matchId = matchId)
        if (!awaitJob("The table starts a match", started)) return
        val game = when (val outcome = TableHelperWaits.startedMatch(VenueSnapshot.read(services, tableId), matchId)) {
            is AutotestWaitOutcome.Ready -> outcome.value
            is AutotestWaitOutcome.Failed -> null.also { check("The match is at the table", passed = false, detail = outcome.reason) }
            is AutotestWaitOutcome.Pending -> null.also { check("The match is at the table", passed = false, detail = outcome.observation) }
        } ?: return
        val waiting = awaitCheck("$BOT_NAME's decision time is counting down", "the decision time of $BOT_NAME") {
            val current = services.gameRepository.getGame(tableId)
            when {
                current == null || current.matchId != matchId -> AutotestWaitOutcome.Failed("Match $matchId left the table; now ${current?.matchId}")
                current.isMatchOver -> AutotestWaitOutcome.Failed("Match $matchId is over")
                services.decisionTimerManager.getStatuses(tableId)[bot.playerId()] != null -> AutotestWaitOutcome.Ready(current)
                else -> AutotestWaitOutcome.Pending("Match $matchId is running")
            }
        } ?: return
        val level = server.overworld()
        val location = level.toTableLocation(TABLE_POSITION)
        val chestItems = fill(chestContainer(server), CHEST_ITEMS)
        val inventoryItems = fill(bot.inventory, INVENTORY_ITEMS)
        content = AutotestUpgradeWorld(
            sourceTarget = target(),
            table = AutotestServerTableRecord(
                rule = RULE,
                tableId = tableId.toString(),
                botName = BOT_NAME,
                matchId = game.matchId.toString(),
                roomPlayerIds = waiting.roomPlayerIds.map { it.toString() },
                fingerprint = AutotestServerTable.fingerprint(waiting),
                dimension = location.dimensionId,
                x = location.x,
                y = location.y,
                z = location.z,
            ),
            chest = AutotestUpgradeChest(x = CHEST_POSITION.x, y = CHEST_POSITION.y, z = CHEST_POSITION.z, items = chestItems),
            botName = BOT_NAME,
            inventory = inventoryItems,
            archive = archive,
            statistics = describeStatistics(statistics, bot.playerId()),
        )
        // 讀回剛放進的內容，確認放進的就是要升級的值，而不是讀不到時的預設值。
        check("The chest holds the placed items", read(chestContainer(server), chestItems) == chestItems)
        check("$BOT_NAME's inventory holds the placed items", read(bot.inventory, inventoryItems) == inventoryItems)
    }

    /**
     * 產生一場打完的牌譜並等它封存。
     *
     * @param services 這次開啟的存檔服務。
     * @return 封存的牌譜。沒有封存時為 null，並已記下沒通過的檢查。
     */
    private suspend fun AutotestServerContext.generateArchive(services: WorldEntryServices): AutotestUpgradeArchive? {
        val generation = checkNotNull(historyGeneration) { "The upgrade test has no history generation" }
        val started = generation.startFixture(HistoryFixtures.RIICHI_PON_RIICHI_IPPATSU_TSUMO)
        val progress = (started as? HistoryGenerationStartResult.Started)?.let { generation.awaitBatchFinished(it.batchId) }
        val matchId = progress?.archivedMatchIds?.singleOrNull()
        if (!check("A finished match is archived", matchId != null, "start $started, progress $progress") || matchId == null) return null
        val bytes = readArchive(services, matchId)
        if (!check("The archived match has a replay", bytes != null) || bytes == null) return null
        return AutotestUpgradeArchive(matchId = matchId, replayBytes = bytes)
    }

    /**
     * 讀取一場牌譜保存的大小。
     *
     * @param services 這次開啟的存檔服務。
     * @param matchId 對局識別碼。
     * @return 牌譜大小。牌譜資料庫中沒有這一場時為 null。
     */
    private suspend fun readArchive(services: WorldEntryServices, matchId: String): Long? {
        val writer = services.historyWriter
        val sessionId = writer.currentSessionId ?: return null
        val receipt = writer.generationReceipt(setOf(Uuid.parse(matchId)), sessionId)
        return (receipt as? HistoryManagementResult.Success)?.value?.replayBytes?.get(matchId)
    }

    /**
     * 以文字列出玩家在測試規則的全部對局數據。
     *
     * @param statistics 對局數據的資料庫。
     * @param playerId 玩家。
     * @return 對局數據的文字。
     */
    private suspend fun describeStatistics(statistics: MatchStatisticsStore, playerId: Uuid): String = statistics.readStatistics(playerId, PlayerStatisticsQuery(RULE)).toString()

    /**
     * 檢查那一段：比對開機時讀出的那一場、牌桌方塊、箱子、機器人重新加入後的背包，以及牌譜與對局數據。
     *
     * @param server 目前伺服器。
     * @param services 這次開啟的存檔服務。
     */
    private suspend fun AutotestServerContext.verify(server: MinecraftServer, services: WorldEntryServices) {
        val created = runCatching { readCreated(server) }
        val failure = created.exceptionOrNull()
        if (!check("The created world's report is readable", failure == null, failure?.message)) return
        val report = created.getOrThrow()
        if (!check("The world was created by a passing run", report.passed && report.world != null, "phase ${report.phase}, passed ${report.passed}")) return
        val expected = checkNotNull(report.world)
        val record = expected.table
        val tableId = Uuid.parse(record.tableId)
        val placed = (server.overworld().getBlockEntity(BlockPos(record.x, record.y, record.z)) as? MahjongTableController)?.mahjongTableState?.tableId
        check("The table block keeps its table", placed == tableId, "found $placed")
        val game = restoredGame
        if (check("The match in progress is restored", game != null && game.matchId.toString() == record.matchId, "found ${game?.matchId}")) {
            // 開局後房間轉成對局，房間成員由對局保存。
            val members = checkNotNull(game).roomPlayerIds.map { it.toString() }
            check("The room members are restored", members == record.roomPlayerIds, "found $members")
            val fingerprint = AutotestServerTable.fingerprint(game)
            check("The match progress is unchanged", fingerprint == record.fingerprint, "before ${record.fingerprint}, after $fingerprint".takeUnless { fingerprint == record.fingerprint })
        }
        val chest = expected.chest
        val container = server.overworld().getBlockEntity(BlockPos(chest.x, chest.y, chest.z)) as? Container
        if (check("The chest is still there", container != null)) {
            val found = read(checkNotNull(container), chest.items)
            check("The chest items keep their faces and denominations", found == chest.items, "found $found")
        }
        // 載入器替模組資料包取的名稱可能隨版本改變（例如 Forge 每個模組一個，NeoForge 1.21.1 合成一個），地圖記下的舊名稱找不到時，
        // 模組的配方與進度仍要載入。
        val namespaces = server.resourceManager.namespaces
        check("The MahjongCraft data is loaded", MinecraftModMetadata.MOD_ID in namespaces, "enabled packs ${server.packRepository.selectedIds}")
        val bot = AutotestBotPlayer.join(server, expected.botName)
        val found = read(bot.inventory, expected.inventory)
        check("${expected.botName}'s inventory keeps its faces and denominations", found == expected.inventory, "found $found")
        val replayBytes = readArchive(services, expected.archive.matchId)
        check("The finished match keeps its replay", replayBytes == expected.archive.replayBytes, "before ${expected.archive.replayBytes}, after $replayBytes")
        val statistics = services.matchStatistics.store?.let { describeStatistics(it, bot.playerId()) }
        check("${expected.botName}'s match data is unchanged", statistics == expected.statistics, "before ${expected.statistics}, after $statistics")
    }

    /**
     * 依序把物品放進容器的指定格子，再讀回實際保存的值。
     *
     * @param container 容器。
     * @param items 要放的物品，值是寫入前的名稱。
     * @return 放進的物品，值是寫入後實際保存的名稱。
     */
    private fun fill(container: Container, items: List<AutotestUpgradeItem>): List<AutotestUpgradeItem> {
        items.forEach { item ->
            val stack = when (item.kind) {
                AutotestUpgradeItem.TILE -> ItemStack(ModItems.MAHJONG_TILE).also { MahjongTileItemStackData.write(it, item.value) }
                else -> ItemStack(ModItems.MAHJONG_SCORING_STICK).also { MahjongScoringStickItemStackData.write(it, MahjongScoringStickDenomination.valueOf(item.value)) }
            }
            container.setItem(item.slot, stack)
        }
        container.setChanged()
        return read(container, items)
    }

    /**
     * 讀出容器在指定格子中的麻將物品。
     *
     * @param container 容器。
     * @param slots 要讀的格子；只用它們的格子編號。
     * @return 每一格讀到的物品。不是麻將物品的格子種類為空字串。
     */
    private fun read(container: Container, slots: List<AutotestUpgradeItem>): List<AutotestUpgradeItem> = slots.map { slot ->
        val stack = container.getItem(slot.slot)
        when {
            stack.item === ModItems.MAHJONG_TILE -> AutotestUpgradeItem(slot.slot, AutotestUpgradeItem.TILE, MahjongTileItemStackData.read(stack))
            stack.item === ModItems.MAHJONG_SCORING_STICK -> AutotestUpgradeItem(slot.slot, AutotestUpgradeItem.STICK, MahjongScoringStickItemStackData.read(stack).name)
            else -> AutotestUpgradeItem(slot.slot, kind = "", value = stack.toString())
        }
    }

    /**
     * 放好或找到放物品的箱子。
     *
     * @param server 目前伺服器。
     * @return 箱子。
     */
    private fun chestContainer(server: MinecraftServer): Container {
        val level = server.overworld()
        if (level.getBlockEntity(CHEST_POSITION) !is Container) level.setBlockAndUpdate(CHEST_POSITION, Blocks.CHEST.defaultBlockState())
        return checkNotNull(level.getBlockEntity(CHEST_POSITION) as? Container) { "No chest at $CHEST_POSITION" }
    }

    /**
     * 讀取建立那一段的報告。驗收任務把它複製到這一段的資料夾。
     *
     * @param server 目前伺服器。
     * @return 建立那一段的報告。
     */
    private fun readCreated(server: MinecraftServer): AutotestUpgradeReport = JSON.decodeFromString(AutotestUpgradeReport.serializer(), Files.readString(outputDirectory(server).resolve(CREATED_REPORT_FILE)))

    /**
     * 寫出這一段的報告。
     *
     * @param server 目前伺服器。
     * @param runId 本輪識別碼。
     */
    private fun write(server: MinecraftServer, runId: String) {
        val report = AutotestUpgradeReport(
            runId = runId,
            phase = phase,
            target = target(),
            passed = finished && checks.isNotEmpty() && checks.all { it.passed },
            checks = checks.toList(),
            world = content,
        )
        val file = outputDirectory(server).resolve(REPORT_FILE)
        Files.createDirectories(file.parent)
        Files.writeString(file, JSON.encodeToString(AutotestUpgradeReport.serializer(), report))
    }

    /** 啟用條件、測試內容與檔案位置。 */
    companion object {
        /** 開發執行以這個系統屬性選擇升級測試的段落。 */
        private const val PHASE_PROPERTY = "mahjongcraft.autotest.upgrade"

        /** 執行測試的模組名稱的系統屬性。 */
        private const val TARGET_PROPERTY = "mahjongcraft.autotest.target"

        /** 建立地圖的段落。 */
        const val PHASE_CREATE: String = "create"

        /** 開啟升級後地圖並檢查的段落。 */
        const val PHASE_CHECK: String = "check"

        /** 升級測試在執行目錄中的資料夾。準備任務在這裡寫入本輪識別碼，驗收任務在這裡讀報告。 */
        private const val OUTPUT_FOLDER = "autotest-upgrade"

        /** 準備任務寫入本輪識別碼的檔名。 */
        private const val RUN_ID_FILE = "run-id.txt"

        /** 這一段報告的檔名。 */
        private const val REPORT_FILE = "report.json"

        /** 檢查那一段開機前，準備任務放入的建立報告的檔名。 */
        private const val CREATED_REPORT_FILE = "created.json"

        /** 牌桌的規則。 */
        private const val RULE = "mahjongcraft:riichi"

        /** 開局使用的種子編號。 */
        private const val SEED_NUMBER = 1

        /** 房主機器人的名稱。 */
        private const val BOT_NAME = "MahjongUpgradeBot"

        /** 牌桌控制方塊的位置，位於固定種子超平坦世界的地面上。 */
        private val TABLE_POSITION = BlockPos(0, -60, 6)

        /** 放物品的箱子的位置，不在牌桌的範圍內。 */
        private val CHEST_POSITION = BlockPos(6, -60, 0)

        /** 箱子的內容：幾張不是預設牌面的麻將牌，以及每種面額的點棒。 */
        private val CHEST_ITEMS: List<AutotestUpgradeItem> =
            listOf(STANDARD_TILE_ASSET_KEYS[4], STANDARD_TILE_ASSET_KEYS[13], STANDARD_TILE_ASSET_KEYS.last()).mapIndexed { slot, key ->
                AutotestUpgradeItem(slot, AutotestUpgradeItem.TILE, key)
            } + MahjongScoringStickDenomination.entries.mapIndexed { index, denomination ->
                AutotestUpgradeItem(slot = 9 + index, kind = AutotestUpgradeItem.STICK, value = denomination.name)
            }

        /** 機器人背包的內容：一張麻將牌與一根不是預設面額的點棒。 */
        private val INVENTORY_ITEMS: List<AutotestUpgradeItem> = listOf(
            AutotestUpgradeItem(slot = 0, kind = AutotestUpgradeItem.TILE, value = STANDARD_TILE_ASSET_KEYS[22]),
            AutotestUpgradeItem(slot = 1, kind = AutotestUpgradeItem.STICK, value = MahjongScoringStickDenomination.entries.last().name),
        )

        /**
         * 一場四人對局的對局數據，玩家是第一名。
         *
         * @param playerId 玩家。
         * @return 對局數據。
         */
        private fun completedMatch(playerId: Uuid) = CompletedMatchStatistics(
            matchId = Uuid.random(),
            ruleModuleId = RULE,
            endedAtEpochMillis = 1_767_225_600_000,
            playerCount = 4,
            roundCount = 8,
            players = listOf(
                element = PlayerMatchStatistics(
                    playerId = playerId,
                    wonRoundCount = 3,
                    selfDrawnRoundCount = 1,
                    dealtInRoundCount = 2,
                    finalRank = 1,
                    finalScore = 41_000,
                ),
            ),
        )

        /** 報告的 JSON 格式。讀取時忽略較新版本多出的欄位。 */
        private val JSON = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
        }

        /** @return 這次執行要做的段落。沒有指定或不是 [PHASE_CREATE]、[PHASE_CHECK] 時為 null。 */
        fun requestedPhase(): String? = System.getProperty(PHASE_PROPERTY)?.trim()?.takeIf { it == PHASE_CREATE || it == PHASE_CHECK }

        /** @return 執行測試的模組名稱。 */
        private fun target(): String = System.getProperty(TARGET_PROPERTY) ?: "unknown"

        /**
         * @param server 目前伺服器。
         * @return 升級測試的資料夾。
         */
        private fun outputDirectory(server: MinecraftServer): Path = serverDirectory(server).resolve(OUTPUT_FOLDER)
    }
}
