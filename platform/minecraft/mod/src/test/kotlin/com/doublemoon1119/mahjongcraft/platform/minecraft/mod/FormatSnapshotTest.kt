package com.doublemoon1119.mahjongcraft.platform.minecraft.mod

import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongPlayerIdentitySavedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongTableLocationsSavedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.tagKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import kotlinx.serialization.KSerializer
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.Entity
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Paths
import java.util.UUID
import java.util.jar.JarFile
import kotlin.test.Test
import kotlin.uuid.Uuid

/**
 * 比對 mod 模組自己的格式：頻道、實體同步欄位、NBT 欄位名稱與存檔資料的 NBT 結構。
 *
 * 各 Minecraft 版本共用同一份結構檔，因此版本之間的差異也會被發現。
 */
class FormatSnapshotTest {
    /** 頻道、實體同步欄位、NBT 欄位名稱與存檔資料的 NBT 結構，與已提交的結構檔一致。 */
    @Test
    fun `the mod formats match the committed structure file`() {
        MinecraftTestBootstrap.ensure()
        val classes = modClasses()
        val snapshot = FormatSnapshot()
        snapshot.lines(section = "channels", lines = channels())
        snapshot.lines(section = "entity tracked data", lines = trackedData(classes))
        snapshot.lines(section = "NBT keys", lines = nbtKeys(classes))
        snapshot.lines(section = "NBT player identity", lines = shape(playerIdentity()))
        snapshot.lines(section = "NBT table locations", lines = shape(tableLocations()))

        FormatContractFiles.assertText(relativePath = "minecraft-mod.format", actual = snapshot.render())
    }

    /**
     * 列出每個頻道：ID、方向、訊息型別與大小上限。
     *
     * @return 依頻道 ID 排序的內容。
     */
    private fun channels(): List<String> {
        ModPackets.install(DeclaringTransport)
        return MahjongChannels::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.name != "INSTANCE" }
            .mapNotNull { field -> field.readStatic()?.let(::channelLine) }
            .sorted()
    }

    /**
     * 一個頻道的內容。
     *
     * @param channel 頻道物件。
     * @return 頻道描述；不是頻道時為 null。
     */
    private fun channelLine(channel: Any): String? {
        val type = channel::class.java
        val channelId = type.fieldOrNull("channelId")?.readFrom(channel) ?: return null
        val direction = if (type.simpleName.startsWith("C2S")) "to server" else "to client"
        val payload = (type.fieldOrNull("serializer")?.readFrom(channel) as? KSerializer<*>)?.descriptor?.serialName ?: "binary frame"
        val limit = type.fieldOrNull("maxPayloadBytes")?.readFrom(channel)?.let { " max $it bytes" } ?: ""
        return "$channelId ${type.simpleName} $direction $payload$limit"
    }

    /**
     * 列出每個實體類別的同步欄位：編號與型別。只有實體類別會登記同步欄位。
     *
     * @param classes mod 的類別名稱。
     * @return 依類別與編號排序的內容。
     */
    private fun trackedData(classes: List<String>): List<String> {
        val serializerNames = EntityDataSerializers::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) }
            .mapNotNull { field -> field.readStatic()?.let { it to field.name } }
            .toMap()
        return classes.mapNotNull(::loadOrNull).filter { Entity::class.java.isAssignableFrom(it) }.flatMap { type ->
            type.declaredFields
                .filter { Modifier.isStatic(it.modifiers) }
                .flatMap { field -> accessors(field.name, field.readStatic()) }
                .map { (name, accessor) ->
                    val id = checkNotNull(accessor.callFirst("id", "getId")) as Int
                    val serializer = accessor.callFirst("serializer", "getSerializer")
                    Triple(type.name.relativeName(), id, "$name: ${serializerNames[serializer] ?: serializer}")
                }
        }.sortedWith(compareBy({ it.first }, { it.second })).map { (owner, id, entry) -> "$owner #$id $entry" }
    }

    /**
     * 找出靜態欄位中的同步欄位。共用的輔助物件（例如移動動畫）把同步欄位放在自己的成員裡，因此往下讀一層。
     *
     * @param name 靜態欄位名稱。
     * @param value 靜態欄位的值。
     * @return 名稱與同步欄位。
     */
    private fun accessors(name: String, value: Any?): List<Pair<String, Any>> = when {
        value is EntityDataAccessor<*> -> listOf(name to value)
        value != null && value::class.java.name.startsWith(MOD_PACKAGE) && !value::class.java.isEnum ->
            value::class.java.declaredFields
                .filter { !Modifier.isStatic(it.modifiers) && EntityDataAccessor::class.java.isAssignableFrom(it.type) }
                .map { field -> "$name.${field.name}" to checkNotNull(field.readFrom(value)) }
        else -> emptyList()
    }

    /**
     * 列出所有名稱含 `NBT` 的字串常數，也就是寫進 NBT 的欄位名稱。
     *
     * @param classes mod 的類別名稱。
     * @return 依類別與常數名稱排序的內容。
     */
    private fun nbtKeys(classes: List<String>): List<String> = classes
        .filterNot { ".client." in it }
        .mapNotNull(::loadOrNull)
        .flatMap { type ->
            type.declaredFields
                .filter { Modifier.isStatic(it.modifiers) && Modifier.isFinal(it.modifiers) && it.type == String::class.java && "NBT" in it.name }
                .map { field -> "${type.name.relativeName()}.${field.name} = ${field.readStatic()}" }
        }
        .sorted()

    /** 有一筆玩家名稱的玩家身分資料。 */
    private fun playerIdentity(): CompoundTag = MahjongPlayerIdentitySavedData.create().apply {
        remember(UUID(0L, 1L), "PlayerOne")
    }.writeData(CompoundTag())

    /** 有一張桌子的位置索引。 */
    private fun tableLocations(): CompoundTag = MahjongTableLocationsSavedData.create().apply {
        val tableId = Uuid.fromLongs(0L, 1L)
        update(mapOf(tableId to TableLocationEntry(tableId = tableId, location = TableLocation("minecraft:overworld", 1, 2, 3), revision = 1L)))
    }.writeData(CompoundTag())

    /**
     * 寫出 NBT 的欄位與型別結構，不含值。
     *
     * @param tag 要寫出的 NBT。
     * @param path 目前的位置。
     * @return 每個欄位一行，依位置排序。
     */
    private fun shape(tag: Tag, path: String = ""): List<String> = when (tag) {
        is CompoundTag -> tag.tagKeys.sorted().flatMap { key -> shape(checkNotNull(tag.get(key)), "$path/$key") }
        is ListTag -> listOf("$path: list") + tag.flatMapIndexed { index, element -> if (index == 0) shape(element, "$path[]") else emptyList() }
        else -> listOf("$path: ${tag.type.name}")
    }

    /**
     * mod 主程式的所有類別名稱。
     *
     * @return 依名稱排序的類別名稱。
     */
    private fun modClasses(): List<String> {
        val root = Paths.get(MahjongChannels::class.java.protectionDomain.codeSource.location.toURI())
        val files = if (Files.isDirectory(root)) {
            Files.walk(root).use { stream -> stream.filter { it.toString().endsWith(CLASS_SUFFIX) }.map { root.relativize(it).toString() }.toList() }
        } else {
            JarFile(root.toFile()).use { jar -> jar.entries().toList().map { it.name }.filter { it.endsWith(CLASS_SUFFIX) } }
        }
        return files.map { it.removeSuffix(CLASS_SUFFIX).replace('\\', '.').replace('/', '.') }
            .filter { it.startsWith(MOD_PACKAGE) }
            .sorted()
    }

    /**
     * 載入類別，不初始化。
     *
     * @param name 類別名稱。
     * @return 類別；無法載入時為 null。
     */
    private fun loadOrNull(name: String): Class<*>? = runCatching { Class.forName(name, false, javaClass.classLoader) }.getOrNull()

    /** 去掉 mod 的套件前綴。 */
    private fun String.relativeName(): String = removePrefix(MOD_PACKAGE)

    /**
     * 讀取靜態欄位。
     *
     * @return 欄位的值。
     */
    private fun Field.readStatic(): Any? = readFrom(null)

    /**
     * 讀取欄位。
     *
     * @param owner 欄位所屬物件，靜態欄位為 null。
     * @return 欄位的值。
     */
    private fun Field.readFrom(owner: Any?): Any? {
        isAccessible = true
        return get(owner)
    }

    /**
     * 找出欄位，包含父類別宣告的欄位。
     *
     * @param name 欄位名稱。
     * @return 欄位；不存在時為 null。
     */
    private fun Class<*>.fieldOrNull(name: String): Field? = generateSequence(this) { it.superclass }.firstNotNullOfOrNull { type -> type.declaredFields.firstOrNull { it.name == name } }

    /**
     * 呼叫第一個存在的無參數方法。各 Minecraft 版本對同一個值使用不同的方法名稱。
     *
     * @param names 依序嘗試的方法名稱。
     * @return 方法的回傳值。
     */
    private fun Any.callFirst(vararg names: String): Any? {
        val method = names.firstNotNullOf { name -> javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 } }
        return method.invoke(this)
    }

    /** 只記錄宣告的收送方式。這個測試不送封包。 */
    private object DeclaringTransport : PacketTransport {
        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = error("This test sends no packets")

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = false

        override fun registerServerReceiver(channelId: Identifier, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = Unit
    }

    private companion object {
        /** mod 的套件前綴。 */
        const val MOD_PACKAGE: String = "com.doublemoon1119.mahjongcraft.platform.minecraft.mod."

        /** class 檔的副檔名。 */
        const val CLASS_SUFFIX: String = ".class"
    }
}
