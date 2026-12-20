package com.doublemoon1119.mahjongcraft.format.testing

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentViewPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.ComponentPersistenceRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.ComponentViewPersistenceRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceDtoRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile

/**
 * 只記錄、不轉換的存檔登記表：交給規則或擴充的登記函式，記下它登記的存檔 DTO。
 *
 * @property registrations 記下的登記。
 */
class RecordingPersistenceRegistrars(val registrations: FormatRegistrations = FormatRegistrations()) : PersistenceRegistrars {
    override val ruleConfigs: PersistenceDtoRegistrar<MahjongRuleConfig> = Dto("ruleConfigs")
    override val discardPiles: PersistenceDtoRegistrar<DiscardPile<*>> = Dto("discardPiles")
    override val exhaustiveDrawReasons: PersistenceDtoRegistrar<ExhaustiveDrawReason> = Dto("exhaustiveDrawReasons")
    override val extensionGameActions: PersistenceDtoRegistrar<ExtensionGameAction> = Dto("extensionGameActions")

    override val components: ComponentPersistenceRegistrar = object : ComponentPersistenceRegistrar {
        override val registrationKeys: Set<String> get() = registrations.keys(COMPONENTS)

        override fun <V : Any, D : Any> register(definition: ComponentPersistenceDefinition<V, D>) {
            registrations.record(registry = COMPONENTS, key = definition.component.id, descriptor = definition.serializer.descriptor)
        }
    }

    override val componentViews: ComponentViewPersistenceRegistrar = object : ComponentViewPersistenceRegistrar {
        override val registrationKeys: Set<String> get() = registrations.keys(COMPONENT_VIEWS)

        override fun <V : Any, D : Any> register(definition: ComponentViewPersistenceDefinition<V, D>) {
            registrations.record(registry = COMPONENT_VIEWS, key = definition.viewType.id, descriptor = definition.serializer.descriptor)
        }
    }

    /**
     * 記錄以 type key 登記的存檔 DTO。
     *
     * @param Domain 登記表接受的領域型別。
     * @property registry 登記表名稱。
     */
    private inner class Dto<Domain : Any>(private val registry: String) : PersistenceDtoRegistrar<Domain> {
        override val registrationKeys: Set<String> get() = registrations.keys(registry)

        override fun <D : Domain, T : Any> register(definition: PersistenceDtoDefinition<D, T>) {
            registrations.record(
                registry = registry,
                key = definition.typeKey,
                descriptor = definition.serializer.descriptor,
                note = if (definition.compactInReplay) " (compact in replay)" else "",
            )
        }
    }

    private companion object {
        /** 組件登記表名稱。 */
        const val COMPONENTS: String = "components"

        /** 組件投影登記表名稱。 */
        const val COMPONENT_VIEWS: String = "componentViews"
    }
}
