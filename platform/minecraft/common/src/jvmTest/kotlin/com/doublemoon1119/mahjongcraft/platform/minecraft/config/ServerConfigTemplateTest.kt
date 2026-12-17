package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 第一次開服時寫出的伺服器設定範本。 */
class ServerConfigTemplateTest {
    /** 範本能被讀取，且每個值都等於程式的預設值。 */
    @Test
    fun `bundled template decodes to the default config`() {
        val template = assertNotNull(javaClass.getResource(TEMPLATE_RESOURCE), "Missing $TEMPLATE_RESOURCE").readText()

        assertEquals(MinecraftServerConfig(), MinecraftServerConfigTomlCodec().decode(template))
    }

    private companion object {
        /** 範本在 jar 中的路徑。 */
        const val TEMPLATE_RESOURCE = "/mahjongcraft/server-config-default.toml"
    }
}
