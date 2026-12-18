package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.HistoryQueryLimits

/**
 * 一次映射後按完整交易縮頁，同步裁切截止位置的牌字典。
 *
 * @param request 原查詢上下文。
 * @param page 已授權讀取的事件頁。
 * @param json 線路編碼設定。
 * @param registries 牌面特徵的網路轉換。
 * @param maximumBytes 回覆 UTF-8 位元組上限。
 * @return 可傳送頁面或單筆亦超限的失敗。
 */
internal fun boundedHistoryRoundEvents(
    request: HistoryRoundEventsRequestDto,
    page: HistoryRoundEvents,
    json: NetworkJson,
    registries: NetworkDtoRegistries,
    maximumBytes: Int = HistoryQueryLimits.RESPONSE_BYTES,
): HistoryRoundEventsResponseDto {
    val mapped = page.toDto(registries)
    var count = mapped.transactions.size
    while (true) {
        val transactions = mapped.transactions.take(count)
        val shortened = count < mapped.transactions.size
        val next = if (shortened) transactions.lastOrNull()?.index?.plus(1) else mapped.nextTransactionIndex
        val catalog = if (shortened) mapped.tileCatalog.take(checkNotNull(transactions.lastOrNull()).declaredTileCountAfter) else mapped.tileCatalog
        val response = HistoryRoundEventsResponseDto(
            requestId = request.requestId,
            matchId = request.matchId,
            roundNumber = request.roundNumber,
            startTransactionIndex = request.startTransactionIndex,
            events = mapped.copy(transactions = transactions, nextTransactionIndex = next, tileCatalog = catalog),
            errorCode = null,
        )
        if (encodedHistoryResponseUtf8Size(json, HistoryRoundEventsResponseDto.serializer(), response) <= maximumBytes) return response
        if (count <= 1) {
            return HistoryRoundEventsResponseDto(
                requestId = request.requestId,
                matchId = request.matchId,
                roundNumber = request.roundNumber,
                startTransactionIndex = request.startTransactionIndex,
                errorCode = HistoryQueryErrorCodeDto.CONTENT_TOO_LARGE,
                events = null,
            )
        }
        count--
    }
}

/**
 * 傳送從第一個位置起放得進預算的連續桌況。每份桌況都完整傳送，不截斷持牌或牌牆，放不下的後續位置整份省略。
 *
 * 帶中間段落的桌況放不下時：
 * - 它是第一份：拿掉段落再放，回放改為直接切換到交易後的桌況；
 * - 它不是第一份：在它之前停下，下一頁從它開始，仍有機會帶著段落傳送。
 *
 * @param request 原查詢上下文。
 * @param states 已授權、依位置先後排列的完整狀態。
 * @param json 線路編碼設定。
 * @param registries 牌面特徵的網路轉換。
 * @param maximumBytes 回覆 UTF-8 位元組上限。
 * @return 放得下的連續狀態。第一份拿掉段落後仍放不下時為超限錯誤。
 */
internal fun boundedHistoryRoundStates(
    request: HistoryRoundStateRequestDto,
    states: List<HistoryRoundState>,
    json: NetworkJson,
    registries: NetworkDtoRegistries,
    maximumBytes: Int = HistoryQueryLimits.RESPONSE_BYTES,
): HistoryRoundStateResponseDto {
    val empty = HistoryRoundStateResponseDto(request.requestId, request.matchId, request.roundNumber, request.position, states = emptyList(), errorCode = null)
    // 回覆中的桌況逐份接在陣列裡、以逗號分隔，所以每份桌況只量一次，不必重複編碼整個回覆。
    var size = encodedHistoryResponseUtf8Size(json, HistoryRoundStateResponseDto.serializer(), empty)
    val accepted = mutableListOf<HistoryRoundStateDto>()
    for (state in states) {
        val separator = if (accepted.isEmpty()) 0 else ARRAY_SEPARATOR_BYTES
        var encoded = state.toDto(registries)
        var added = encodedHistoryResponseUtf8Size(json, HistoryRoundStateDto.serializer(), encoded) + separator
        if (size + added > maximumBytes && accepted.isEmpty() && encoded.stepFrames.isNotEmpty()) {
            encoded = encoded.copy(stepFrames = emptyList())
            added = encodedHistoryResponseUtf8Size(json, HistoryRoundStateDto.serializer(), encoded)
        }
        if (size + added > maximumBytes) break
        size += added
        accepted += encoded
    }
    if (accepted.isNotEmpty()) return empty.copy(states = accepted)
    return HistoryRoundStateResponseDto(request.requestId, request.matchId, request.roundNumber, request.position, errorCode = HistoryQueryErrorCodeDto.CONTENT_TOO_LARGE, states = emptyList())
}

/** 回覆的桌況陣列中，兩份桌況之間逗號的位元組數。 */
private const val ARRAY_SEPARATOR_BYTES = 1
