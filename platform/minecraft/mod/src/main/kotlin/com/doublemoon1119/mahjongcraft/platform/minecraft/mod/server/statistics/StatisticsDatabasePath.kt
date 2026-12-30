package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

/**
 * 由目前伺服器存檔根目錄決定唯一的對局數據資料庫位置。
 *
 * 例如單人世界存於 `.minecraft/saves/MahjongWorld/mahjongcraft/statistics.sqlite`。同一存檔的所有玩家與維度共用這份資料庫。
 */
object StatisticsDatabasePath {
    /**
     * 取得這個伺服器的對局數據資料庫位置。
     *
     * @param server Minecraft 伺服器。
     * @return 該存檔共用的對局數據 SQLite 路徑。
     */
    fun resolve(server: MinecraftServer): Path = resolve(server.getWorldPath(LevelResource.ROOT))

    /**
     * 由存檔根目錄取得對局數據資料庫位置。
     *
     * @param saveRoot 世界存檔根目錄。
     * @return 對局數據 SQLite 路徑。
     */
    internal fun resolve(saveRoot: Path): Path = saveRoot.resolve("mahjongcraft").resolve("statistics.sqlite")

    /** 資料庫相對於世界存檔目錄的路徑，供提示玩家與記錄使用。 */
    internal val displayPath: String get() = resolve(Path.of("")).invariantSeparatorsPathString
}
