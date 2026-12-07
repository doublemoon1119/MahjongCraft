@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongRulerEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldServices
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * 牌局進行中存檔離開再重新進入。
 *
 * - 確認本機玩家仍坐在牌桌對局中，而且本 mod 會存檔的實體數量不變。
 * - 存檔前在玩家旁同一個位置放兩支牌尺：一支登記為 debug 預覽（到期時間在很久以後），一支不登記（與正式放下的牌尺、以及沒有登記的舊預覽相同）。
 *   重新進入後，登記的那支不在世界中，沒登記的那支仍在。比對的數量不含這兩支。
 * - 存檔前與重新進入後，桌面靜止時本人手牌的排列與實際牌位符合快照，見 [checkHandOrderAtRest]。存檔前的排列取自伺服器送來的
 *   時間軸；重新進入是新的載入，排列可以取自快照。
 * - 需要前面步驟開好的牌局。
 */
internal object AutotestSaveStep : AutotestStep {
    override val id: String = "save"

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        if (!context.check("A game is running at the table", context.ensureGameRunning())) return
        if (context.checkHandOrderAtRest("before saving", requireTimeline = true) == null) return
        val before = modEntityCounts(client)
        context.tableScreenshots("before")
        val rulers = context.onServer { server -> spawnRulers(server, checkNotNull(server.playerList.players.firstOrNull())) }
        if (!context.check("Both rulers are added to the world", rulers != null)) return
        val (preview, kept) = checkNotNull(rulers)
        AutotestWorld.saveAndQuit(client)
        val left = context.waitUntil(1.minutes) { client.level == null && client.singleplayerServer == null }
        if (!context.check("Saved and left the world", left)) return
        AutotestWorld.reenter(client)
        val entered = context.waitUntil(2.minutes) { client.level != null && client.player != null && client.screen == null && client.overlay == null }
        if (!context.check("Entered the world again", entered)) return
        val inGame = context.waitUntil(SYNC_TIMEOUT) { AutotestTable.isSeated(client) }
        if (!context.check("Still seated at the table in a game", inGame)) return
        // 兩支牌尺在同一個位置、同一個實體區段，一起載入：等沒登記的那支載入後，登記的那支若有保存也已經載入。
        val keptLoaded = context.waitUntil(SYNC_TIMEOUT) { context.onServer { server -> server.overworld().getEntity(kept) != null } }
        context.check("An entity of the same type that is not a preview is saved with the world", keptLoaded)
        context.check("A debug preview is not saved with the world", context.onServer { server -> server.overworld().getEntity(preview) == null })
        context.onServer { server -> server.overworld().getEntity(kept)?.discard() }
        // 實體在玩家進入後陸續送到用戶端，等數量回到存檔前的樣子。
        val restored = context.waitUntil(SYNC_TIMEOUT) { modEntityCounts(client) == before }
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
        fun ruler(): MahjongRulerEntity? = MahjongRulerEntity(world = level).takeIf { ruler ->
            ruler.moveTo(player.x, player.y, player.z + RULER_DISTANCE, 0f, 0f)
            level.addFreshEntity(ruler) && level.getEntity(ruler.uuid) === ruler
        }
        val preview = ruler() ?: return null
        val kept = ruler() ?: return null
        val lifecycle = checkNotNull(AutotestWorldServices.runtime(server).attachment(DebugWorldServices.KEY)).entityLifecycle
        lifecycle.schedule(world = level, endGameTime = level.gameTime + PREVIEW_LIFETIME_TICKS, entities = listOf(preview))
        return preview.uuid to kept.uuid
    }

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

    /** 演出用實體類型名稱的結尾。這些實體只在演出期間存在，不存檔，比對時略過。 */
    private const val PRESENTATION_SUFFIX = "_presentation"

    /** 牌尺放在玩家 Z 座標的這個偏移處（格），在玩家附近、已載入的區塊中。 */
    private const val RULER_DISTANCE = -3.0

    /** 預覽牌尺的到期時間，遠大於存檔與重新進入所需的時間。 */
    private const val PREVIEW_LIFETIME_TICKS = 72_000L

    /** 等用戶端收到伺服器狀態的最長時間。 */
    private val SYNC_TIMEOUT = 30.seconds
}
