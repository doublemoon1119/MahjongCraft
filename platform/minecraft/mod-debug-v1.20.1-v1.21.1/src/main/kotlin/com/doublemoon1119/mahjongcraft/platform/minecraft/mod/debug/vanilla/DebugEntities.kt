package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.vehicle.Boat
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3

/** 實體寫入存檔的資料，不含種類。 */
fun Entity.savedData(): CompoundTag = saveWithoutId(CompoundTag())

/** 以存檔的資料設定實體，像從存檔載入一樣。 */
fun Entity.loadSavedData(data: CompoundTag) = load(data)

/** 在指定位置建立一艘還沒加入世界的橡木船。 */
fun newBoat(level: Level, x: Double, y: Double, z: Double): Entity = Boat(level, x, y, z)

/** 依識別碼取得物品，沒有登記時是空氣。 */
fun registeredItem(id: Identifier): Item = BuiltInRegistries.ITEM.get(id)

/** 依識別碼取得方塊，沒有登記時是空氣。 */
fun registeredBlock(id: Identifier): Block = BuiltInRegistries.BLOCK.get(id)

/** 目前載入的所有物品標籤。 */
fun loadedItemTags(): Set<Identifier> = BuiltInRegistries.ITEM.tagNames.toList().map { it.location }.toSet()

/**
 * 這一格需要材料，卻沒有物品能放入。
 *
 * - 有形配方的空格不算材料。
 * - Forge 會把空標籤顯示成屏障方塊，所以屏障不算能放入的物品。
 */
val Ingredient.acceptsNothing: Boolean get() = !isEmpty && items.none { !it.`is`(Items.BARRIER) }

/**
 * 換成指定操作等級的指令來源。
 *
 * @param level 操作等級，0 為一般玩家。
 */
fun CommandSourceStack.atOperatorLevel(level: Int): CommandSourceStack = withPermission(level)

/** 太陽在一天中的位置，0 為正午，0.5 為午夜。 */
val ServerLevel.sunPosition: Float get() = getTimeOfDay(1f)

/** 世界的重生點。 */
val ServerLevel.spawnPosition: BlockPos get() = sharedSpawnPos

/** 最接近這個方向的軸向。 */
fun nearestDirection(x: Double, y: Double, z: Double): Direction = Direction.getNearest(x, y, z)

/**
 * 建立不屬於任何實體的指令來源，位置在世界原點。
 *
 * @param source 接收指令回覆的一方。
 * @param level 所在的世界。
 * @param operatorLevel 操作等級，0 為一般玩家。
 * @param name 顯示的名稱。
 */
fun newCommandSource(source: CommandSource, level: ServerLevel, operatorLevel: Int, name: String): CommandSourceStack = CommandSourceStack(source, Vec3.ZERO, Vec2.ZERO, level, operatorLevel, name, Component.literal(name), level.server, null)
