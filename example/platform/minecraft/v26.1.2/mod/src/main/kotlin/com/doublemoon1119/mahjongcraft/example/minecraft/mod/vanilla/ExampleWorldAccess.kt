package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.core.Rotations
import net.minecraft.core.UUIDUtil
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.permissions.Permission
import net.minecraft.server.permissions.PermissionLevel
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelHeightAccessor
import net.minecraft.world.level.gamerules.GameRules
import java.util.UUID

/** 世界是否允許實體掉落物品。用戶端不知道這個規則，回傳 false。 */
val Level.dropsEntityItems: Boolean get() = (this as? ServerLevel)?.gameRules?.get(GameRules.ENTITY_DROPS) == true

/**
 * 建立還沒加入世界的實體。
 *
 * @param world 實體所在的世界。
 * @return 建立的實體，無法建立時為 null。
 */
fun <T : Entity> EntityType<T>.createDetached(world: Level): T? = create(world, EntitySpawnReason.MOB_SUMMONED)

/** 寫入 UUID。 */
fun CompoundTag.writeUuid(key: String, value: UUID) = store(key, UUIDUtil.CODEC, value)

/** 讀取 UUID，沒有或格式不對時為 null。 */
fun CompoundTag.readUuid(key: String): UUID? = read(key, UUIDUtil.CODEC).orElse(null)

/**
 * 把實體放到指定位置與朝向，不做移動補間。
 *
 * @param x 水平位置。
 * @param y 垂直位置。
 * @param z 水平位置。
 * @param yRot 水平朝向。
 * @param xRot 俯仰角。
 */
fun Entity.placeAt(x: Double, y: Double, z: Double, yRot: Float, xRot: Float) = snapTo(x, y, z, yRot, xRot)

/** 實體是否擋住其他實體的移動。 */
val Entity.isSolidObstacle: Boolean get() = canBeCollidedWith(null)

/**
 * 強制坐上載具，不受座位數或乘坐條件限制。
 *
 * @param vehicle 要坐上的載具。
 * @return 坐上時為 true。
 */
fun Entity.rideForced(vehicle: Entity): Boolean = startRiding(vehicle, true, true)

/**
 * 已處理這次互動，並播放揮手動作。
 *
 * @param isClientSide 目前是否在用戶端。
 * @return 互動結果。
 */
fun handledInteraction(isClientSide: Boolean): InteractionResult = if (isClientSide) InteractionResult.SUCCESS else InteractionResult.SUCCESS_SERVER

/** 登記鍵的識別碼。 */
val ResourceKey<*>.keyId: Identifier get() = identifier()

/** 世界最低的方塊高度。 */
val LevelHeightAccessor.lowestBlockY: Int get() = minY

/** 世界最高的方塊高度加一。 */
val LevelHeightAccessor.blockYLimit: Int get() = maxY + 1

/** 以原版的格式寫入一組旋轉角度。 */
fun CompoundTag.writeRotations(key: String, rotations: Rotations) = store(key, Rotations.CODEC, rotations)

/** 讀取文字，沒有時為空字串。 */
fun CompoundTag.readString(key: String): String = getStringOr(key, "")

/** 玩家是否至少有指定的操作等級。 */
fun ServerPlayer.hasOperatorLevel(level: Int): Boolean = permissions().hasPermission(Permission.HasCommandLevel(PermissionLevel.byId(level)))

/** 滑鼠指向時顯示文字。 */
fun showTextOnHover(text: Component): HoverEvent = HoverEvent.ShowText(text)
