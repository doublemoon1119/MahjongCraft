package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigTomlCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.spawnPosition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import net.minecraft.server.MinecraftServer
import java.nio.file.Files
import java.util.UUID

/**
 * 確認非預設的麻將牌碰撞設定，在存檔開啟時套用到兩個時間窗載入的牌。
 *
 * - 第一段結束前只改設定檔（關閉物理碰撞），不重新載入：當次有效的設定仍開啟碰撞。牌的碰撞值不存檔，回載時由設定套用。
 *   同時記下一張世界中現有的牌。設定檔在每次執行前由範本重新產生，開始時一定開啟碰撞。
 * - 第一段也把當次有效的設定輸出成 TOML 再讀回，確認載入器提供的 kotlinx-datetime 版本下設定檔能讀也能寫。
 * - 第二段那張牌：實體非同步載入，時間無法控制。記下載入當下的准入階段、當下的有效設定與牌的碰撞值：
 *   - 載入當下牌的碰撞值必須等於當下的有效設定；
 *   - 讀完設定之後，牌一定是關閉碰撞。
 *   - 只有在讀設定前就載入時，才驗到啟動時把已載入的牌全量重套；報告寫明這次有沒有涵蓋。
 * - 讀完設定之後、存檔就緒之前（這次開啟稍後登記的 started 監聽器裡）新放的牌，也以關閉碰撞載入。
 */
internal class AutotestCollisionConfig {
    /** 第一段記下的牌。 */
    var recordedTile: UUID? = null
        private set

    /** 第二段那張牌載入當下的准入階段、有效設定的碰撞值與牌的碰撞值。還沒載入時為 null。 */
    @Volatile private var recordedTileLoad: Triple<WorldAdmission, Boolean, Boolean>? = null

    /** started 監聽器裡新放的牌：是否加入世界、載入後的碰撞設定。還沒放時為 null。 */
    @Volatile private var lateTile: Pair<Boolean, Boolean>? = null

    /**
     * 第一段：記下一張開啟碰撞的牌，再把設定檔改成關閉物理碰撞，不重新載入。
     *
     * @param server 目前伺服器。
     * @param world 這一段的存檔服務。
     */
    fun AutotestServerContext.disableCollisionInFile(server: MinecraftServer, world: WorldEntryServices) {
        val path = world.configManager.path
        val current = world.configManager.current
        val roundTrip = runCatching { MinecraftServerConfigTomlCodec().decode(world.configManager.formattedCurrentToml()) }
        check("The server config writes TOML that reads back the same", roundTrip.getOrNull() == current, "${roundTrip.exceptionOrNull() ?: roundTrip.getOrNull()}")
        val tile = server.overworld().allEntities.filterIsInstance<MahjongTileEntity>().firstOrNull { it.physicalCollisionEnabled }
        if (!check("A tile with physical collision exists before shutdown", tile != null)) return
        recordedTile = checkNotNull(tile).uuid
        val text = Files.readString(path)
        if (!check("The server config enables physical collision", text.contains(ENABLED), "$path")) return
        Files.writeString(path, text.replace(ENABLED, DISABLED))
        check("The server config file disables physical collision", Files.readString(path).contains(DISABLED))
        check("The running world still uses physical collision", world.configState.current.mahjongTilePhysicalCollisionEnabled)
    }

    /**
     * 第二段：在這次開啟登記觀察，排在本體的登記之後。
     *
     * - 收集類的實體載入：記下第一段那張牌載入當下的准入階段、有效設定的碰撞值與牌的碰撞值。
     * - started：本體已讀設定並全量重套；在主世界出生點放一張新牌，記下是否加入與載入後的碰撞設定，再移除。
     *
     * @param runtime 正在組裝的存檔執行環境。
     * @param expectedTile 取得第一段記下的牌；讀不到紀錄時為 null。
     */
    fun attach(runtime: WorldRuntime, expectedTile: () -> UUID?) {
        val expected by lazy(expectedTile)
        runtime.events.withEntryKind(WorldEntryKind.COLLECT).onEntityLoad { entity, _ ->
            if (entity is MahjongTileEntity && entity.uuid == expected) {
                val configured = runtime.services.configState.current.mahjongTilePhysicalCollisionEnabled
                recordedTileLoad = Triple(runtime.admission, configured, entity.physicalCollisionEnabled)
            }
        }
        runtime.events.onServerStarted { server ->
            val level = server.overworld()
            val spawn = level.spawnPosition
            val tile = MahjongTileEntity(type = ModEntities.mahjongTile, world = level).apply { placeAt(spawn.x + 0.5, spawn.y.toDouble(), spawn.z + 0.5, 0f, 0f) }
            val added = level.addFreshEntity(tile)
            lateTile = added to tile.physicalCollisionEnabled
            tile.discard()
        }
    }

    /**
     * 第二段：確認第一段那張牌載入時符合當下的有效設定、讀完設定後關閉碰撞，以及讀完設定後新放的牌關閉碰撞。
     *
     * 那張牌可能在讀設定前、讀完設定但存檔還沒就緒時，或存檔就緒後才載入；准入階段無法區分前兩者，所以以載入當下的有效設定判斷。
     *
     * @param server 目前伺服器。
     * @param world 這一段的存檔服務。
     * @param expected 第一段記下的牌。
     */
    fun AutotestServerContext.verify(server: MinecraftServer, world: WorldEntryServices, expected: UUID?) {
        check("The reloaded server config disables physical collision", !world.configState.current.mahjongTilePhysicalCollisionEnabled)
        check("The first phase recorded a tile", expected != null)
        val load = recordedTileLoad
        val coverage = when (load?.second) {
            true -> "loaded before the config was read; covers reapplying the config to loaded tiles at startup"
            false -> "loaded after the config was read; reapplying the config to loaded tiles at startup is not covered by this run"
            null -> "never loaded"
        }
        check(
            name = "The recorded tile loads with the collision of the config in effect at that moment",
            passed = load != null && load.third == load.second,
            detail = "loaded while ${load?.first}, config collision ${load?.second}, tile collision ${load?.third}; $coverage",
        )
        val tile = expected?.let { server.overworld().getEntity(it) } as? MahjongTileEntity
        check("The recorded tile has no physical collision after the config is applied", tile != null && !tile.physicalCollisionEnabled, "$tile")
        check("A tile added after the config was read but before the world was ready has no physical collision", lateTile == (true to false), "$lateTile")
    }

    private companion object {
        /** 設定檔中開啟物理碰撞的那一行。 */
        const val ENABLED = "physical-collision-enabled = true"

        /** 設定檔中關閉物理碰撞的那一行。 */
        const val DISABLED = "physical-collision-enabled = false"
    }
}
