package com.doublemoon1119.mahjongcraft.format.protocol.conversion

import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason

/**
 * 將 [ExhaustiveDrawReason] 轉換成已註冊的網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun ExhaustiveDrawReason.toDto(registries: NetworkDtoConverter): ExhaustiveDrawReasonDto = registries.exhaustiveDrawReason.toDto(this)

/**
 * 將已註冊的 [ExhaustiveDrawReasonDto] 還原成領域流局原因。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun ExhaustiveDrawReasonDto.toDomain(registries: NetworkDtoConverter): ExhaustiveDrawReason = registries.exhaustiveDrawReason.toDomain(this)
