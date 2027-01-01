package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 第一次開服時寫出的伺服器設定範本。 */
class ServerConfigTemplateTest {
    /** 範本能被讀取，且每個值都等於程式的預設值。 */
    @Test
    fun `bundled template decodes to the default config`() {
        assertEquals(MinecraftServerConfig(), MinecraftServerConfigTomlCodec().decode(template()))
    }

    /** 範本的每項設定都可以單獨修改，只有那一行改變。 */
    @Test
    fun `every setting of the template can be changed in place`() {
        val template = template()
        val editor = ServerConfigTomlEditor(MinecraftServerConfigTomlCodec())
        ServerConfigSetting.valuesOf(MinecraftServerConfig()).forEach { (setting, current) ->
            val value = when (val input = setting.input) {
                ServerConfigSettingInput.Toggle -> ServerConfigSettingInput.Toggle.of(current == ServerConfigSettingInput.Toggle.OFF)
                is ServerConfigSettingInput.Choice -> input.options.keys.first { it != current }
                is ServerConfigSettingInput.Number -> listOf(input.range.first, input.range.last).first { it.toString() != current }.toString()
                ServerConfigSettingInput.Rules -> "mahjongcraft:riichi"
            }

            val updated = editor.replace(template, mapOf(setting to value))

            val changedLines = template.lines().zip(updated.lines()).count { (before, after) -> before != after }
            assertEquals(template.lines().size to 1, updated.lines().size to changedLines, setting.id)
        }
    }

    /** 讀取範本。 */
    private fun template(): String = assertNotNull(javaClass.getResource(TEMPLATE_RESOURCE), "Missing $TEMPLATE_RESOURCE").readText()

    private companion object {
        /** 範本在 jar 中的路徑。 */
        const val TEMPLATE_RESOURCE = "/mahjongcraft/server-config-default.toml"
    }
}
