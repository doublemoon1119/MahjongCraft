package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 測試用的整理後牌譜檔內容。 */
internal object AutotestReplayFixture {
    /**
     * 合法的整理後牌譜內容（正規序列化）：一局，交易數為 20 加場次。
     *
     * @param rule 規則。
     * @param ordinal 第幾場。
     * @param seats 座位數。
     * @return 內容。
     */
    fun text(rule: String, ordinal: Int, seats: Int): String = buildJsonObject {
        put("flow", buildJsonObject { put("base", "PT5S") })
        put("normalization", AutotestReplayFile.NORMALIZATION)
        putJsonArray("players") {
            repeat(seats) { seat ->
                addJsonObject {
                    put("ai", "default")
                    put("id", "AI#$seat")
                    put("seat", seat)
                }
            }
        }
        putJsonArray("rounds") {
            addJsonObject {
                put("initial", buildJsonObject { put("wall", ordinal) })
                put("number", 1)
                putJsonArray("tiles") { add("m1") }
                putJsonArray("transactions") {
                    repeat(20 + ordinal) { index ->
                        addJsonObject {
                            putJsonArray("actors") { add(index % seats) }
                            putJsonArray("facts") { addJsonObject { put("kind", "draw") } }
                            putJsonArray("frames") {}
                            putJsonArray("newTiles") {}
                            put("opening", index == 0)
                            put("projection", buildJsonObject { put("step", index) })
                        }
                    }
                }
            }
        }
        put(
            "rule",
            buildJsonObject {
                put("payload", buildJsonObject { put("length", "ONE_GAME") })
                put("typeKey", "$rule/rule_config")
            },
        )
    }.toString()
}
