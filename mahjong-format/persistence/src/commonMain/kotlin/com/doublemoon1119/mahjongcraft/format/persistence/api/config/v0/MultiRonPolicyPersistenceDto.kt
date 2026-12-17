package com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0

import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [MultiRonPolicy] 的 persistence DTO。
 *
 * @property doubleRonResolution 兩家榮和時的處理方式。
 * @property tripleRonResolution 三家榮和時的處理方式。
 */
@Serializable
@SerialName("multi_ron_policy")
data class MultiRonPolicyPersistenceDto(
    val doubleRonResolution: RonResolutionPersistenceDto,
    val tripleRonResolution: RonResolutionPersistenceDto,
)
