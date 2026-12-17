package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceConverter
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.table.TileWall

/**
 * 將 [TileWall] 轉換成 persistence DTO。
 *
 * @param componentRegistry 牌張組件的保存轉換。
 * @return 轉換後的結果。
 */
fun TileWall.toPersistenceDto(componentRegistry: ComponentPersistenceConverter): TileWallPersistenceDto = TileWallPersistenceDto(getAllTiles().map { it.toPersistenceDto(componentRegistry) })

/**
 * 將 [TileWallPersistenceDto] 還原成 [TileWall]。
 *
 * @param componentRegistry 牌張組件的保存轉換。
 * @return 轉換後的結果。
 */
fun TileWallPersistenceDto.toDomain(componentRegistry: ComponentPersistenceConverter): TileWall = TileWall(tiles.map { it.toDomain(componentRegistry) })
