package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import kotlin.uuid.Uuid

/**
 * 一次排定的流局結算演出，讓 [WinPresentationProbe] 把同一次演出的各個通知對在一起。
 *
 * 每次排定建立自己的物件，以物件本身區分：同一局排定兩次時欄位相同，仍是兩次演出。
 *
 * @property tableId 流局所屬的牌桌。
 * @property matchId 流局所屬的場次。
 * @property openingGeneration 產生流局的提交的開局世代。
 * @property roundSerial 產生流局的提交的局。
 * @property loadGeneration 排定時權威狀態的載入代數。排定時場地已不是這一場時為 null，這次演出不揭曉結果。
 */
class ExhaustiveDrawPublication(
    val tableId: Uuid,
    val matchId: Uuid,
    val openingGeneration: Long,
    val roundSerial: Int,
    val loadGeneration: Long?,
)
