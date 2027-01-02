package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipAttempt
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipClaimResult
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.operatorPermissions
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import sun.misc.Unsafe
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 驗證 rule decision 的非同步補全在工作未開始就取消、執行中取消與查詢失敗時都會完成，回傳空的候選。 */
class DebugDecisionSuggestionTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** JDK 內部用來略過建構子配置物件的工具。 */
    private val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

    /** 工作在開始前就取消時，補全立即以空的候選完成。 */
    @Test
    fun `a cancelled scope completes the suggestions`() {
        val scope = TestScope().apply { cancel() }

        val suggestions = suggest(scope, BlockingMembership(CompletableDeferred()))

        assertTrue(suggestions.get().isEmpty)
    }

    /** 工作在等待查詢時被取消，補全以空的候選完成。 */
    @Test
    fun `cancelling a running query completes the suggestions`() {
        val scope = TestScope()
        val entered = CompletableDeferred<Unit>()
        val membership = BlockingMembership(entered)

        val suggestions = suggest(scope, membership)
        runBlocking { entered.await() }
        scope.cancel()

        assertTrue(suggestions.get().isEmpty)
    }

    /** 查詢失敗時，補全以空的候選完成。 */
    @Test
    fun `a failing query completes the suggestions`() {
        val suggestions = suggest(TestScope(), FailingMembership)

        assertTrue(suggestions.get().isEmpty)
    }

    /**
     * 以指定的作用域與玩家歸屬查詢建立 rule decision 補全。
     *
     * @param scope 執行查詢的作用域。
     * @param membership 玩家歸屬查詢。
     * @return 補全結果。
     */
    private fun suggest(scope: AppCoroutineScope, membership: PlayerMembershipRepository): CompletableFuture<Suggestions> {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val command = unsafe.allocateInstance(DebugDecisionCommand::class.java) as DebugDecisionCommand
        put(command, "scope", scope)
        put(command, "membershipRepository", membership)
        val method = DebugDecisionCommand::class.java.declaredMethods.single { it.name == "suggestFromPlayerRuleDecision" }.apply { isAccessible = true }
        val append: (Any?, Any?, Any?) -> Unit = { _, _, _ -> }
        @Suppress("UNCHECKED_CAST") // 方法回傳補全結果。
        return method.invoke(command, source(), SuggestionsBuilder("", 0), append) as CompletableFuture<Suggestions>
    }

    /**
     * 寫入物件的私有欄位。
     *
     * @param target 物件。
     * @param name 欄位名稱。
     * @param value 欄位值。
     */
    private fun put(target: Any, name: String, value: Any) {
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
    }

    /** @return 由一位玩家發出的指令來源。 */
    private fun source(): CommandSourceStack {
        val player = unsafe.allocateInstance(ServerPlayer::class.java) as ServerPlayer
        Entity::class.java.getDeclaredField("uuid").apply { isAccessible = true }.set(player, UUID.randomUUID())
        val silent = object : CommandSource {
            override fun sendSystemMessage(component: Component) = Unit

            override fun acceptsSuccess(): Boolean = false

            override fun acceptsFailure(): Boolean = false

            override fun shouldInformAdmins(): Boolean = false
        }
        return CommandSourceStack(
            silent,
            Vec3.ZERO,
            Vec2.ZERO,
            unsafe.allocateInstance(ServerLevel::class.java) as ServerLevel,
            operatorPermissions(ADMIN_PERMISSION_LEVEL),
            "test",
            Component.literal("test"),
            unsafe.allocateInstance(DedicatedServer::class.java) as DedicatedServer,
            player,
        )
    }

    /** 可取消、不記錄失敗的測試作用域。 */
    private class TestScope : AppCoroutineScope {
        override val coroutineContext: CoroutineContext = SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> }

        override fun cancel() {
            coroutineContext[Job]?.cancel()
        }

        override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean {
            cancel()
            return true
        }
    }

    /**
     * 查詢時通知 [entered] 後一直等待的玩家歸屬。
     *
     * @property entered 查詢開始時完成。
     */
    private class BlockingMembership(private val entered: CompletableDeferred<Unit>) : PlayerMembershipRepository {
        override suspend fun getVenueId(playerId: Uuid): Uuid? {
            entered.complete(Unit)
            CompletableDeferred<Unit>().await()
            return null
        }

        override suspend fun claim(playerId: Uuid, venueId: Uuid): Boolean = error("Unused")

        override suspend fun <T> attemptWithClaim(playerId: Uuid, venueId: Uuid, keepClaim: () -> Boolean, attempt: suspend () -> T): MembershipAttempt<T> = error("Unused")

        override suspend fun claimIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): MembershipClaimResult = error("Unused")

        override suspend fun release(playerId: Uuid, venueId: Uuid) = error("Unused")

        override suspend fun releaseIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): Boolean = error("Unused")

        override suspend fun replaceAll(venueIdsByPlayerId: Map<Uuid, Uuid>) = error("Unused")

        override suspend fun clearAll() = error("Unused")
    }

    /** 查詢一律失敗的玩家歸屬。 */
    private object FailingMembership : PlayerMembershipRepository {
        override suspend fun getVenueId(playerId: Uuid): Uuid? = error("Query failed")

        override suspend fun claim(playerId: Uuid, venueId: Uuid): Boolean = error("Unused")

        override suspend fun <T> attemptWithClaim(playerId: Uuid, venueId: Uuid, keepClaim: () -> Boolean, attempt: suspend () -> T): MembershipAttempt<T> = error("Unused")

        override suspend fun claimIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): MembershipClaimResult = error("Unused")

        override suspend fun release(playerId: Uuid, venueId: Uuid) = error("Unused")

        override suspend fun releaseIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): Boolean = error("Unused")

        override suspend fun replaceAll(venueIdsByPlayerId: Map<Uuid, Uuid>) = error("Unused")

        override suspend fun clearAll() = error("Unused")
    }

    /** 指令來源的權限等級。 */
    private companion object {
        /** 管理員權限等級。 */
        const val ADMIN_PERMISSION_LEVEL: Int = 4
    }
}
