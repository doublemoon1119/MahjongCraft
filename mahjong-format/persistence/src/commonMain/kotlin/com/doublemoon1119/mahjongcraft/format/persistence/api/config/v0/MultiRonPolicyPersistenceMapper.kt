package com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0

import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution

/**
 * 將多家榮和政策轉為持久化 DTO。
 *
 * @return 轉換後的 DTO。
 */
fun MultiRonPolicy.toPersistenceDto(): MultiRonPolicyPersistenceDto = MultiRonPolicyPersistenceDto(
    doubleRonResolution = doubleRonResolution.toPersistenceDto(),
    tripleRonResolution = tripleRonResolution.toPersistenceDto(),
)

/**
 * 將持久化 DTO 還原為多家榮和政策。
 *
 * @return 還原後的政策。
 */
fun MultiRonPolicyPersistenceDto.toDomain(): MultiRonPolicy = MultiRonPolicy(
    doubleRonResolution = doubleRonResolution.toDomain(),
    tripleRonResolution = tripleRonResolution.toDomain(),
)

/** 將榮和處理方式轉為持久化 DTO。 */
internal fun RonResolution.toPersistenceDto(): RonResolutionPersistenceDto = RonResolutionPersistenceDto.valueOf(name)

/** 將持久化 DTO 還原為榮和處理方式。 */
internal fun RonResolutionPersistenceDto.toDomain(): RonResolution = RonResolution.valueOf(name)
