package com.doublemoon1119.mahjongcraft.format.protocol.conversion

import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.logic.config.GameLength

/**
 * 將 [GameLength] 轉換成已註冊的網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun GameLength.toDto(registries: NetworkDtoConverter): GameLengthDto = registries.gameLength.toDto(this)

/**
 * 將已註冊的 [GameLengthDto] 還原成領域對局長度。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun GameLengthDto.toDomain(registries: NetworkDtoConverter): GameLength = registries.gameLength.toDomain(this)
