package com.doublemoon1119.mahjongcraft.format.protocol.conversion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExtensionGameCommand
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto

/**
 * 將 [ExtensionGameCommand] 轉換成已註冊的網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun ExtensionGameCommand.toDto(registries: NetworkDtoConverter): ExtensionGameCommandDto = registries.extensionGameCommand.toDto(this)

/**
 * 將已註冊的 [ExtensionGameCommandDto] 還原成領域遊戲命令。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun ExtensionGameCommandDto.toDomain(registries: NetworkDtoConverter): ExtensionGameCommand = registries.extensionGameCommand.toDomain(this)
