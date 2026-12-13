package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * 讀一個 JSON 物件檔。
 *
 * @param file 檔案。
 * @return 物件；檔案不存在或不是 JSON 物件時為 null。
 */
internal fun readJsonObject(file: File): JsonObject? = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()

/**
 * 文字欄位。
 *
 * @receiver JSON 物件。
 * @param key 欄位名稱。
 * @return 文字；欄位不存在或不是文字時為 null。
 */
internal fun JsonObject.stringField(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/**
 * 整數欄位。
 *
 * @receiver JSON 物件。
 * @param key 欄位名稱。
 * @return 整數；欄位不存在、是文字或不是整數時為 null。
 */
internal fun JsonObject.longField(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull }?.longOrNull

/**
 * 布林值。
 *
 * @receiver JSON 值。
 * @return 布林值；不是布林值時為 null。
 */
internal fun JsonElement?.booleanValue(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
