package com.doublemoon1119.mahjongcraft.format.testing

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExtensionGameCommand
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.ComponentViewNetworkRegistrar
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.DtoRegistrar
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewNetworkDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig

/**
 * 只記錄、不轉換的網路登記表：交給規則或擴充的登記函式，記下它登記的網路 DTO。
 *
 * @property registrations 記下的登記。
 */
class RecordingNetworkDtoRegistrars(val registrations: FormatRegistrations = FormatRegistrations()) : NetworkDtoRegistrars {
    override val componentViews: ComponentViewNetworkRegistrar = object : ComponentViewNetworkRegistrar {
        override val registrationKeys: Set<String> get() = registrations.keys(COMPONENT_VIEWS)

        override fun <V : Any, D : ComponentViewDto> register(definition: ComponentViewNetworkDefinition<V, D>) {
            registrations.record(registry = COMPONENT_VIEWS, key = definition.viewType.id, descriptor = definition.serializer.descriptor)
        }
    }

    override val ruleConfig: DtoRegistrar<MahjongRuleConfig, MahjongRuleConfigDto> = Dto("ruleConfig")
    override val scoreConfig: DtoRegistrar<ScoreConfig, ScoreConfigDto> = Dto("scoreConfig")
    override val gameLength: DtoRegistrar<GameLength, GameLengthDto> = Dto("gameLength")
    override val exhaustiveDrawReason: DtoRegistrar<ExhaustiveDrawReason, ExhaustiveDrawReasonDto> = Dto("exhaustiveDrawReason")
    override val extensionGameAction: DtoRegistrar<ExtensionGameAction, ExtensionGameActionDto> = Dto("extensionGameAction")
    override val extensionGameCommand: DtoRegistrar<ExtensionGameCommand, ExtensionGameCommandDto> = Dto("extensionGameCommand")

    /**
     * 記錄以序列化名稱登記的網路 DTO。
     *
     * @param Domain 登記表接受的領域型別。
     * @param Base 登記表接受的 DTO 基底型別。
     * @property registry 登記表名稱。
     */
    private inner class Dto<Domain : Any, Base : Any>(private val registry: String) : DtoRegistrar<Domain, Base> {
        override val registrationKeys: Set<String> get() = registrations.keys(registry)

        override fun <D : Domain, T : Base> register(definition: DtoDefinition<D, T>) {
            val descriptor = definition.serializer.descriptor
            registrations.record(registry = registry, key = descriptor.serialName, descriptor = descriptor)
        }
    }

    private companion object {
        /** 組件投影登記表名稱。 */
        const val COMPONENT_VIEWS: String = "componentViews"
    }
}
