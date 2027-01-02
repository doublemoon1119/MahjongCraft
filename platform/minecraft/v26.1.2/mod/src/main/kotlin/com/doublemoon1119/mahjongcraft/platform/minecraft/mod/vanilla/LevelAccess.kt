package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSource
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.server.TickTask
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.players.NameAndId
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Relative
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.LevelHeightAccessor
import java.util.UUID

/** 世界中可以放置方塊的最低高度。 */
val LevelHeightAccessor.lowestBlockY: Int get() = minY

/** 世界中可以放置方塊的高度上限，不含這個高度本身。 */
val LevelHeightAccessor.blockYLimit: Int get() = maxY + 1

/** 登記項目自己的識別碼，例如維度的識別碼。 */
val ResourceKey<*>.keyId: Identifier get() = identifier()

/** 玩家所在的伺服器。 */
val ServerPlayer.gameServer: MinecraftServer get() = server

/** 玩家目前所在的世界。 */
val ServerPlayer.serverWorld: ServerLevel get() = level()

/** 玩家是否為開啟這個單人世界的人。 */
val ServerPlayer.ownsSingleplayerWorld: Boolean get() = level().server.isSingleplayerOwner(NameAndId(gameProfile))

/**
 * 把區塊座標合併成原版用來查詢的一個數字。
 *
 * @param x 區塊 X 座標。
 * @param z 區塊 Z 座標。
 * @return 合併後的數字。
 */
fun packChunkPos(x: Int, z: Int): Long = ChunkPos.pack(x, z)

/**
 * 把實體直接放到新位置，畫面不會從原來的位置滑過去。
 *
 * @param x X 座標。
 * @param y Y 座標。
 * @param z Z 座標。
 * @param yRot 水平角度。
 * @param xRot 垂直角度。
 */
fun Entity.placeAt(x: Double, y: Double, z: Double, yRot: Float, xRot: Float) = snapTo(x, y, z, yRot, xRot)

/** 把實體目前的準確位置送給所有看得到它的玩家。需要在伺服器上呼叫。 */
fun Entity.broadcastExactPosition() {
    val chunkSource = (level() as ServerLevel).chunkSource
    chunkSource.sendToTrackingPlayersAndSelf(this, ClientboundEntityPositionSyncPacket.of(this))
}

/** 實體帶有的標籤，也就是原版 `/tag` 指令管理的文字。 */
val Entity.commandTags: Set<String> get() = entityTags()

/**
 * 把工作排到伺服器主執行緒。
 *
 * @param task 要執行的工作。
 */
fun MinecraftServer.enqueueTickTask(task: () -> Unit) = schedule(TickTask(tickCount, task))

/**
 * 伺服器記住的玩家名稱。
 *
 * @param playerId 玩家識別碼。
 * @return 名稱。伺服器沒有這位玩家的紀錄時為 null。
 */
fun MinecraftServer.cachedPlayerName(playerId: UUID): String? = services().nameToIdCache().get(playerId).orElse(null)?.name()

/**
 * 方塊所在的區塊位置。
 *
 * @param pos 方塊位置。
 * @return 區塊位置。
 */
fun chunkPosOf(pos: BlockPos): ChunkPos = ChunkPos.containing(pos)

/** 其他實體是否會被這個實體擋住，例如船與界伏蚌。 */
val Entity.isSolidObstacle: Boolean get() = canBeCollidedWith(null)

/**
 * 讓這個實體騎乘 [vehicle]，不檢查座位是否已滿，也不檢查剛下車的等待時間。
 *
 * @param vehicle 要騎乘的實體。
 * @return 成功騎乘時為 true。
 */
fun Entity.rideForced(vehicle: Entity): Boolean = startRiding(vehicle, true, true)

/**
 * 把玩家傳送到指定世界的位置，並讓視角回到玩家自己。
 *
 * @param world 目的世界。
 * @param x X 座標。
 * @param y Y 座標。
 * @param z Z 座標。
 * @param yaw 水平角度。
 * @param pitch 垂直角度。
 */
fun ServerPlayer.sendTo(
    world: ServerLevel,
    x: Double,
    y: Double,
    z: Double,
    yaw: Float,
    pitch: Float,
) {
    teleportTo(world, x, y, z, emptySet<Relative>(), yaw, pitch, true)
}

/**
 * 依識別碼取得音效。
 *
 * @param id 音效識別碼。
 * @return 已登記的音效，沒有登記時為 null。
 */
fun registeredSound(id: Identifier): SoundEvent? = BuiltInRegistries.SOUND_EVENT.getValue(id)

/** 目前執行中的 Minecraft 版本名稱。 */
val runningMinecraftVersion: String get() = SharedConstants.getCurrentVersion().name()

/** 送往這位玩家的訊息來源。 */
val ServerPlayer.messageReceiver: CommandSource get() = commandSource()
