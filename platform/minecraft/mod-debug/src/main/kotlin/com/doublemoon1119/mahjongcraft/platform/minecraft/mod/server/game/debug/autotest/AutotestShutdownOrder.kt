package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 關服時確認關服途中原版登出玩家只送到存檔的清理類處理、不觸發業務處理（例如離線政策），關服完成後才撤除。兩段都觀察：
 * 第一段觀察坐在等待室的機器人，第二段觀察專用的機器人。
 *
 * - 被觀察的機器人在關服前保持在線，排在玩家清單第一位；只記錄開始觀察之後的事件。
 * - stopping 與 stopped 的監聽器向載入器登記，排在事件路由之後；玩家離線的監聽器登記在這個存檔，清理類與業務類各一個，排在本體的處理之後。
 * - 每個事件依發生順序取一個序號：清理類收到的離線必須在 stopping 之後、stopped 之前；業務類不得收到。
 * - 全部操作都在伺服器主執行緒上執行。
 * - 存檔清理後不再保存它的執行環境，只保留它的 scope ID 作為比對用的純值。
 * - 第二段在載入器的 stopping 回呼（存檔的停止收尾已執行：位置索引已解除、權威狀態已清成空的、伺服器已清空，存檔仍保留）
 *   以真的方塊移除回呼替換一張有世界實體的麻將桌：
 *   - 前提：舊控制點的方塊實體屬於這張桌子；替換前在兩張桌子上方各放一張屬於該桌的牌（停止收尾會先移除部分演出實體，
 *     原本的實體不一定還在），兩張桌子附近都有 MahjongCraft 實體；
 *   - 結果：方塊換成石頭，這張桌子控制方塊 3 格內的 MahjongCraft 實體立刻全部移除，另一張桌子同樣範圍內的實體逐一保留，
 *     權威狀態與替換前相同（沒有新的清理）。實體以範圍與命名空間辨認，不逐一比對所屬桌子。
 * - 停止收尾執行之前、權威狀態仍在的時點無法在遊戲中插入觀測；那時的分支只清除世界實體，不呼叫權威清理。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
internal class AutotestShutdownOrder(private val holder: WorldRuntimeHolder) {
    /** 下一個事件的序號。 */
    private var nextOrder = 0

    /** 這一段開啟的存檔。開啟前與清理後為 null。 */
    private var runtime: WorldRuntime? = null

    /** 這一段開啟的存檔的 scope ID。開啟前為 null。 */
    private var runtimeId: String? = null

    /** 機器人加入後才開始記錄。 */
    private var armed = false

    /** 觀察的機器人識別碼。開始記錄時決定。 */
    private var botId: Uuid = BOT_ID

    /** stopping 的序號。還沒 stopping 時為 null。 */
    private var stoppingOrder: Int? = null

    /** stopping 時的狀態。還沒 stopping 時為 null。 */
    private var stopping: String? = null

    /** stopping 時的狀態是否符合預期。 */
    private var stoppingAsExpected = false

    /** 清理類監聽器收到的機器人離線，記錄序號與送達的執行環境的 scope ID。 */
    private val disconnects = mutableListOf<Pair<Int, String?>>()

    /** 業務類監聽器收到的機器人離線的序號。關服途中不應有。 */
    private val businessDisconnects = mutableListOf<Int>()

    /** stopped 的序號與當時查找表是否已經為空。還沒 stopped 時為 null。 */
    private var stopped: Pair<Int, Boolean>? = null

    /** 停止期間要替換的桌子與對照的桌子。機器人加入時選定；沒有合適的桌子時為 null。 */
    private var replacement: Pair<AutotestServerTable, AutotestServerTable>? = null

    /** 停止期間替換桌子的結果是否符合預期。 */
    private var replacementAsExpected = false

    /** 停止期間替換桌子的觀測。還沒替換時為 null。 */
    private var replacementDetail: String? = null

    /**
     * 在開啟的存檔登記機器人的離線監聽器。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    fun attach(runtime: WorldRuntime) {
        this.runtime = runtime
        val scopeId = runtime.resources.scopeId
        runtimeId = scopeId
        runtime.events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect { player ->
            if (armed && player.gameServer === runtime.server && player.uuid.toKotlinUuid() == botId) disconnects += nextOrder++ to scopeId
        }
        runtime.events.onPlayerDisconnect { player ->
            if (armed && player.gameServer === runtime.server && player.uuid.toKotlinUuid() == botId) businessDisconnects += nextOrder++
        }
        runtime.resources.onReleased { if (this.runtime === runtime) this.runtime = null }
    }

    /**
     * 其他機器人先離線，再讓專用的機器人加入，確認它是唯一在線的玩家而且連線開啟，之後開始記錄。
     *
     * - 原版關服時依清單位置逐一中斷玩家。機器人的連線在記憶體中，中斷時立刻離開清單，後面的玩家往前遞補而被略過；只有一位玩家在線時
     *   不會略過它。
     * - 從 [tables] 中選出兩張已放置的桌子：第一張在停止期間被替換，第二張作為對照。兩桌附近的實體在替換時才放上，見 [onStopping]。
     *
     * @param server 目前伺服器。
     * @param tables 這一段測試的麻將桌。
     */
    fun AutotestServerContext.joinBot(server: MinecraftServer, tables: List<AutotestServerTable>) {
        val placed = tables.filter { table -> table.tableId != null }
        if (check("Two tables are placed before shutdown", placed.size >= 2, placed.joinToString { it.rule })) replacement = placed[0] to placed[1]
        server.playerList.players.toList().forEach(AutotestBotPlayer::leave)
        if (!check("Every other bot is offline", server.playerList.players.isEmpty(), "${server.playerList.players.map { it.gameProfile.name }}")) return
        val bot = AutotestBotPlayer.join(server, BOT_NAME)
        check("The shutdown bot is the only player online", server.playerList.players == listOf(bot))
        check("The shutdown bot's connection is open", bot.connection.isAcceptingMessages)
        armFor(bot)
    }

    /**
     * 開始觀察 [bot] 在關服途中的離線。[bot] 必須排在玩家清單第一位：原版關服依清單位置逐一中斷玩家，記憶體中的連線中斷時立刻離開清單，
     * 後面的玩家往前遞補而被略過，第一位一定會被中斷。
     *
     * @param bot 要觀察的機器人，連線開啟。
     */
    fun AutotestServerContext.armFor(bot: ServerPlayer) {
        check("The observed bot is first in the player list", bot.gameServer.playerList.players.firstOrNull() === bot)
        check("The observed bot's connection is open", bot.connection.isAcceptingMessages)
        botId = bot.uuid.toKotlinUuid()
        armed = true
    }

    /**
     * 記錄 stopping 時的狀態。需要在事件路由轉送之後呼叫。
     *
     * @param server 正在關閉的伺服器。
     */
    fun onStopping(server: MinecraftServer) {
        if (!armed) return
        val open = runtime
        val serverCleared = open?.services?.serverHolder?.current() == null
        val kept = open != null && holder.findOwnedBy(server) === open
        val botOnline = server.playerList.getPlayer(botId.toJavaUuid()) != null
        stoppingAsExpected = serverCleared && kept && botOnline
        val order = nextOrder++
        stoppingOrder = order
        stopping = "#$order server cleared $serverCleared, runtime kept $kept, bot online $botOnline"
        if (open != null && serverCleared && kept) replaceTable(server, open)
    }

    /**
     * 停止期間以真的方塊移除回呼替換選定的桌子，記錄世界實體與權威狀態的變化。
     *
     * @param server 正在關閉的伺服器。
     * @param open 仍保留的存檔執行環境。
     */
    private fun replaceTable(server: MinecraftServer, open: WorldRuntime) {
        val (target, other) = replacement ?: return
        val level = server.overworld()
        val controllerTable = (level.getBlockEntity(target.position) as? MahjongTableController)?.mahjongTableState?.tableId
        val authorityBefore = open.services.authoritativeStore.state.value
        // 停止收尾會先移除部分演出實體，兩張桌子這時附近不一定還有實體；各放一張屬於該桌的牌，讓前提固定成立。
        val targetTile = addOwnedTile(server, target, authorityBefore.games[checkNotNull(target.tableId)]?.matchId ?: Uuid.random())
        val otherTile = addOwnedTile(server, other, authorityBefore.games[checkNotNull(other.tableId)]?.matchId ?: Uuid.random())
        val before = tableEntities(server, target)
        val otherBefore = tableEntities(server, other)
        level.setBlock(target.position, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL)
        val replaced = level.getBlockState(target.position).`is`(Blocks.STONE)
        val after = tableEntities(server, target)
        val otherAfter = tableEntities(server, other)
        val authorityKept = open.services.authoritativeStore.state.value == authorityBefore
        replacementAsExpected = controllerTable != null &&
            controllerTable == target.tableId &&
            replaced &&
            targetTile != null &&
            targetTile in before &&
            otherTile != null &&
            otherTile in otherBefore &&
            otherTile !in before &&
            after.isEmpty() &&
            otherBefore.isNotEmpty() &&
            otherAfter == otherBefore &&
            authorityKept
        replacementDetail = "controller table $controllerTable (expected ${target.tableId}), replaced $replaced, " +
            "added tiles $targetTile / $otherTile, ${target.rule} entities ${before.size} -> ${after.size}, " +
            "${other.rule} entities ${otherBefore.size} -> ${otherAfter.size}, authority kept $authorityKept"
    }

    /**
     * 記錄 stopped 時查找表是否已經為空。需要在事件路由轉送之後呼叫。
     *
     * @param server 已經關閉的伺服器。
     */
    fun onStopped(server: MinecraftServer) {
        if (armed) stopped = nextOrder++ to (holder.findOwnedBy(server) == null)
    }

    /** 判定關服途中的順序。機器人沒有加入時不檢查。 */
    fun AutotestServerContext.verify() {
        if (!armed) return
        check("After stopping, the server is cleared, the world stays open and the bot is still online", stoppingAsExpected, stopping ?: "stopping never fired")
        val delivered = disconnects.map { (order, target) -> "#$order to ${if (target == runtimeId) "this world" else "another world"}" }
        val disconnect = disconnects.singleOrNull()
        val stoppingAt = stoppingOrder
        val stoppedAt = stopped?.first
        check(
            name = "The shutdown bot's disconnect reaches this world's cleanup once, between stopping and stopped",
            passed = disconnect != null &&
                disconnect.second == runtimeId &&
                stoppingAt != null &&
                stoppedAt != null &&
                disconnect.first in (stoppingAt + 1) until stoppedAt,
            detail = "stopping $stopping; disconnects $delivered; stopped $stoppedAt",
        )
        check("The shutdown bot's disconnect triggers no business handling while stopping", businessDisconnects.isEmpty(), "business disconnects $businessDisconnects")
        check("The world is removed by the time the server has stopped", stopped?.second == true, "stopped ${stopped?.let { "#${it.first}" }}")
        if (replacement != null) {
            check(
                name = "Replacing a table while stopping removes only its world entities and keeps the authority",
                passed = replacementAsExpected,
                detail = replacementDetail ?: "the table was never replaced",
            )
        }
    }

    /**
     * 在桌子上方放一張屬於這張桌子的牌。
     *
     * @param server 伺服器。
     * @param table 桌子。
     * @param matchId 牌所屬的場次，即桌子目前的那一場；桌子沒有對局時是任意的場次。
     * @return 放上的牌的 UUID；沒有加入世界時為 null。
     */
    private fun addOwnedTile(server: MinecraftServer, table: AutotestServerTable, matchId: Uuid): UUID? {
        val level = server.overworld()
        val pos = table.position.above()
        val tile = ManagedTileEntityIds.create(ModEntities.mahjongTile, level, checkNotNull(table.tableId), matchId, Uuid.random(), TableTileLayoutProfile.STANDARD.tileScale).apply {
            placeAt(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5, 0f, 0f)
        }
        return tile.uuid.takeIf { level.addFreshEntity(tile) }
    }

    /** 關服順序檢查使用的常數與查詢。 */
    internal companion object {
        /** 算作一張桌子的世界實體的範圍：控制方塊四周這麼多格以內。桌子彼此相距更遠。 */
        private const val TABLE_ENTITY_RADIUS = 3

        /**
         * 找出一張桌子附近的 MahjongCraft 實體。
         *
         * @param server 伺服器。
         * @param table 桌子。
         * @return 實體的 UUID。
         */
        private fun tableEntities(server: MinecraftServer, table: AutotestServerTable): Set<UUID> {
            val pos = table.position
            val area = AABB(
                (pos.x - TABLE_ENTITY_RADIUS).toDouble(),
                (pos.y - TABLE_ENTITY_RADIUS).toDouble(),
                (pos.z - TABLE_ENTITY_RADIUS).toDouble(),
                (pos.x + TABLE_ENTITY_RADIUS + 1).toDouble(),
                (pos.y + TABLE_ENTITY_RADIUS + 1).toDouble(),
                (pos.z + TABLE_ENTITY_RADIUS + 1).toDouble(),
            )
            return server.overworld().getEntities(null as Entity?, area) { BuiltInRegistries.ENTITY_TYPE.getKey(it.type).namespace == MinecraftModMetadata.MOD_ID }.mapTo(mutableSetOf()) { it.uuid }
        }

        /** 關服前保持在線的機器人名稱。 */
        const val BOT_NAME = "MahjongShutdownBot"

        /** 關服前保持在線的機器人識別碼。 */
        private val BOT_ID = AutotestBotPlayer.playerIdOf(BOT_NAME)
    }
}
