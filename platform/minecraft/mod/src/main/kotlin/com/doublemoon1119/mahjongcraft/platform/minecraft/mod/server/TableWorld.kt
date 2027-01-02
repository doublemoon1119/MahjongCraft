package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel

/**
 * 找出桌子所在的世界。
 *
 * @receiver 目前的伺服器。
 * @param location 桌子位置。
 * @return 桌子所在的世界。維度 ID 無效或世界未載入時為 null。
 */
fun MinecraftServer.worldOf(location: TableLocation): ServerLevel? {
    val dimension = Identifier.tryParse(location.dimensionId) ?: return null
    return getLevel(ResourceKey.create(Registries.DIMENSION, dimension))
}
