package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.MatchSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.testsupport.mergedJsonResource
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinShowcaseSounds
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.GuobiaoGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.HongKongGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.SichuanGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanGameActionVoiceSoundIds
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證內建聲音事件與跨版本聲音資源保持完整對應。 */
class ModSoundResourceTest {
    /** 驗證每個自訂事件恰好引用一個實際存在的 OGG 資源。 */
    @Test
    fun `custom sound events reference one existing ogg resource`() {
        val soundsJson = mergedJsonResource("assets/mahjongcraft/sounds.json")
        assertEquals((expectedSounds.keys + expectedReferences.keys).map { it.substringAfter(':') }.toSet(), soundsJson.keys)

        expectedSounds.forEach { (soundId, resourcePath) ->
            val eventPath = soundId.substringAfter(':')
            val event = checkNotNull(soundsJson[eventPath]) { "Missing sound event: $soundId" }.jsonObject
            val sounds = event.getValue("sounds").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(listOf(resourcePath), sounds, "Unexpected resources for $soundId")
            checkNotNull(javaClass.getResource("/assets/${resourcePath.substringBefore(':')}/sounds/${resourcePath.substringAfter(':')}.ogg")) {
                "Missing OGG resource: $resourcePath"
            }
        }

        expectedSounds.values.toSet().forEach(::assertMonoFortyEightKilohertzVorbis)
    }

    /** 使用原版聲音的事件只引用原版事件的名稱，模組不附帶原版的檔案。 */
    @Test
    fun `sound events that reuse a vanilla sound only refer to it`() {
        val soundsJson = mergedJsonResource("assets/mahjongcraft/sounds.json")

        expectedReferences.forEach { (soundId, vanillaId) ->
            val event = checkNotNull(soundsJson[soundId.substringAfter(':')]) { "Missing sound event: $soundId" }.jsonObject
            val sound = event.getValue("sounds").jsonArray.single().jsonObject
            assertEquals(vanillaId, sound.getValue("name").jsonPrimitive.content)
            assertEquals("event", sound.getValue("type").jsonPrimitive.content)
        }
    }

    /** 終局面板模板的預設聲音就是模組登記的聲音。 */
    @Test
    fun `match settlement templates use the registered sounds by default`() {
        val template = MatchSettlementPresentationTemplate(key = "mahjongcraft:test", titleTranslationKey = "test")

        assertEquals(SettlementSounds.MATCH_ROW_REVEAL, template.rowSoundId)
        assertEquals(SettlementSounds.MATCH_CHAMPION_REVEAL, template.championSoundId)
    }

    /**
     * 驗證指定資源的 Vorbis 識別標頭宣告單聲道與 48 kHz。
     *
     * @param resourcePath 帶命名空間、不含副檔名的聲音資源路徑。
     */
    private fun assertMonoFortyEightKilohertzVorbis(resourcePath: String) {
        val path = "/assets/${resourcePath.substringBefore(':')}/sounds/${resourcePath.substringAfter(':')}.ogg"
        val bytes = checkNotNull(javaClass.getResourceAsStream(path)).use { it.readBytes() }
        val headerIndex = bytes.findSubsequence(byteArrayOf(1, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte()))
        assertTrue(headerIndex >= 0, "Missing Vorbis identification header: $resourcePath")
        assertEquals(1, bytes[headerIndex + VORBIS_CHANNEL_OFFSET].toInt(), "Sound must be mono: $resourcePath")
        val sampleRate = (0 until INT_BYTE_COUNT).fold(0) { value, byteIndex ->
            value or ((bytes[headerIndex + VORBIS_SAMPLE_RATE_OFFSET + byteIndex].toInt() and BYTE_MASK) shl (byteIndex * BITS_PER_BYTE))
        }
        assertEquals(EXPECTED_SAMPLE_RATE, sampleRate, "Sound must use 48 kHz: $resourcePath")
    }

    /**
     * 尋找指定的連續位元組序列。
     *
     * @param subsequence 要尋找的位元組序列。
     * @return 第一個符合的起點。找不到時為 `-1`。
     */
    private fun ByteArray.findSubsequence(subsequence: ByteArray): Int = indices.firstOrNull { startIndex ->
        startIndex + subsequence.size <= size && subsequence.indices.all { index -> this[startIndex + index] == subsequence[index] }
    } ?: -1

    /** 自訂聲音事件與其單一資源路徑。 */
    private val expectedSounds: Map<String, String> = linkedMapOf(
        MahjongAnimationSounds.DICE_LAND to "mahjongcraft:dice/land",
        MahjongAnimationSounds.SCORING_STICK_PLACE to "mahjongcraft:tile/draw_land",
        MahjongAnimationSounds.RULER_PLACE to "mahjongcraft:tile/draw_land",
        MahjongAnimationSounds.DEAL_BATCH to "mahjongcraft:tile/deal_batch",
        MahjongAnimationSounds.TILE_DISCARD_LAND to "mahjongcraft:tile/discard_land",
        MahjongAnimationSounds.WALL_REVEAL to "mahjongcraft:tile/draw_land",
        MahjongAnimationSounds.DRAW_TILE_LAND to "mahjongcraft:tile/draw_land",
        MahjongAnimationSounds.TILE_HAND_TURN to "mahjongcraft:tile/hand_turn",
        MahjongAnimationSounds.TILE_MELD_LAND to "mahjongcraft:tile/meld_land",
        MahjongAnimationSounds.WALL_STACK_LAND to "mahjongcraft:tile/wall_stack_land",
        RiichiGameActionVoiceSoundIds.CHII to "mahjongcraft:voice/riichi/chii",
        RiichiGameActionVoiceSoundIds.KAN to "mahjongcraft:voice/riichi/kan",
        RiichiGameActionVoiceSoundIds.PON to "mahjongcraft:voice/riichi/pon",
        RiichiGameActionVoiceSoundIds.PULL_NORTH to "mahjongcraft:voice/riichi/pull_north",
        RiichiGameActionVoiceSoundIds.RIICHI to "mahjongcraft:voice/riichi/riichi",
        RiichiGameActionVoiceSoundIds.RON to "mahjongcraft:voice/riichi/ron",
        RiichiGameActionVoiceSoundIds.TSUMO to "mahjongcraft:voice/riichi/tsumo",
        TaiwanGameActionVoiceSoundIds.CHI to "mahjongcraft:voice/taiwan/chi",
        TaiwanGameActionVoiceSoundIds.PON to "mahjongcraft:voice/taiwan/pon",
        TaiwanGameActionVoiceSoundIds.KAN to "mahjongcraft:voice/taiwan/kan",
        TaiwanGameActionVoiceSoundIds.HU to "mahjongcraft:voice/taiwan/hu",
        TaiwanGameActionVoiceSoundIds.TSUMO to "mahjongcraft:voice/taiwan/tsumo",
        TaiwanGameActionVoiceSoundIds.READY to "mahjongcraft:voice/taiwan/ready",
        TaiwanGameActionVoiceSoundIds.FLOWER to "mahjongcraft:voice/taiwan/flower",
        SichuanGameActionVoiceSoundIds.PON to "mahjongcraft:voice/sichuan/pon",
        SichuanGameActionVoiceSoundIds.KAN to "mahjongcraft:voice/sichuan/kan",
        SichuanGameActionVoiceSoundIds.HU to "mahjongcraft:voice/sichuan/hu",
        SichuanGameActionVoiceSoundIds.TSUMO to "mahjongcraft:voice/sichuan/tsumo",
        GuobiaoGameActionVoiceSoundIds.CHI to "mahjongcraft:voice/guobiao/chi",
        GuobiaoGameActionVoiceSoundIds.PON to "mahjongcraft:voice/guobiao/pon",
        GuobiaoGameActionVoiceSoundIds.KAN to "mahjongcraft:voice/guobiao/kan",
        GuobiaoGameActionVoiceSoundIds.HU to "mahjongcraft:voice/guobiao/hu",
        GuobiaoGameActionVoiceSoundIds.TSUMO to "mahjongcraft:voice/guobiao/tsumo",
        GuobiaoGameActionVoiceSoundIds.FLOWER to "mahjongcraft:voice/guobiao/flower",
        HongKongGameActionVoiceSoundIds.CHI to "mahjongcraft:voice/hongkong/chi",
        HongKongGameActionVoiceSoundIds.PON to "mahjongcraft:voice/hongkong/pon",
        HongKongGameActionVoiceSoundIds.KAN to "mahjongcraft:voice/hongkong/kan",
        HongKongGameActionVoiceSoundIds.HU to "mahjongcraft:voice/hongkong/hu",
        HongKongGameActionVoiceSoundIds.TSUMO to "mahjongcraft:voice/hongkong/tsumo",
        HongKongGameActionVoiceSoundIds.FLOWER to "mahjongcraft:voice/hongkong/flower",
        MahjongAnimationSounds.WIN_LIGHTNING to "mahjongcraft:win/lightning",
    )

    /** 使用原版聲音的事件與它引用的原版事件。 */
    private val expectedReferences: Map<String, String> = mapOf(
        DecisionSounds.CHOICE_OFFERED to "minecraft:entity.arrow.hit_player",
        SettlementSounds.DETAIL_REVEAL to "minecraft:entity.experience_orb.pickup",
        SettlementSounds.RANKING_SETTLED to "minecraft:entity.player.levelup",
        SettlementSounds.MATCH_ROW_REVEAL to "minecraft:entity.experience_orb.pickup",
        SettlementSounds.MATCH_CHAMPION_REVEAL to "minecraft:ui.toast.challenge_complete",
        WinShowcaseSounds.FIREWORK_LAUNCH to "minecraft:entity.firework_rocket.launch",
        WinShowcaseSounds.IGNITION to "minecraft:item.flintandsteel.use",
        WinShowcaseSounds.FUSE to "minecraft:entity.tnt.primed",
        WinShowcaseSounds.EXPLOSION to "minecraft:entity.generic.explode",
        WinShowcaseSounds.TITLE_REVEAL to "minecraft:ui.toast.challenge_complete",
        MahjongAnimationSounds.TRIDENT_HIT_GROUND to "minecraft:item.trident.hit_ground",
    )

    /** Vorbis 檔案格式驗證使用的常數。 */
    private companion object {
        /** Vorbis identification header 中聲道數相對 packet type 的位移。 */
        const val VORBIS_CHANNEL_OFFSET: Int = 11

        /** Vorbis identification header 中 sample rate 相對 packet type 的位移。 */
        const val VORBIS_SAMPLE_RATE_OFFSET: Int = 12

        /** 32-bit little-endian 整數的位元組數。 */
        const val INT_BYTE_COUNT: Int = 4

        /** 一個位元組包含的位元數。 */
        const val BITS_PER_BYTE: Int = 8

        /** 將有號 Byte 轉為無號數值的遮罩。 */
        const val BYTE_MASK: Int = 0xFF

        /** 正式聲音資源必須使用的 sample rate。 */
        const val EXPECTED_SAMPLE_RATE: Int = 48_000
    }
}
