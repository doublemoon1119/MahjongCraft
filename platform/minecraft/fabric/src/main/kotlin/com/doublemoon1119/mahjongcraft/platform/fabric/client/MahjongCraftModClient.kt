package com.doublemoon1119.mahjongcraft.platform.fabric.client

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.fabric.client.loader.FabricBakedModelLookup
import com.doublemoon1119.mahjongcraft.platform.fabric.client.loader.FabricClientConnectionVersionCheck
import com.doublemoon1119.mahjongcraft.platform.fabric.client.loader.FabricClientEvents
import com.doublemoon1119.mahjongcraft.platform.fabric.client.loader.FabricClientPacketTransport
import com.doublemoon1119.mahjongcraft.platform.fabric.client.loader.FabricClientRegistrar
import com.doublemoon1119.mahjongcraft.platform.fabric.loader.FabricExtensionDiscovery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.bootstrap.MahjongCraftClientBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.extension.NativeMahjongClientExtensionBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ReportedClientVersion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import net.fabricmc.api.ClientModInitializer
import org.koin.core.context.GlobalContext

/** Fabric client 初始化入口。安裝 Fabric 實作、登記預覽擴充後交給 [MahjongCraftClientBootstrap]。 */
class MahjongCraftModClient : ClientModInitializer {
    /** Fabric client 初始化的記錄器。 */
    private val logger = mahjongCraftLogger(MahjongCraftModClient::class)

    override fun onInitializeClient() {
        ClientModPackets.install(FabricClientPacketTransport)
        ClientModels.install(FabricBakedModelLookup)
        val koin = GlobalContext.get()
        FabricClientConnectionVersionCheck.register(koin.get<ReportedClientVersion>())
        NativeMahjongClientExtensionBootstrap.registerAndReport(koin, FabricExtensionDiscovery.discoverClient(koin.get<ExtensionFailurePolicy>()), logger)
        MahjongCraftClientBootstrap(koin = koin, events = FabricClientEvents, registrar = FabricClientRegistrar).initialize()
    }
}
