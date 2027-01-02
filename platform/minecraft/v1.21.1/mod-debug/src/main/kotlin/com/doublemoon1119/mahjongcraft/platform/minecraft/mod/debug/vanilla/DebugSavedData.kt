package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.GameRules
import java.nio.file.Path

/**
 * 讀取一份壓縮的 NBT 存檔檔案，例如世界 `data` 資料夾中的持久化資料。
 *
 * @param file 檔案路徑。
 * @return 檔案的根 NBT。
 */
fun readCompressedNbtFile(file: Path): CompoundTag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())

/**
 * 開服時出生點周圍載入完成、而且開服後持續載入的區塊半徑，以區塊為單位。
 *
 * 這個版本由遊戲規則 `spawnChunkRadius` 決定。
 *
 * @param server 目前伺服器。
 * @return 區塊半徑。
 */
fun spawnChunkRadius(server: MinecraftServer): Int = server.gameRules.getInt(GameRules.RULE_SPAWN_CHUNK_RADIUS)

/**
 * 讓 [spawnChunkRadius] 範圍的區塊持續載入，下次開服時也在開服前載入。
 *
 * 這個版本的原版本來就是這樣，不需要做任何事。
 *
 * @param server 目前伺服器。
 */
@Suppress("UnusedParameter") // 與其他版本的同名函式保持相同參數。
fun keepSpawnChunksLoaded(server: MinecraftServer) = Unit
