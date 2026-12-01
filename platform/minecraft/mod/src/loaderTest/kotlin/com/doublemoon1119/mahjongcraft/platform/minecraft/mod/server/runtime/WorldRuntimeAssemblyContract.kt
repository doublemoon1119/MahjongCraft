@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.SeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.MahjongStoolSeatService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.StoolSeatServiceLookup
import net.minecraft.SharedConstants
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.thread.BlockableEventLoop
import net.minecraft.world.entity.Entity
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.Module
import sun.misc.Unsafe
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.Queue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 驗證正式組裝提供每次開啟存檔需要的物件，且程序常駐的物件不依賴開啟中的存檔。各正式載入器以自己的伺服器模組繼承並執行。
 *
 * 這份測試只由載入器模組編譯：伺服器模組包含載入器的服務，不使用載入器的模組無法提供。
 */
abstract class WorldRuntimeAssemblyContract {
    /** @return 載入器正式的伺服器端 Koin 模組。 */
    protected abstract fun serverModule(): Module

    /** 記錄向載入器註冊的接收器；不送出封包。 */
    protected val transport = RecordingPacketTransport()

    /** 頻道在建立時就需要收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /** 每個測試結束後清除全域 Koin 容器。 */
    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    /** 正式組裝能解析入口服務組與程序層的路由物件。 */
    @Test
    fun `the production graph provides the world entry services`() {
        val koin = startProduction()

        koin.get<WorldEntryServices>()
        koin.get<WorldEventRouter>()
        assertNull(koin.get<WorldRuntimeHolder>().find(allocate(DedicatedServer::class.java)))
    }

    /** Koin 把麻將凳 provider 與 [SeatProvider] 綁定到同一個物件，它的建構參數只有 [StoolSeatServiceLookup]，不含存檔的服務。 */
    @Test
    fun `the stool seat provider holds only a lookup`() {
        val koin = startProduction()

        val provider = koin.get<MahjongStoolSeatProvider>()

        assertSame(provider, koin.get<SeatProvider<*, *>>())
        val parameterTypes = MahjongStoolSeatProvider::class.java.constructors.single().parameterTypes.toList()
        assertEquals(listOf<Class<*>>(StoolSeatServiceLookup::class.java), parameterTypes)
    }

    /**
     * 解析座位 provider 與它的查找，都不會建立存檔的服務組，也不會建立凳子乘坐服務。
     *
     * 以 Koin 是否已建立這些單例判斷：查找的定義若在解析時就取用它們，測試會失敗。
     */
    @Test
    fun `the stool seat lookup never creates world services before a world opens`() {
        val koin = startProduction()

        koin.get<MahjongStoolSeatProvider>()
        koin.get<SeatProvider<*, *>>()
        koin.get<StoolSeatServiceLookup>()

        assertFalse(koin.isSingletonCreated(WorldEntryServices::class))
        assertFalse(koin.isSingletonCreated(MahjongStoolSeatService::class))
    }

    /**
     * 以測試用的事件來源觸發實際註冊的伺服器即將啟動回呼：執行環境從空的查找表建立並發布，在 started 之前手動送出的事件已送到這一次的執行環境。
     *
     * - 以正式服務不處理的 tick 開始事件觀察路由，避免空的區塊物件進入正式服務。
     * - 開啟的存檔為每個路由的頻道都登記了處理。
     */
    @Test
    fun `the about-to-start callback opens a world that receives events before started`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val server = allocate(DedicatedServer::class.java)
        val holder = koin.get<WorldRuntimeHolder>()
        assertNull(holder.find(server))

        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(holder.find(server))
        assertEquals(WorldPacketRoutes.serverChannels.toSet(), runtime.packets.registeredChannels())
        val received = mutableListOf<MinecraftServer>()
        runtime.events.onServerTickStart { received += it }
        loader.fire("onServerTickStart", server)

        assertEquals(listOf<MinecraftServer>(server), received)
    }

    /**
     * 經由實際的開存檔流程開啟的存檔，登記了開服、關服與玩家連線的正式處理。
     *
     * - started、stopping、玩家加入與玩家離線由開存檔流程自己登記；stopped 由牌譜查詢登記。
     * - 以監聽器所屬的類別辨認，只確認登記了處理；同一類別的不同處理不分辨，也不驗證處理的內容。
     * - 這些處理用到實際的存檔、牌譜與連線服務，執行結果由伺服器自動測試在真實伺服器上確認。
     */
    @Test
    fun `the opened world registers its start, stop and connection handling`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val server = allocate(DedicatedServer::class.java)

        loader.fire("onServerAboutToStart", server)
        val runtime = assertNotNull(koin.get<WorldRuntimeHolder>().find(server))

        val lifecycle = WorldRuntimeLifecycle::class.java.simpleName
        listOf("started", "stopping", "playerJoin", "playerDisconnect").forEach { event ->
            assertTrue(lifecycle in listenerOwners(runtime, event), "$event has no handling from $lifecycle")
        }
        assertTrue(HistoryQueryService::class.java.simpleName in listenerOwners(runtime, "stopped"))
    }

    /**
     * 同一個程序先後開啟兩次存檔，兩次登記的處理完全相同：程序共用的服務每次開啟都在新的存檔重新登記，不會只登記第一次。
     *
     * - 第一次從查找表撤除後才開第二次。這些測試的伺服器物件沒有經過建構，無法執行關服的收尾；實際關服後再開存檔由客戶端自動測試確認。
     * - 以每種事件的監聽器所屬類別依登記順序比較，封包處理比較登記的頻道。
     */
    @Test
    fun `every opening registers the same handling`() {
        val koin = startProduction()
        val loader = CapturingServerEvents()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(loader.events)
        val holder = koin.get<WorldRuntimeHolder>()
        val firstServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", firstServer)
        val first = assertNotNull(holder.find(firstServer))
        assertTrue(holder.clear(first))
        val secondServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", secondServer)
        val second = assertNotNull(holder.find(secondServer))

        val events = WorldServerEvents::class.java.declaredFields.filter { List::class.java.isAssignableFrom(it.type) }.map { it.name }
        assertTrue("tickEnd" in events)
        events.forEach { event ->
            assertEquals(listenerOwners(first, event), listenerOwners(second, event), "$event handling differs on the second opening")
        }
        assertEquals(first.packets.registeredChannels(), second.packets.registeredChannels())
    }

    /**
     * 列出執行環境某種事件的監聽器所屬的類別，依登記順序。
     *
     * @param runtime 執行環境。
     * @param event [WorldServerEvents] 保存這種事件監聽器的欄位名稱。
     * @return 類別的簡單名稱。
     */
    private fun listenerOwners(runtime: WorldRuntime, event: String): List<String> {
        val listeners = WorldServerEvents::class.java.getDeclaredField(event).apply { isAccessible = true }.get(runtime.events) as List<*>
        return listeners.map { listener -> checkNotNull(listener).javaClass.name.substringAfterLast('.').substringBefore('$') }
    }

    /** 上一次漏收 stopped 時，下一次開啟先撤除殘留的執行環境；組裝途中失敗時查找表保持為空，之後仍能正常開啟。 */
    @Test
    fun `a failed assembly leaves no runtime and never reaches the stale one`() {
        val koin = startProduction()
        val holder = koin.get<WorldRuntimeHolder>()
        val loader = CapturingServerEvents()
        val tool = FailingDevelopmentTool()
        WorldRuntimeLifecycle(koin = koin, developmentTools = listOf(tool)).install(loader.events)
        val staleServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", staleServer)
        val stale = assertNotNull(holder.find(staleServer))
        val staleTicks = mutableListOf<Unit>()
        stale.events.onServerTickEnd { staleTicks += Unit }

        tool.fail = true
        val failedServer = allocate(DedicatedServer::class.java)
        val failure = assertFailsWith<InvocationTargetException> { loader.fire("onServerAboutToStart", failedServer) }
        assertTrue(failure.targetException is IllegalStateException)
        assertNull(holder.find(failedServer))
        loader.fire("onServerTickEnd", failedServer)
        loader.fire("onServerStopped", failedServer)
        assertTrue(staleTicks.isEmpty())

        tool.fail = false
        val nextServer = allocate(DedicatedServer::class.java)
        loader.fire("onServerAboutToStart", nextServer)
        assertNotSame(stale, assertNotNull(holder.find(nextServer)))
    }

    /** 每次開啟存檔的事件登記與封包處理都是新的，不與上一次共用。 */
    @Test
    fun `each world runtime gets its own event and packet registrations`() {
        val koin = startProduction()
        val services = koin.get<WorldEntryServices>()

        val first = WorldRuntime(server = allocate(DedicatedServer::class.java), services = services)
        val second = WorldRuntime(server = allocate(DedicatedServer::class.java), services = services)

        assertNotSame(first.events, second.events)
        assertNotSame(first.packets, second.packets)
    }

    /** @return 以正式伺服器模組啟動的 Koin。 */
    protected fun startProduction(): Koin = startKoin {
        allowOverride(false)
        modules(serverModule())
    }.koin

    /**
     * 讓伺服器類別可以初始化。預設執行原版的初始化。
     *
     * - Forge 的原版初始化需要載入器的事件系統，測試中無法執行；不初始化也能配置這些測試用到的伺服器物件，所以 Forge 覆寫成不做事。
     * - NeoForge 的初始化會讀取載入器的模組清單，所以 NeoForge 先放一份空的清單再初始化。
     */
    protected open fun bootstrapMinecraft() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    /**
     * 配置一個不執行建構子的物件。這些測試只轉交它、不使用它。
     *
     * @param T 物件型別。
     * @param type 物件類別。
     * @return 空的物件。
     */
    protected fun <T> allocate(type: Class<T>): T {
        bootstrapMinecraft()
        return type.cast(unsafe().allocateInstance(type))
    }

    /** @return JDK 內部用來略過建構子配置物件的工具。 */
    private fun unsafe(): Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

    /**
     * 寫入略過建構子配置的物件的欄位。
     *
     * @param target 物件。
     * @param owner 宣告欄位的類別。
     * @param name 欄位名稱。
     * @param value 欄位值。
     */
    protected fun put(target: Any, owner: Class<*>, name: String, value: Any) {
        val unsafe = unsafe()
        @Suppress("DEPRECATION") // 測試以 JDK 內部工具寫入略過建構子的物件，沒有其他方式。
        unsafe.putObject(target, unsafe.objectFieldOffset(owner.getDeclaredField(name)), value)
    }

    /**
     * 配置一個工作佇列由測試控制的伺服器：排到伺服器執行緒的工作放進 [queue]，由測試決定何時執行。
     *
     * @param queue 伺服器的工作佇列。
     * @return 伺服器。
     */
    protected fun schedulingServer(queue: Queue<Runnable>): MinecraftServer {
        val server = allocate(DedicatedServer::class.java)
        put(server, BlockableEventLoop::class.java, "pendingRunnables", queue)
        return server
    }

    /**
     * 配置一個屬於 [server] 的玩家，只有識別碼。
     *
     * @param id 玩家識別碼。
     * @param server 玩家所在的伺服器。
     * @return 玩家。
     */
    protected fun player(id: Uuid, server: MinecraftServer): ServerPlayer {
        val player = allocate(ServerPlayer::class.java)
        put(player, Entity::class.java, "uuid", id.toJavaUuid())
        put(player, ServerPlayer::class.java, "server", server)
        return player
    }

    /** 記錄頻道宣告與接收器註冊的收送方式；不送出封包。 */
    protected class RecordingPacketTransport : PacketTransport {
        /** 以頻道識別碼為鍵的接收器。 */
        private val receivers = mutableMapOf<ResourceLocation, (MinecraftServer, ServerPlayer, FriendlyByteBuf) -> Unit>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) = error("Not used in these tests")

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerPlayer, FriendlyByteBuf) -> Unit) {
            check(receivers.put(channelId, receiver) == null) { "$channelId registered more than one receiver" }
        }

        /**
         * 取得頻道註冊的接收器。
         *
         * @param channel 頻道。
         * @return 接收器。
         */
        fun receiver(channel: C2SChannel<*>): (MinecraftServer, ServerPlayer, FriendlyByteBuf) -> Unit = receivers.getValue(channel.channelId)
    }

    /** 開發工具的世界掛鉤；[fail] 為 true 時在組裝途中丟例外。 */
    private class FailingDevelopmentTool : MahjongCraftDevelopmentEntrypoint {
        /** 下一次組裝是否失敗。 */
        var fail: Boolean = false

        override fun koinModules(): List<Module> = emptyList()

        override fun initialize(koin: Koin, events: ServerEvents) = Unit

        override fun initializeWorld(runtime: WorldRuntime, koin: Koin) {
            check(!fail) { "Injected world assembly failure" }
        }
    }

    /** 記錄註冊到載入器的監聽器，讓測試以方法名稱觸發。 */
    protected class CapturingServerEvents {
        /** 以方法名稱分組的監聽器。 */
        private val listeners = mutableMapOf<String, MutableList<Any>>()

        /** 交給被測物件的載入器事件。 */
        val events: ServerEvents = Proxy.newProxyInstance(
            ServerEvents::class.java.classLoader,
            arrayOf(ServerEvents::class.java),
        ) { _, method, arguments ->
            listeners.getOrPut(method.name) { mutableListOf() } += checkNotNull(arguments).single()
            null
        } as ServerEvents

        /**
         * 以參數呼叫某個事件的全部監聽器。
         *
         * @param name 事件方法名稱。
         * @param arguments 監聽器參數。
         */
        fun fire(name: String, vararg arguments: Any) {
            listeners[name].orEmpty().forEach { listener ->
                listener::class.java.methods.first { it.name == "invoke" && it.parameterCount == arguments.size }
                    .apply { isAccessible = true }
                    .invoke(listener, *arguments)
            }
        }
    }
}
