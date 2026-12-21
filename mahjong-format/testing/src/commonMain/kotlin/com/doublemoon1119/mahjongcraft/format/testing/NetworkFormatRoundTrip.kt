package com.doublemoon1119.mahjongcraft.format.testing

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExtensionGameCommand
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.registry.DtoRegistry
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExtensionGameCommandDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewType
import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig
import kotlinx.serialization.KSerializer
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 把規則或擴充登記的值實際寫成網路文字再讀回，確認內容不變。
 *
 * 每次檢查都記下用到的登記，最後以 [assertEveryRegistrationUsed] 確認沒有登記過卻沒有檢查的網路 DTO。
 *
 * @param register 要檢查的規則或擴充的登記函式。
 */
class NetworkFormatRoundTrip(register: (NetworkDtoRegistrars) -> Unit) {
    /** 只有這個規則或擴充登記內容的登記表。 */
    private val registries = DefaultNetworkDtoRegistries().also(register)

    /** 使用 [registries] 的網路格式。 */
    private val json = NetworkJson(registries)

    /** 已經檢查過的序列化名稱。 */
    private val usedNames = mutableSetOf<String>()

    /**
     * 檢查規則設定。
     *
     * @param values 要檢查的值。
     */
    fun assertRuleConfigs(vararg values: MahjongRuleConfig) = assertRoundTrips(registries.ruleConfig, PolymorphicSerializer(MahjongRuleConfigDto::class), values.asList())

    /**
     * 檢查計分設定。
     *
     * @param values 要檢查的值。
     */
    fun assertScoreConfigs(vararg values: ScoreConfig) = assertRoundTrips(registries.scoreConfig, PolymorphicSerializer(ScoreConfigDto::class), values.asList())

    /**
     * 檢查遊戲長度。
     *
     * @param values 要檢查的值。
     */
    fun assertGameLengths(vararg values: GameLength) = assertRoundTrips(registries.gameLength, PolymorphicSerializer(GameLengthDto::class), values.asList())

    /**
     * 檢查流局原因。
     *
     * @param values 要檢查的值。
     */
    fun assertExhaustiveDrawReasons(vararg values: ExhaustiveDrawReason) = assertRoundTrips(registries.exhaustiveDrawReason, PolymorphicSerializer(ExhaustiveDrawReasonDto::class), values.asList())

    /**
     * 檢查規則專屬動作。
     *
     * @param values 要檢查的值。
     */
    fun assertGameActions(vararg values: ExtensionGameAction) = assertRoundTrips(registries.extensionGameAction, PolymorphicSerializer(ExtensionGameActionDto::class), values.asList())

    /**
     * 檢查規則專屬命令。
     *
     * @param values 要檢查的值。
     */
    fun assertGameCommands(vararg values: ExtensionGameCommand) = assertRoundTrips(registries.extensionGameCommand, PolymorphicSerializer(ExtensionGameCommandDto::class), values.asList())

    /**
     * 檢查一種組件投影。
     *
     * @param V 投影的值型別。
     * @param type 投影定義。
     * @param values 要檢查的值。
     */
    fun <V : Any> assertComponentViews(type: ComponentViewType<V>, vararg values: V) {
        val serializer = PolymorphicSerializer(ComponentViewDto::class)
        values.forEach { value ->
            val dto = registries.componentViews.encode(ComponentViewSet.EMPTY.with(type, value)).single()
            val decoded = registries.componentViews.decode(listOf(sendAndReceive(serializer, dto)))[type]
            check(decoded == value) { "Component view ${type.id} changed from $value to $decoded" }
        }
    }

    /** 確認每個登記過的網路 DTO 都至少檢查過一個值。 */
    fun assertEveryRegistrationUsed() {
        val registered = with(registries) {
            listOf(ruleConfig, scoreConfig, gameLength, exhaustiveDrawReason, extensionGameAction, extensionGameCommand)
                .flatMapTo(componentViews.registrationKeys.toMutableSet()) { it.registrationKeys }
        }
        val unused = registered - usedNames
        check(unused.isEmpty()) { "Registered network DTOs without a round trip: $unused" }
    }

    /**
     * 確認每個值來回一次後相同。
     *
     * @param Domain 登記表接受的領域型別。
     * @param Dto 登記表接受的 DTO 基底型別。
     * @param registry 轉換使用的登記表。
     * @param serializer 依登記內容選擇格式的序列化器。
     * @param values 要檢查的值。
     */
    private fun <Domain : Any, Dto : Any> assertRoundTrips(registry: DtoRegistry<Domain, Dto>, serializer: KSerializer<Dto>, values: List<Domain>) {
        values.forEach { value ->
            val decoded = registry.toDomain(sendAndReceive(serializer, registry.toDto(value)))
            check(decoded == value) { "Network format changed $value to $decoded" }
        }
    }

    /**
     * 寫成網路文字再讀回，並記下使用的序列化名稱。
     *
     * @param T DTO 基底型別。
     * @param serializer 依登記內容選擇格式的序列化器。
     * @param dto 要傳送的 DTO。
     * @return 讀回的 DTO。
     */
    private fun <T : Any> sendAndReceive(serializer: KSerializer<T>, dto: T): T {
        val text = json.encodeToString(serializer, dto)
        usedNames += Json.parseToJsonElement(text).jsonObject.getValue("type").jsonPrimitive.content
        return json.decodeFromString(serializer, text)
    }
}
