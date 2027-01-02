package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.metadata

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import net.minecraft.SharedConstants
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.metadata.pack.PackMetadataSection
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 內建資源包的版本宣告能被這個版本讀取，而且支援這個版本。 */
class BuiltInPackMetadataTest {
    @Test
    fun `every built-in resource pack supports this version`() {
        MinecraftTestBootstrap.ensure()
        val current = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES)
        listOf("traditional_tile_faces", "wooden").forEach { pack ->
            val file = assertNotNull(javaClass.classLoader.getResource("resourcepacks/$pack/pack.mcmeta"))
            val section = PackMetadataSection.CLIENT_TYPE.codec()
                .parse(JsonOps.INSTANCE, JsonParser.parseString(file.readText()).asJsonObject.get("pack"))
                .getOrThrow()
            assertTrue(section.supportedFormats().isValueInRange(current), "$pack does not support $current")
        }
    }
}
