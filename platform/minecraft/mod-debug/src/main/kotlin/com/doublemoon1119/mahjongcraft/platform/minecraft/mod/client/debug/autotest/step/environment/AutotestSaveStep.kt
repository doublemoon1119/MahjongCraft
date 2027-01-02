package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRulerEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.commandTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.phys.AABB
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 牌局進行中存檔離開再重新進入。
 *
 * - 確認本機玩家仍坐在牌桌對局中，而且本 mod 會存檔的實體數量不變。
 * - 存檔前在玩家旁同一個位置放兩支牌尺：一支登記為 debug 預覽（到期時間在很久以後），一支不登記（與正式放下的牌尺、以及沒有登記的舊預覽相同）。
 *   重新進入後，登記的那支不在世界中，沒登記的那支仍在。比對的數量不含這兩支。
 * - 存檔前與重新進入後，桌面靜止時本人手牌的排列與實際牌位符合快照，見 [checkHandOrderAtRest]。存檔前的排列取自伺服器送來的
 *   時間軸；重新進入是新的載入，排列可以取自快照。
 * - 讀檔後直接接手桌上原有的牌，不清掉重擺：存檔前先等到桌子會寫入桌面紀錄（桌面已安定），再替桌上每張牌加上測試用標記。
 *   牌的實體 ID 由場次與牌決定，重擺後也相同，所以以標記區分：接手時每張牌都保留標記，重擺時新生成的牌沒有標記。
 * - 需要前面步驟開好的牌局。
 */
internal object AutotestSaveStep : AutotestStep {
    override val id: String = "save"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        if (!context.check("A game is running at the table", context.ensureGameRunning())) return
        // 停在本機玩家這一輪直到離開世界：對局不會在存檔前自己回房，桌上的實體也不在計數與離開之間增減。
        val turn = context.holdLocalTurn() ?: return
        val saved = turn.use { context.saveAtRest(client) } ?: return
        context.checkAfterReentry(client, saved)
    }

    /**
     * 存檔前記下的狀態，供重新進入後比對。
     *
     * @property before 存檔前本 mod 各種實體的數量，不含兩支牌尺。
     * @property tableId 牌桌。
     * @property marked 加上接手標記的牌數。
     * @property preview 登記為 debug 預覽的牌尺。
     * @property kept 沒登記的牌尺。
     */
    private data class Saved(val before: Map<String, Int>, val tableId: Uuid, val marked: Int, val preview: UUID, val kept: UUID)

    /**
     * 桌面靜止時記下狀態、放兩支牌尺並存檔離開。
     *
     * @param client 目前客戶端。
     * @return 已離開世界時為存檔前記下的狀態。失敗時已記錄並回傳 null。
     */
    private suspend fun AutotestContext.saveAtRest(client: Minecraft): Saved? {
        val context = this
        if (context.checkHandOrderAtRest("before saving", requireTimeline = true) == null) return null
        val before = modEntityCounts(client)
        context.tableScreenshots("before")
        val tableId = checkNotNull(stepTable.tableId)
        val recorded = context.waitUntil {
            context.onServer { server -> AutotestWorldServices.services(server).tableAdoptionCapture.capture(server).any { it.entry.tableId == tableId && it.presented != null } }
        }
        if (!context.check("The settled table is recorded for taking over after a reload", recorded)) return null
        val marked = context.onServer { server -> tiles(server, tableId).onEach { it.addTag(TAKEOVER_MARKER) }.size }
        if (!context.check("The table has tiles to take over", marked > 0)) return null
        val rulers = context.onServer { server -> spawnRulers(server, checkNotNull(server.playerList.players.firstOrNull())) }
        if (!context.check("Both rulers are added to the world", rulers != null)) return null
        val (preview, kept) = checkNotNull(rulers)
        AutotestWorld.saveAndQuit(client)
        if (!context.waitToLeaveWorld("Saved and left the world")) return null
        return Saved(before = before, tableId = tableId, marked = marked, preview = preview, kept = kept)
    }

    /**
     * 重新進入世界，確認牌桌、牌與牌尺照存檔前的狀態接手。
     *
     * @param client 目前客戶端。
     * @param saved 存檔前記下的狀態。
     */
    private suspend fun AutotestContext.checkAfterReentry(client: Minecraft, saved: Saved) {
        val context = this
        val (before, tableId, marked, preview, kept) = saved
        if (!context.waitToEnterWorld("Entered the world again", AutotestWorld.reenter(client))) return
        val inGame = context.waitUntil { stepTable.isSeated(client) }
        if (!context.check("Still seated at the table in a game", inGame)) return
        val ready = context.waitUntil { context.onServer { server -> AutotestWorldServices.services(server).tableSourceRegistry.get(tableId) is TableSource.Ready } }
        if (!context.check("The table is available again", ready)) return
        val found = context.onServer { server -> tiles(server, tableId).let { tiles -> tiles.size to tiles.count { TAKEOVER_MARKER in it.commandTags } } }
        context.onServer { server -> tiles(server, tableId).forEach { it.removeTag(TAKEOVER_MARKER) } }
        if (!context.check("The saved tiles are taken over instead of being laid out again", found == marked to marked, "${found.second} of ${found.first} tiles marked, $marked before saving")) return
        // 兩支牌尺在同一個位置、同一個實體區段，一起載入：等沒登記的那支載入後，登記的那支若有保存也已經載入。
        val keptLoaded = context.waitUntil { context.onServer { server -> server.overworld().getEntity(kept) != null } }
        context.check("An entity of the same type that is not a preview is saved with the world", keptLoaded)
        context.check("A debug preview is not saved with the world", context.onServer { server -> server.overworld().getEntity(preview) == null })
        context.onServer { server -> server.overworld().getEntity(kept)?.discard() }
        // 實體在玩家進入後陸續送到用戶端，等數量回到存檔前的樣子。
        val restored = context.waitUntil { modEntityCounts(client) == before }
        context.check("Mod entity counts are the same", restored, "before $before, after ${modEntityCounts(client)}")
        if (!context.check("The game is ready again", context.ensureGameRunning())) return
        context.checkHandOrderAtRest("after entering again", requireTimeline = false)
        context.tableScreenshots("after")
    }

    /**
     * 在 [player] 旁放兩支牌尺，一支登記為 debug 預覽。
     *
     * @param server 整合伺服器。
     * @param player 本機玩家在伺服器上的玩家物件。
     * @return 登記為預覽的牌尺與沒登記的牌尺的 UUID；任一支沒有加入世界、或加入後以 UUID 查不到時為 null。
     */
    private fun spawnRulers(server: MinecraftServer, player: ServerPlayer): Pair<UUID, UUID>? {
        val level = server.overworld()
        fun ruler(): MahjongRulerEntity? = MahjongRulerEntity(type = ModEntities.mahjongRuler, world = level).takeIf { ruler ->
            ruler.placeAt(player.x, player.y, player.z + RULER_DISTANCE, 0f, 0f)
            level.addFreshEntity(ruler) && level.getEntity(ruler.uuid) === ruler
        }
        val preview = ruler() ?: return null
        val kept = ruler() ?: return null
        val lifecycle = checkNotNull(AutotestWorldServices.runtime(server).attachment(DebugWorldServices.KEY)).entityLifecycle
        lifecycle.schedule(world = level, endGameTime = level.gameTime + PREVIEW_LIFETIME_TICKS, entities = listOf(preview))
        return preview.uuid to kept.uuid
    }

    /**
     * 桌子搜尋範圍內屬於 [tableId] 的牌。
     *
     * @param server 整合伺服器。
     * @param tableId 桌子。
     * @return 牌。
     */
    private fun tiles(server: MinecraftServer, tableId: Uuid): List<MahjongTileEntity> = server.overworld()
        .getEntitiesOfClass(MahjongTileEntity::class.java, AABB(stepTable.position).inflate(TableAdoptionCapture.SEARCH_RADIUS)) { tile -> !tile.isRemoved && tile.managedTableId == tableId }

    /**
     * 世界中本 mod 各種實體的數量。
     *
     * @param client 目前客戶端。
     * @return 實體類型識別碼對數量。
     */
    private fun modEntityCounts(client: Minecraft): Map<String, Int> = client.level?.entitiesForRendering()?.toList().orEmpty()
        .map { BuiltInRegistries.ENTITY_TYPE.getKey(it.type) }
        .filter { it.namespace == MinecraftModMetadata.MOD_ID && !it.path.endsWith(PRESENTATION_SUFFIX) }
        .groupingBy { it.path }
        .eachCount()
        .toSortedMap()

    /** 存檔前加在桌上每張牌的測試用標記，讀檔後用來分辨牌是被接手還是重新生成。 */
    private const val TAKEOVER_MARKER = "mahjongcraft.autotest/takeover"

    /** 演出用實體類型名稱的結尾。這些實體只在演出期間存在，數量隨演出進度改變，所以不列入存檔前後的數量比對。 */
    private const val PRESENTATION_SUFFIX = "_presentation"

    /** 牌尺放在玩家 Z 座標的這個偏移處（格），在玩家附近、已載入的區塊中。 */
    private const val RULER_DISTANCE = -3.0

    /** 預覽牌尺的到期時間，遠大於存檔與重新進入所需的時間。 */
    private const val PREVIEW_LIFETIME_TICKS = 72_000L
}
