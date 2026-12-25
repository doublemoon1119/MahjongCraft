package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.di

import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.step.ResolvedWinContinuation
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.di.WorldScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftPresentationRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldStopTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeExtensionRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.testLoaderModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.metadata.RuntimeMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character.AiSeatPlacementService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.PlayerConnectionLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldScopeSource
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.Test

/** 驗證與載入器無關的 Koin 模組只需載入器補上少數定義。 */
class LoaderNeutralModuleTest {
    /** 每個測試結束後清除全域 Koin 容器。 */
    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    /**
     * 與載入器無關的 server 與 client 模組，只要再提供載入器資訊、擴充失敗判斷、方塊使用攔截與光影陰影判斷就能組出完整服務；
     * 每個存檔的服務在存檔 scope 中建立。
     */
    @Test
    fun `loader neutral graphs only need loader bindings`() {
        val koin = startKoin {
            allowOverride(false)
            modules(modServerModule, modClientModule, testLoaderModule)
        }.koin

        val source = WorldScopeSource(WorldRuntimeTestSupport.server())
        source.completeWinRoundContinuation(
            resolution = object : WinRoundContinuationResolution {
                override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): ResolvedWinContinuation = ResolvedWinContinuation(directive = WinRoundDirective.EndRound, wonTileAreaId = null)
            },
        )
        // 開存檔流程在建立服務之前一定提供這次存檔的停止時限。
        source.prepare(WorldStopTimings::class, WorldStopTimings())
        val world = koin.createScope<WorldScope>(scopeId = "loader-neutral", source = source)
        world.get<GameFlowCoordinator>()
        world.get<MahjongTableRoomService>()
        world.get<PlayerConnectionLifecycleService>()
        world.get<AiSeatPlacementService>()
        world.get<WorldEntryServices>()
        koin.get<CoreExtensionRegistries>()
        koin.get<MinecraftPresentationRegistries>()
        koin.get<RuntimeMetadata>()
        koin.get<MinecraftEnvironment>()
        koin.get<ClientMahjongStateStore>()
        koin.get<MahjongClientConfigStore>()
        koin.get<NativeExtensionRegistries>()
    }
}
