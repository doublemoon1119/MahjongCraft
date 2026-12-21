package com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.internal.buildMahjongDtoSerializersModule
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlinx.serialization.StringFormat
import kotlinx.serialization.json.Json

/**
 * 網路訊息與狀態快照共用的 JSON 格式，只用於網路 DTO。
 *
 * 多型 DTO 由 [registries] 動態解析：每次編解碼都查詢同一份註冊表，因此即使這個格式先於 extension bootstrap 建立，
 * 稍後完成的 DTO 註冊仍會生效。存檔不使用這個格式，調整網路格式不會影響已寫入的資料。
 *
 * @param registries 網路訊息與擴充功能共用的 DTO 執行期間註冊表。
 */
@MahjongCraftPlatformApi
class NetworkJson(registries: NetworkDtoRegistries) : StringFormat by networkJsonFormat(registries)

/**
 * 建立 [NetworkJson] 實際使用的 JSON 設定。
 *
 * @param registries 網路訊息與擴充功能共用的 DTO 執行期間註冊表。
 * @return 以 [registries] 解析多型 DTO 的 JSON 格式。
 */
internal fun networkJsonFormat(registries: NetworkDtoRegistries): Json = Json(builderAction = { serializersModule = buildMahjongDtoSerializersModule(registries) })
