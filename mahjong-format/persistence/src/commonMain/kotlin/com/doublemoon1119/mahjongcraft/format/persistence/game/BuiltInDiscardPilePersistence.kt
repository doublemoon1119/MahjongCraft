package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceDtoRegistrar
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.PlainDiscardPile

/** 一般牌河的存檔識別碼。 */
private const val PLAIN_DISCARD_PILE_KEY: String = "mahjongcraft:discard_pile"

/**
 * 登記一般牌河的存檔轉換，使用它的規則不必自行登記。
 *
 * @param registry 要登記的牌河 registry。
 */
@MahjongCraftPlatformApi
fun registerBuiltInDiscardPilePersistence(registry: PersistenceDtoRegistrar<DiscardPile<*>>) {
    registry.register(
        definition = PersistenceDtoDefinition(
            typeKey = PLAIN_DISCARD_PILE_KEY,
            domainClass = PlainDiscardPile::class,
            serializer = PlainDiscardPilePersistenceDto.serializer(),
            toDto = { pile, converter -> PlainDiscardPilePersistenceDto(pile.entries.map { it.toPersistenceDto(converter.components) }) },
            toDomain = { dto, converter -> PlainDiscardPile(dto.entries.map { it.toDomain(converter.components) }) },
            compactInReplay = true,
        ),
    )
}
