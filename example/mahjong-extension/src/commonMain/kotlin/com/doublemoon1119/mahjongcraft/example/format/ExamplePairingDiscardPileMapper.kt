package com.doublemoon1119.mahjongcraft.example.format

import com.doublemoon1119.mahjongcraft.example.format.persistence.ExamplePairingDiscardPilePersistenceDto
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingDiscardPile
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.ComponentPersistenceConverter
import com.doublemoon1119.mahjongcraft.format.persistence.game.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.rule.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.rule.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain

/**
 * 將牌河轉成獨立的保存資料。
 *
 * @param registry 組件保存轉換。
 * @return 依捨牌順序排列的保存牌河。
 */
fun ExamplePairingDiscardPile.toPersistenceDto(registry: ComponentPersistenceConverter): ExamplePairingDiscardPilePersistenceDto = ExamplePairingDiscardPilePersistenceDto(
    entries = entries.map { it.toPersistenceDto(registry) },
)

/**
 * 還原已保存的牌河。
 *
 * @param registry 組件保存轉換。
 * @return 保留牌面、穩定 ID 與取走標記的牌河。
 */
fun ExamplePairingDiscardPilePersistenceDto.toDomain(registry: ComponentPersistenceConverter): ExamplePairingDiscardPile = entries.fold(ExamplePairingDiscardPile()) { pile, entry ->
    pile.discard(entry.toDomain(registry))
}
