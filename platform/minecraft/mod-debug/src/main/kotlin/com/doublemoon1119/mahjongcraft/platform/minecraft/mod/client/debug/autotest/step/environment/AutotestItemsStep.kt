package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.registeredItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.ModItemTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block

/** 把本 mod 的每個物品放進快捷欄截圖，並放下各種麻將桌與凳子截圖，檢查它們用對應工具挖得快、挖得掉，並且在各自的物品標籤裡。 */
internal object AutotestItemsStep : AutotestStep {
    override val id: String = "items"

    override suspend fun run(context: AutotestContext) {
        val itemIds = BuiltInRegistries.ITEM.keySet().filter { it.namespace == MinecraftModMetadata.MOD_ID }.map { it.toString() }.sorted()
        context.check("Mod items are registered", itemIds.isNotEmpty(), "${itemIds.size} items")
        if (!context.teleport(x = 0.5, y = -60.0, z = -3.5, yaw = 0f, pitch = 20f)) return
        val player = checkNotNull(context.client.player)
        itemIds.chunked(HOTBAR_SIZE).forEachIndexed { page, ids ->
            if (!context.clearInventory()) return
            if (!ids.all { context.runCheckedCommand("give @s $it") }) return
            val received = context.waitUntil { hotbarItemIds(player) == ids }
            if (!context.check("Hotbar page ${page + 1} holds its items", received, hotbarItemIds(player).joinToString())) return
            context.screenshot("hotbar-${page + 1}")
        }
        if (!context.clearInventory()) return
        if (!BLOCKS.all { placed -> context.runCheckedCommand("setblock ${placed.position} ${MinecraftModMetadata.MOD_ID}:${placed.block}") }) return
        val placed = context.waitUntil {
            BLOCKS.all { placed ->
                val state = context.client.level?.getBlockState(placed.blockPos)
                state != null && BuiltInRegistries.BLOCK.getKey(state.block).path == placed.block
            }
        }
        if (!context.check("Tables and stools are placed", placed)) return
        context.screenshot("blocks")
        BLOCKS.forEach { placed ->
            checkTool(context, placed)
            val inTag = context.onServer { ItemStack(registeredItem(resourceId(MinecraftModMetadata.MOD_ID, placed.block))).`is`(placed.itemTag) }
            context.check("${placed.block} is in ${placed.itemTag.location}", inTag)
        }
    }

    /**
     * 檢查方塊的對應工具挖得比空手快，而且挖掉後會掉出方塊本身。沒有對應工具的方塊不檢查。
     *
     * @param context 自動測試環境。
     * @param placed 放下的方塊。
     */
    private suspend fun checkTool(context: AutotestContext, placed: PlacedBlock) {
        val toolItem = placed.tool ?: return
        val result = context.onServer { server ->
            val level = server.overworld()
            val state = level.getBlockState(placed.blockPos)
            val tool = ItemStack(toolItem)
            val drops = Block.getDrops(state, level, placed.blockPos, level.getBlockEntity(placed.blockPos), null, tool)
            ToolResult(
                correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state),
                faster = tool.getDestroySpeed(state) > 1f,
                drops = drops.map { BuiltInRegistries.ITEM.getKey(it.item).path },
            )
        }
        context.check("${placed.block} counts the tool as correct", result.correct)
        context.check("${placed.block} is mined faster with the tool", result.faster)
        context.check("${placed.block} drops itself when mined with the tool", placed.block in result.drops, result.drops.joinToString())
    }

    /**
     * 用工具挖方塊的結果。
     *
     * @property correct 方塊需要正確工具才會掉落時，這個工具是否算正確工具。不需要時為 `true`。
     * @property faster 用這個工具是否挖得比空手快。
     * @property drops 挖掉後掉落的物品名稱。
     */
    private data class ToolResult(val correct: Boolean, val faster: Boolean, val drops: List<String>)

    /**
     * 快捷欄中非空格子的物品識別碼，依格子順序。
     *
     * @param player 本機玩家。
     * @return 物品識別碼。
     */
    private fun hotbarItemIds(player: Player): List<String> = (0 until HOTBAR_SIZE).map(player.inventory::getItem)
        .filterNot(ItemStack::isEmpty)
        .map { BuiltInRegistries.ITEM.getKey(it.item).toString() }

    /** 快捷欄的格數。 */
    private const val HOTBAR_SIZE = 9

    /**
     * 放下的方塊。
     *
     * @property position 指令用的座標。
     * @property block 方塊名稱。
     * @property tool 挖得最快的工具。一下就挖掉、不需要工具時為 null。
     * @property itemTag 方塊物品所屬的物品標籤。
     */
    private data class PlacedBlock(val position: String, val block: String, val tool: Item?, val itemTag: TagKey<Item>) {
        /** [position] 的方塊座標。 */
        val blockPos: BlockPos get() = position.split(' ').map(String::toInt).let { (x, y, z) -> BlockPos(x, y, z) }
    }

    /** 放下的方塊。 */
    private val BLOCKS = listOf(
        PlacedBlock("-3 -60 3", "wooden_mahjong_table", Items.DIAMOND_AXE, ModItemTags.MAHJONG_TABLES),
        PlacedBlock("3 -60 3", "concrete_mahjong_table", Items.DIAMOND_PICKAXE, ModItemTags.MAHJONG_TABLES),
        PlacedBlock("-1 -60 1", "wooden_mahjong_stool", null, ModItemTags.MAHJONG_STOOLS),
        PlacedBlock("1 -60 1", "plastic_mahjong_stool", null, ModItemTags.MAHJONG_STOOLS),
    )
}
