package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.readCompressedNbtFile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.spawnChunkRadius
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.spawnPosition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongTableLocationsSavedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.chunkPosOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readCompound
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.savedDataPath
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.storage.LevelResource
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.uuid.Uuid

/**
 * 第二段開服時，確認存檔中的牌桌在開服前就載入，而且位置索引不見時能由這些早期的載入補回。
 *
 * - 伺服器即將啟動時（[prepare]），確認世界屬於本輪的報告後刪除牌桌位置索引。這時原版與本體都還沒讀取世界的資料。
 * - 開啟存檔時（[attach]），在存檔登記方塊實體載入與 tick 結束的監聽器，排在本體的處理之後。
 * - 方塊實體載入只記錄位在測試牌桌位置上的麻將桌控制點，不讀取它的資料：牌桌的識別碼要到載入完成之後才讀得到。
 * - 讀取位置索引只用牌桌識別碼查詢，不呼叫會載入區塊的方法。
 * - 全部操作都在伺服器主執行緒上執行。
 */
internal class AutotestEarlyTableLoads {
    /**
     * 一次測試牌桌的方塊實體載入。
     *
     * @property location 載入的位置。
     * @property order 事件的先後序號，與 [startedOrder] 比較。
     */
    private data class Load(val location: TableLocation, val order: Int)

    /** 下一個事件的序號。 */
    private var nextOrder = 0

    /** 第一段記下的牌桌，以識別碼索引。準備失敗時為空。 */
    private var tables: Map<Uuid, AutotestServerTableRecord> = emptyMap()

    /** 第一段記下的出生點區塊。準備失敗時為 null。 */
    private var recordedSpawn: ChunkPos? = null

    /** 準備沒有成功的原因。成功時為 null；還沒準備時說明伺服器啟動前沒有準備。 */
    private var preparationFailure: String? = "The index was not prepared before the server started"

    /** 測試牌桌的方塊實體載入，依發生順序。 */
    private val loads = mutableListOf<Load>()

    /** started 的序號。還沒 started 時為 null。 */
    private var startedOrder: Int? = null

    /** started 時位置索引中的各張牌桌。 */
    private var atStarted: Map<Uuid, TableLocation?>? = null

    /** 前兩次 tick 結束時位置索引中的各張牌桌，依發生順序。 */
    private val atTickEnds = mutableListOf<Map<Uuid, TableLocation?>>()

    /** 讀取位置索引所用的存檔服務。開啟存檔前為 null。 */
    private var world: WorldEntryServices? = null

    /**
     * 第二段開服前從報告讀到的本輪狀態。
     *
     * @property outputDirectory 本輪報告所在的資料夾。
     * @property record 第一段記下的狀態。沒有時為 null。
     * @property resumed 報告是否已經有第二段的結果。
     * @property expectedTables 情境定義的打牌用牌桌數量，第一段應該全部記下。
     */
    class Run(val outputDirectory: Path, val record: AutotestServerRestartRecord?, val resumed: Boolean, val expectedTables: Int)

    /**
     * 確認世界與本輪報告相符，再刪除牌桌位置索引。不相符或讀不到報告時不刪除，記下原因由 [verify] 判定失敗，不讓伺服器啟動失敗。
     *
     * - 報告還沒有第二段的結果，而且第一段記下了牌桌。
     * - 索引檔存在、可以解碼，並且以第一段記下的位置收錄了每一張牌桌。
     *
     * 開服前的條件（出生點與開服時載入的範圍）要等世界載入後才能讀取，由 [verify] 確認。
     *
     * @param server 即將啟動的伺服器。
     * @param readRun 讀取本輪報告的狀態。
     */
    fun prepare(server: MinecraftServer, readRun: () -> Run) {
        preparationFailure = runCatching {
            val run = readRun()
            check(!run.resumed) { "The report in ${run.outputDirectory} already has resume results, so the world is not this run's" }
            val record = checkNotNull(run.record) { "The report in ${run.outputDirectory} has no restart record" }
            val tables = record.tables.associateBy { Uuid.parse(it.tableId) }
            check(tables.size == run.expectedTables) { "The restart record lists ${tables.size} tables, expected ${run.expectedTables}" }
            val file = indexFile(server)
            check(Files.exists(file)) { "The table location index $file does not exist" }
            val data = readCompressedNbtFile(file).readCompound(SAVED_DATA_KEY)
            check(!data.isEmpty) { "The table location index $file has no saved data" }
            val entries = MahjongTableLocationsSavedData.fromNbt(data).entries.associate { it.tableId to it.location }
            tables.forEach { (id, table) ->
                check(entries[id] == table.location()) { "The index lists table $id at ${entries[id]}, expected ${table.location()}" }
            }
            Files.delete(file)
            this.tables = tables
            recordedSpawn = ChunkPos(record.spawnChunkX, record.spawnChunkZ)
        }.exceptionOrNull()?.let { it.message ?: it.toString() }
    }

    /**
     * 在開啟的存檔登記方塊實體載入與 tick 結束的監聽器。監聽器只讀這個存檔的服務；存檔清理後不再保留它。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    fun attach(runtime: WorldRuntime) {
        val services = runtime.services
        synchronized(this) { world = services }
        runtime.resources.onReleased { synchronized(this) { if (world === services) world = null } }
        val owner = runtime.server
        // 監聽器只處理這次開啟的伺服器送來的事件，並且只在這個存檔仍是目前登記的存檔時寫入觀測；已清理的存檔晚到的回呼不寫。
        runtime.events.withEntryKind(WorldEntryKind.COLLECT).onBlockEntityLoad { blockEntity, level ->
            if (level.server !== owner || synchronized(this) { world !== services }) return@onBlockEntityLoad
            val location = level.toTableLocation(blockEntity.blockPos)
            if (blockEntity is MahjongTableController && tables.values.any { it.location() == location }) loads += Load(location, nextOrder++)
        }
        runtime.events.onServerTickEnd { server ->
            if (server !== owner || synchronized(this) { world !== services }) return@onServerTickEnd
            if (startedOrder != null && atTickEnds.size < TICKS_TO_REGISTER) atTickEnds += indexed(services)
        }
    }

    /** 在 started 記下序號與位置索引。需要在本體的 started 處理之後呼叫。 */
    fun onStarted() {
        startedOrder = nextOrder++
        atStarted = indexed()
    }

    /**
     * 判定早期載入與位置索引的補回。
     *
     * @param server 目前伺服器。
     */
    suspend fun AutotestServerContext.verify(server: MinecraftServer) {
        val failure = preparationFailure
        if (!check("The table location index was removed before the server started", failure == null, failure)) return
        val spawn = chunkPosOf(server.overworld().spawnPosition)
        check("The spawn chunk is the one the first phase recorded", spawn == recordedSpawn, "now $spawn, recorded $recordedSpawn")
        val record = tables.values
        val radius = spawnChunkRadius(server)
        val farthest = record.maxOf { max(abs(it.location().chunkX - spawn.x), abs(it.location().chunkZ - spawn.z)) }
        check("Every table is within $radius chunks of the spawn chunk $spawn", farthest <= radius, "farthest is $farthest chunks away")
        val started = checkNotNull(startedOrder)
        record.forEach { table ->
            val loaded = loads.firstOrNull { it.location == table.location() }
            check("The ${table.rule} table loads before the server starts", loaded != null && loaded.order < started, "load $loaded, started $started")
        }
        val startedIndex = atStarted
        check("No table is indexed when the server starts", startedIndex != null && startedIndex.values.all { it == null }, "$startedIndex")
        val ticked = awaitCheck("The server ticks twice", "the first two tick ends") {
            if (atTickEnds.size >= TICKS_TO_REGISTER) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("${atTickEnds.size} tick ends")
        }
        if (ticked == null) return
        val (first, second) = atTickEnds
        check("No table is indexed after the first tick", first.values.all { it == null }, "$first")
        check("Every table is indexed at its place after the second tick", tables.all { (id, table) -> second[id] == table.location() }, "$second")
    }

    /**
     * @param services 要讀的存檔服務。預設為目前登記的存檔。
     * @return 位置索引中的各張牌桌。沒有收錄的牌桌為 null。
     */
    private fun indexed(services: WorldEntryServices = checkNotNull(world)): Map<Uuid, TableLocation?> = tables.keys.associateWith { services.tableLocationRegistry.get(it)?.location }

    /**
     * 世界中牌桌位置索引的檔案。
     *
     * @param server 目前伺服器。
     * @return 檔案路徑。
     */
    private fun indexFile(server: MinecraftServer): Path = server.getWorldPath(LevelResource.ROOT)
        .resolve(savedDataPath(MahjongTableLocationsSavedData.STORAGE_KEY))

    private companion object {
        /** 持久化資料檔中放資料本身的鍵。 */
        const val SAVED_DATA_KEY = "data"

        /** 開服前排入的牌桌由雙緩衝佇列在第二次 tick 結束時登記。 */
        const val TICKS_TO_REGISTER = 2
    }
}
