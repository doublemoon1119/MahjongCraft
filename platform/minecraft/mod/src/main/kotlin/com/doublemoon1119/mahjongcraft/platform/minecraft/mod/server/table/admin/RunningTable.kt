package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.admin

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/**
 * 一張正在進行對局的麻將桌。
 *
 * @property token 指令中代表這張牌桌的文字，見 [runningTableToken]。
 * @property location 牌桌最後已知的位置，桌子所在的區塊沒有載入時也有值。查不到時為 null。
 * @property game 正在進行的對局。
 */
data class RunningTable(
    val token: String,
    val location: TableLocation?,
    val game: Game,
)

/**
 * 取得指令中代表牌桌的文字。同一張牌桌在別的對局開始或結束時不會改變。
 *
 * - 主世界的牌桌為 `x_y_z`，例如 `123_64_-456`。
 * - 其他維度在前面加上維度，例如 `minecraft:the_nether/123_64_-456`。
 * - 查不到位置時為牌桌的識別碼。
 *
 * @param tableId 牌桌識別碼。
 * @param location 牌桌的位置。
 * @return 代表這張牌桌的文字，各張牌桌不相同。
 */
internal fun runningTableToken(tableId: Uuid, location: TableLocation?): String {
    if (location == null) return tableId.toString()
    val coordinates = "${location.x}_${location.y}_${location.z}"
    return if (location.dimensionId == OVERWORLD_DIMENSION_ID) coordinates else "${location.dimensionId}/$coordinates"
}

/** 主世界的維度 ID。 */
private const val OVERWORLD_DIMENSION_ID: String = "minecraft:overworld"
