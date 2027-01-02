package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.jade.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.objectinfo.ClientObjectInfo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.OptionalModCalls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import org.koin.core.context.GlobalContext
import snownee.jade.api.BlockAccessor
import snownee.jade.api.EntityAccessor
import snownee.jade.api.IBlockComponentProvider
import snownee.jade.api.IEntityComponentProvider
import snownee.jade.api.ITooltip
import snownee.jade.api.IWailaClientRegistration
import snownee.jade.api.WailaPlugin
import snownee.jade.api.config.IPluginConfig

/**
 * Jade 的整合：準星指到麻將物件時顯示 [ClientObjectInfo] 的資訊。
 *
 * - 只有 Jade 會載入這個類別：Fabric 經由 `jade` 進入點，Forge 與 NeoForge 依 [WailaPlugin] 標註。
 * - 只使用用戶端已知的資料，不登記伺服器端的資料提供者。
 */
@WailaPlugin
class MahjongCraftJadePlugin : TargetHidingPlugin() {
    /**
     * 登記各物件的資訊。
     *
     * @param registration Jade 的用戶端登記入口。
     */
    override fun registerObjectInfo(registration: IWailaClientRegistration) = CALLS.call(Unit) {
        listOf(TABLE_ID, TILE_ID, SCORING_STICK_ID, BOT_ID).forEach(registration::markAsClientFeature)
        registration.registerBlockComponent(TableProvider, MahjongTableBlock::class.java)
        registration.registerEntityComponent(EntityProvider(TILE_ID) { info, entity -> (entity as? MahjongTileEntity)?.let(info::tile) }, MahjongTileEntity::class.java)
        registration.registerEntityComponent(EntityProvider(TILE_ID) { info, entity -> (entity as? TablePropTileEntity)?.let(info::tablePropTile) }, TablePropTileEntity::class.java)
        registration.registerEntityComponent(EntityProvider(SCORING_STICK_ID) { info, entity -> (entity as? MahjongScoringStickEntity)?.let(info::scoringStick) }, MahjongScoringStickEntity::class.java)
        registration.registerEntityComponent(EntityProvider(BOT_ID) { info, entity -> (entity as? MahjongBotEntity)?.let(info::bot) }, MahjongBotEntity::class.java)
    }

    override fun hideEntityTypes(hide: (EntityType<*>) -> Unit) = CALLS.call(Unit) { hiddenEntityTypes().forEach(hide) }

    /** 牌桌的資訊。 */
    private object TableProvider : IBlockComponentProvider {
        override fun getUid(): Identifier = TABLE_ID

        override fun appendTooltip(tooltip: ITooltip, accessor: BlockAccessor, config: IPluginConfig) {
            CALLS.call(Unit) {
                objectInfo().table(level = accessor.level, pos = accessor.position, state = accessor.blockState).forEach { tooltip.add(it) }
            }
        }
    }

    /**
     * 一種實體的一行資訊。
     *
     * @property id Jade 設定中的開關 ID。
     * @property line 組成要顯示的文字，沒有內容時為 `null`。
     */
    private class EntityProvider(
        private val id: Identifier,
        private val line: (ClientObjectInfo, Entity) -> Component?,
    ) : IEntityComponentProvider {
        override fun getUid(): Identifier = id

        override fun appendTooltip(tooltip: ITooltip, accessor: EntityAccessor, config: IPluginConfig) {
            CALLS.call(Unit) {
                val text = line(objectInfo(), accessor.entity)
                if (text != null) tooltip.add(text)
            }
        }
    }

    companion object {
        /** Jade 出錯，或改掉我們用到的類別或方法時停用整合。 */
        private val CALLS = OptionalModCalls("Jade", mahjongCraftLogger(MahjongCraftJadePlugin::class)) { GlobalContext.getOrNull()?.get<LoaderPlatform>()?.versionOf("jade") }

        /** 牌桌資訊的開關 ID。 */
        val TABLE_ID: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "table")

        /** 麻將牌與桌面展示牌資訊的開關 ID。 */
        val TILE_ID: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "tile")

        /** 點棒資訊的開關 ID。 */
        val SCORING_STICK_ID: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "scoring_stick")

        /** 麻將機器人資訊的開關 ID。 */
        val BOT_ID: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "bot")

        /** 取得物件資訊。用戶端啟動完成後才會被呼叫。 */
        private fun objectInfo(): ClientObjectInfo = GlobalContext.get().get()

        /** 浮空文字、演出面板與看不見的實體：指到時跳出提示框沒有意義，還會擋住畫面。 */
        private fun hiddenEntityTypes(): List<EntityType<*>> = listOf(
            ModEntities.mahjongLobbyInfo,
            ModEntities.mahjongRoundInfo,
            ModEntities.mahjongTableStatus,
            ModEntities.mahjongPlayerInfo,
            ModEntities.mahjongStoolSeat,
            ModEntities.mahjongSoundTimeline,
            ModEntities.diceRollPresentation,
            ModEntities.winCelebrationEffect,
            ModEntities.winCelebrationShowcase,
            ModEntities.winSettlementPresentation,
            ModEntities.exhaustiveDrawSettlementPresentation,
            ModEntities.matchSettlementPresentation,
            ModEntities.mahjongTileSelectionConfirm,
        )
    }
}
