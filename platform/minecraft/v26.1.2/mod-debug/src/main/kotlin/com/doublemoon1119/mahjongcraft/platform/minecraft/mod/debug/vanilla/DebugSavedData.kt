package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.chunkPosOf
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.server.MinecraftServer
import java.nio.file.Path

/**
 * 讀取一份壓縮的 NBT 存檔檔案，例如世界 `data` 資料夾中的持久化資料。
 *
 * @param file 檔案路徑。
 * @return 檔案的根 NBT。
 */
fun readCompressedNbtFile(file: Path): CompoundTag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())

/** [keepSpawnChunksLoaded] 載入的區塊半徑，與 1.21.1 的預設值相同。 */
private const val FORCED_SPAWN_RADIUS = 2

/**
 * 開服時出生點周圍載入完成、而且開服後持續載入的區塊半徑，以區塊為單位。
 *
 * 這個版本沒有持續載入的出生點區塊，由 [keepSpawnChunksLoaded] 強制載入。
 *
 * @param server 目前伺服器。
 * @return 區塊半徑。
 */
@Suppress("UnusedParameter") // 與其他版本的同名函式保持相同參數。
fun spawnChunkRadius(server: MinecraftServer): Int = FORCED_SPAWN_RADIUS

/**
 * 讓 [spawnChunkRadius] 範圍的區塊持續載入，下次開服時也在開服前載入。
 *
 * 強制載入的區塊寫進存檔，原版在開服前載入它們。
 *
 * @param server 目前伺服器。
 */
fun keepSpawnChunksLoaded(server: MinecraftServer) {
    val level = server.overworld()
    val spawn = chunkPosOf(level.spawnPosition)
    for (x in spawn.x - FORCED_SPAWN_RADIUS..spawn.x + FORCED_SPAWN_RADIUS) {
        for (z in spawn.z - FORCED_SPAWN_RADIUS..spawn.z + FORCED_SPAWN_RADIUS) level.setChunkForced(x, z, true)
    }
}
