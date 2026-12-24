package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceConverter
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoDiscardPile

/**
 * 保存國標麻將牌河，保留每次捨牌的紀錄組件。
 *
 * @param registry 組件保存轉換。
 * @return 依捨牌順序排列的保存資料。
 */
fun GuobiaoDiscardPile.toPersistenceDto(registry: ComponentPersistenceConverter): GuobiaoDiscardPilePersistenceDto = GuobiaoDiscardPilePersistenceDto(
    entries = entries.map { it.toPersistenceDto(registry) },
)

/**
 * 還原國標麻將牌河及其紀錄組件。
 *
 * @param registry 組件保存轉換。
 * @return 還原的牌河。
 */
fun GuobiaoDiscardPilePersistenceDto.toDomain(registry: ComponentPersistenceConverter): GuobiaoDiscardPile = entries.fold(GuobiaoDiscardPile()) { pile, entry ->
    pile.discard(entry.toDomain(registry))
}
