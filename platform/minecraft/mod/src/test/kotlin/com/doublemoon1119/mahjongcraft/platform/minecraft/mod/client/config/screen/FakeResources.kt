package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.testPackResources
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceProvider
import java.nio.file.Path
import java.util.Optional

/**
 * 以文字內容代替資源包的檔案。
 *
 * @param files 檔案位置，以及提供它的資源包與內容。
 * @return 資源來源。
 */
internal fun fakeResources(files: Map<Identifier, Pair<String, String>>): ResourceProvider = ResourceProvider { id ->
    Optional.ofNullable(files[id]).map { (pack, content) -> Resource(testPackResources(pack, Path.of(""))) { content.byteInputStream() } }
}
