package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.ModBlockRegistration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.TableStatusInteraction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.ModItemGroups
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.ModItemRegistration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.metadata.RuntimeMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement.ModAchievements
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.InGameCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomConfigCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldCommandLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin.TableAdminCommand
import org.koin.core.Koin

/**
 * 與載入器無關的 mod 初始化流程：註冊內容、掛上伺服器事件、網路接收器與指令。
 *
 * 載入器進入點先安裝自己的收送方式、啟動 Koin 並完成擴充登記，再呼叫 [initialize]。
 * 擴充登記必須早於這裡的內容註冊，擴充提供的座位等內容才能被本體使用。
 *
 * @property koin 目前執行環境的依賴容器。
 * @property events 載入器提供的伺服器事件。
 * @property registrar 載入器提供的內容註冊方式。
 */
class MahjongCraftBootstrap(
    private val koin: Koin,
    private val events: ServerEvents,
    private val registrar: ModRegistrar,
) {
    /** 初始化、伺服器生命週期與命令處理的記錄器。 */
    private val logger = mahjongCraftLogger(MahjongCraftBootstrap::class)

    /**
     * 註冊所有內容、程序層的事件路由、網路接收器與指令樹。
     *
     * - 伺服器端服務不在這裡取得；每次開啟存檔時由 [WorldRuntimeLifecycle] 建立 WorldRuntime。
     * - 依序安裝存檔生命週期（含事件與封包路由）、正式指令的回呼，最後初始化開發工具；同一個載入器事件依這個順序呼叫。
     *
     * @param developmentTools 開發環境找到的開發工具。正式環境為空。
     */
    fun initialize(developmentTools: List<MahjongCraftDevelopmentEntrypoint>) {
        ModItemRegistration.register(registrar)
        ModSounds.register(registrar)
        ModEntities.register(registrar)
        ModAchievements.register(registrar)
        val holder = koin.get<WorldRuntimeHolder>()
        MahjongTables.install { level -> holder.findOwnedBy(level.server)?.let(::RuntimeMahjongTableWorld) }
        MahjongTables.installStatusPanelClick(TableStatusInteraction::click)
        MahjongRooms.installAdmission { entity -> entity.level().server?.let { holder.find(it, WorldEntryKind.BUSINESS) } != null }
        ModBlockRegistration.register(registrar = registrar, sitOnStool = { level, pos, player ->
            holder.find(level.server, WorldEntryKind.BUSINESS)?.services?.stoolSeatService?.sit(level, pos, player)
        })
        ModItemGroups.register(registrar)

        WorldRuntimeLifecycle(koin = koin, developmentTools = developmentTools).install(events)

        val commands = WorldCommandLookup(holder)
        ServerConfigCommand.register(events, commands.select { it.services.configCommand })
        HistoryCommand.register(events, commands.select { it.services.historyCommand })
        RoomCommand.register(events, commands.select { it.services.roomCommand })
        RoomConfigCommand.register(events, commands.select { it.services.roomConfigCommand })
        TableAdminCommand.register(events, commands.select { it.services.tableAdminCommand })
        InGameCommand.register(events, commands.select { it.services.inGameCommand })
        developmentTools.forEach { it.initialize(koin, events) }

        logger.info(koin.get<RuntimeMetadata>().initializationMessage())
    }
}
