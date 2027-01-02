package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.shownText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.Block
import snownee.jade.api.BlockAccessor
import snownee.jade.api.EntityAccessor
import snownee.jade.api.IBlockComponentProvider
import snownee.jade.api.IEntityComponentProvider
import snownee.jade.api.ITooltip
import snownee.jade.api.IWailaClientRegistration
import snownee.jade.api.IWailaPlugin
import snownee.jade.api.WailaPlugin
import snownee.jade.api.config.IPluginConfig

/**
 * 記錄 Jade 提示框的內容到 [AutotestJadeTooltip]，讓自動測試檢查玩家實際看到的文字。
 *
 * 排在其他資訊之後執行，讀到的是其他模組已經加入的全部文字。只有開發執行載入 Jade 時才會載入這個類別。
 */
@WailaPlugin
class AutotestJadePlugin : IWailaPlugin {
    override fun registerClient(registration: IWailaClientRegistration) {
        registration.registerBlockComponent(BlockRecorder, Block::class.java)
        registration.registerEntityComponent(EntityRecorder, Entity::class.java)
    }

    /** 記錄方塊的提示框。 */
    private object BlockRecorder : IBlockComponentProvider {
        override fun getUid(): Identifier = resourceId(MinecraftModMetadata.MOD_ID, "autotest_block")
        override fun isRequired(): Boolean = true
        override fun getDefaultPriority(): Int = LAST
        override fun appendTooltip(tooltip: ITooltip, accessor: BlockAccessor, config: IPluginConfig) = AutotestJadeTooltip.record(target = accessor.position, text = tooltip.shownText)
    }

    /** 記錄實體的提示框。 */
    private object EntityRecorder : IEntityComponentProvider {
        override fun getUid(): Identifier = resourceId(MinecraftModMetadata.MOD_ID, "autotest_entity")
        override fun isRequired(): Boolean = true
        override fun getDefaultPriority(): Int = LAST
        override fun appendTooltip(tooltip: ITooltip, accessor: EntityAccessor, config: IPluginConfig) = AutotestJadeTooltip.record(target = accessor.entity, text = tooltip.shownText)
    }

    private companion object {
        /** 排在 Jade 自己與其他模組的資訊之後。 */
        const val LAST = 100_000
    }
}
