package com.doublemoon1119.mahjongcraft.format.protocol.config

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * [ActionTimeControl] 的網路 DTO。
 *
 * @property base 基本思考時間。
 * @property reserve 保留思考時間。
 */
@Serializable
@SerialName("action_time_control")
data class ActionTimeControlDto(
    val base: Duration,
    val reserve: Duration,
)
