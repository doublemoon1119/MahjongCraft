package com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile

/**
 * 將 [IdentifiedTile] 轉換成持久化 DTO。
 *
 * @param componentRegistry 牌張組件的保存轉換。
 * @return 包含原模型資料的持久化 DTO。
 */
fun IdentifiedTile.toPersistenceDto(componentRegistry: ComponentPersistenceConverter): IdentifiedTilePersistenceDto = IdentifiedTilePersistenceDto(id.toString(), tile.toPersistenceDto(), componentRegistry.encode(components))

/**
 * 將 [IdentifiedTilePersistenceDto] 還原成對應的領域模型。
 *
 * @param componentRegistry 牌張組件的保存轉換。
 * @return 還原的領域模型。
 */
fun IdentifiedTilePersistenceDto.toDomain(componentRegistry: ComponentPersistenceConverter): IdentifiedTile = IdentifiedTile(parseCanonicalUuid(id), tile.toDomain(), componentRegistry.decode(components))
