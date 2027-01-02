package com.doublemoon1119.mahjongcraft.example.fabric

import com.doublemoon1119.mahjongcraft.example.minecraft.mod.client.ExampleRenderers
import net.fabricmc.api.ClientModInitializer
import org.slf4j.LoggerFactory

/** 只在客戶端載入的範例入口，與專用伺服器的啟動流程分開。 */
class ExampleModClient : ClientModInitializer {
    /** 記錄客戶端入口的載入狀態。 */
    private val logger = LoggerFactory.getLogger(ExampleModClient::class.java)

    /** 在客戶端以 Fabric 的方式登記範例 renderer，不從伺服器入口載入繪圖類別。 */
    override fun onInitializeClient() {
        ExampleRenderers.register(FabricRendererRegistrar)
        logger.info("Example client initialized")
    }
}
