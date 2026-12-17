package com.doublemoon1119.mahjongcraft.format.protocol.model
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun IdentifiedTile.toDto(): IdentifiedTileDto = IdentifiedTileDto(id.toString(), tile.toDto())

/**
 * 將網路 DTO 還原為領域資料。
 *
 * @return 轉換後的資料。
 */
fun IdentifiedTileDto.toDomain(): IdentifiedTile = IdentifiedTile(parseCanonicalUuid(id), tile.toDomain())

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @param registries 已登記的公開特徵格式。
 * @return 轉換後的資料。
 */
fun IdentifiedTileSnapshot.toDto(registries: NetworkDtoConverter): IdentifiedTileSnapshotDto = IdentifiedTileSnapshotDto(id.toString(), face?.toDto(registries))

/**
 * 將網路 DTO 還原為領域資料。
 *
 * @param registries 已登記的公開特徵格式。
 * @return 轉換後的資料。
 */
fun IdentifiedTileSnapshotDto.toDomain(registries: NetworkDtoConverter): IdentifiedTileSnapshot = IdentifiedTileSnapshot(parseCanonicalUuid(id), face?.toDomain(registries))
