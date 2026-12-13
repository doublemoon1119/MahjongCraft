package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking

import net.minecraft.core.BlockPos
import java.util.UUID

/**
 * 伺服器處理完一次創造模式破壞要求（`START_DESTROY_BLOCK`）的結果。判斷與方塊來自同一次處理。
 *
 * @property listener 收到要求的伺服器端連線處理者。
 * @property sequence 要求帶的預測序號。
 * @property playerId 玩家 UUID。
 * @property pos 位置。
 * @property decision 這次處理中記下的破壞判斷（是否允許）；沒有判斷時為 null。
 * @property decisions 這次處理中記下的判斷數。
 * @property blockId 處理完時伺服器上那個位置的方塊 ID。
 */
internal data class BreakRequestResult(
    val listener: Any,
    val sequence: Int,
    val playerId: UUID,
    val pos: BlockPos,
    val decision: Boolean?,
    val decisions: Int,
    val blockId: String,
)
