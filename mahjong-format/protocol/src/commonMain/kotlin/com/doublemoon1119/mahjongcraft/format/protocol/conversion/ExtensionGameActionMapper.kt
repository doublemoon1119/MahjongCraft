package com.doublemoon1119.mahjongcraft.format.protocol.conversion

import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction

/**
 * 將 [ExtensionGameAction] 轉換成已註冊的網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun ExtensionGameAction.toDto(registries: NetworkDtoConverter): ExtensionGameActionDto = registries.extensionGameAction.toDto(this)

/**
 * 將已註冊的 [ExtensionGameActionDto] 還原成領域遊戲動作。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun ExtensionGameActionDto.toDomain(registries: NetworkDtoConverter): ExtensionGameAction = registries.extensionGameAction.toDomain(this)
