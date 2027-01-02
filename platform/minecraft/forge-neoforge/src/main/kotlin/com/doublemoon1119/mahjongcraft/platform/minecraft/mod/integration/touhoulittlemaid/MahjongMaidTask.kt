package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMaidTaskKeys
import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds
import com.github.tartaricacid.touhoulittlemaid.util.SoundUtil
import com.mojang.datafixers.util.Pair
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.ai.behavior.BehaviorControl
import net.minecraft.world.item.ItemStack

/** 麻將工作模式：女僕在工作範圍內找等人的麻將桌坐下打牌，找不到時照常閒晃。入座由 [MahjongSeatBehavior] 處理。 */
internal class MahjongMaidTask : IMaidTask {
    override fun getUid(): Identifier = ID

    override fun getName(): MutableComponent = Component.translatable(MinecraftMaidTaskKeys.NAME)

    override fun getDescription(maid: EntityMaid): MutableList<String> = mutableListOf(MinecraftMaidTaskKeys.DESCRIPTION)

    override fun getIcon(): ItemStack = ItemStack(ModItems.MAHJONG_TILE)

    override fun getAmbientSound(maid: EntityMaid): SoundEvent? = TouhouLittleMaidIntegration.calls.call(null) { SoundUtil.environmentSound(maid, InitSounds.MAID_IDLE.get(), AMBIENT_PROBABILITY) }

    override fun createBrainTasks(maid: EntityMaid): MutableList<Pair<Int, BehaviorControl<in EntityMaid>>> = mutableListOf()

    private companion object {
        /** 工作模式的 ID。 */
        val ID: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "mahjong")

        /** 播放環境語音的機率，與車萬女僕的其他工作模式相同。 */
        const val AMBIENT_PROBABILITY = 0.5f
    }
}
