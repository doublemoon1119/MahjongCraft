package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoOpeningFlowerProgress
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GuobiaoOpeningFlowerProgress] 的 persistence DTO。
 *
 * @property round 目前的輪次。
 * @property keptPlayerIds 已選擇把花牌留在手上的玩家，依識別碼排序。
 * @property deferredFlowerIds 等下一輪再詢問的花牌，依識別碼排序。
 */
@Serializable
@SerialName("guobiao_opening_flower_progress")
data class GuobiaoOpeningFlowerProgressPersistenceDto(
    val round: Int,
    val keptPlayerIds: List<String>,
    val deferredFlowerIds: List<String>,
)

/** 將開局詢問的進度轉為 persistence DTO。 */
fun GuobiaoOpeningFlowerProgress.toPersistenceDto(): GuobiaoOpeningFlowerProgressPersistenceDto = GuobiaoOpeningFlowerProgressPersistenceDto(
    round = round,
    keptPlayerIds = keptPlayerIds.map { it.toString() }.sorted(),
    deferredFlowerIds = deferredFlowerIds.map { it.toString() }.sorted(),
)

/** 將 persistence DTO 還原為開局詢問的進度。 */
fun GuobiaoOpeningFlowerProgressPersistenceDto.toDomain(): GuobiaoOpeningFlowerProgress = GuobiaoOpeningFlowerProgress(
    round = round,
    keptPlayerIds = keptPlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
    deferredFlowerIds = deferredFlowerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
)
