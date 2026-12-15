@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.completionCause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.deferredOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.performCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.RoomMemberCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.mojang.brigadier.arguments.StringArgumentType
import kotlinx.coroutines.future.asDeferred
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import java.util.Optional
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器自動測試的指令檢查：重新載入資料包、換掉指令分派器之後，指令仍在執行時查到開啟中的存檔。
 *
 * - 重新載入以伺服器回傳的 future 判斷完成，等待時不阻塞伺服器主執行緒。
 * - 之後每一項都在新的分派器上重新解析指令。
 * - 全部操作都在伺服器主執行緒上執行。
 *
 * @property server 目前伺服器。
 * @property world 取得所屬存檔的伺服器端服務。每次使用時查找。
 * @property candidates 補全使用的房間成員候選來源。
 */
internal class AutotestCommandChecks(
    private val server: MinecraftServer,
    private val world: () -> WorldEntryServices,
    private val candidates: RoomMemberCandidateResolver,
) {
    /**
     * 重新載入資料包，確認指令分派器換成新的。
     *
     * @return 重新載入成功且分派器換成新的時為 true。
     */
    suspend fun AutotestServerContext.reload(): Boolean {
        val before = server.commands.dispatcher
        val reload = server.reloadResources(server.packRepository.selectedIds).asDeferred()
        val done = awaitCheck("The data packs reload", "the data pack reload") { if (reload.isCompleted) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Reloading") }
        if (done == null) return false
        val error = reload.completionCause()
        if (!check("The data packs reload without an error", error == null, error?.toString())) return false
        return check("Reloading replaces the command dispatcher", server.commands.dispatcher !== before)
    }

    /**
     * 房主所在房間的 AI 候選隨房間成員變化：移除的 AI 不再出現，加入的 AI 出現，其他 AI 的候選不變。
     *
     * - 房間在開始時是滿的，所以先移除再加入。
     * - 每一次的候選都要和伺服器以房間成員列出的候選完全相同，並對照移除與加入的是哪一位。
     *
     * @param host 房主。
     * @param tableId 房主所在的等待中牌桌。
     */
    suspend fun AutotestServerContext.checkAiTargetSuggestions(host: ServerPlayer, tableId: Uuid) {
        val rooms = AutotestServerTable.rooms(world())
        val hostId = host.uuid.toKotlinUuid()
        val members = checkNotNull(world().roomRepository.getRoom(tableId)).aiPlayerIds
        val initial = expectedTargets(hostId)
        if (!check("The room has AI players", members.isNotEmpty() && initial.keys == members.toSet(), "$initial for $members")) return
        check("Every AI in the room is suggested as a strategy target", aiTargetSuggestions(host) == initial.values.toList(), "expected ${initial.values}")
        val removed = members.first()
        if (!awaitJob("An AI leaves the room", rooms.kick(host, removed))) return
        if (!check("An AI leaves the room", world().roomRepository.getRoom(tableId)?.aiPlayerIds?.contains(removed) == false)) return
        val afterKick = expectedTargets(hostId)
        val kickSuggestions = aiTargetSuggestions(host)
        check(
            name = "The removed AI is no longer suggested and the others stay",
            passed = removed !in afterKick && afterKick.keys == initial.keys - removed && kickSuggestions == afterKick.values.toList(),
            detail = "expected ${afterKick.values}, suggested $kickSuggestions",
        )
        if (!awaitJob("An AI joins the room", rooms.addAi(host, AutotestServerTable.AI_STRATEGY))) return
        if (!check("An AI joins the room", world().roomRepository.getRoom(tableId)?.aiPlayerIds?.size == members.size)) return
        val afterAdd = expectedTargets(hostId)
        val added = afterAdd.keys - afterKick.keys
        val addSuggestions = aiTargetSuggestions(host)
        check(
            name = "The added AI is suggested",
            passed = added.size == 1 && afterAdd.getValue(added.single()) in addSuggestions && addSuggestions == afterAdd.values.toList(),
            detail = "expected ${afterAdd.values}, suggested $addSuggestions",
        )
    }

    /**
     * 伺服器以房主目前的房間列出的 AI 候選，依候選順序。
     *
     * @param hostId 房主。
     * @return AI 成員對補全文字。
     */
    private suspend fun expectedTargets(hostId: Uuid): Map<Uuid, String> {
        val targets = candidates.listAiCandidates(hostId)
        return targets.associate { it.playerId to StringArgumentType.escapeIfRequired(it.token) }
    }

    /** 主控台的 `config show` 與 `history status` 回覆這個存檔的設定與牌譜狀態，滑鼠提示的內容直接寫在訊息中。 */
    suspend fun AutotestServerContext.checkConsoleCommands() {
        val console = CapturingSource()
        val source = console.stack(OP_PERMISSION_LEVEL)
        performCommand(server, source, "$ROOT config show")
        val config = console.replies.singleOrNull()
        val displayPath = world().configManager.displayPath
        check(
            name = "The console's config show reports this world's config file",
            passed = config != null && MinecraftConfigCommandKeys.CURRENT in config.keys() && displayPath in config.literals(),
            detail = "${config?.keys()} ${config?.literals()}",
        )
        check("The console's config show has no hover text", config != null && !config.hasHover())
        console.replies.clear()
        performCommand(server, source, "$ROOT history status")
        // 牌譜狀態在背景讀取，讀完才回覆。
        val status = awaitCheck("The console's history status replies", "the history status reply") {
            console.replies.firstOrNull { MinecraftConfigCommandKeys.HISTORY_STATUS in it.keys() }?.let { AutotestWaitOutcome.Ready(it) }
                ?: AutotestWaitOutcome.Pending("replies ${console.replies.map { it.keys() }}")
        }
        check(
            name = "The console's history status reports a connected database that records matches",
            passed = status != null &&
                listOf(
                    MinecraftConfigCommandKeys.HISTORY_CONNECTED,
                    MinecraftConfigCommandKeys.HISTORY_RECORDING_ENABLED,
                ).all { it in status.keys() },
            detail = "${console.replies.map { it.keys() }}",
        )
        check("The console's history status has no hover text", status != null && !status.hasHover())
    }

    /**
     * 同一個主控台來源只改變權限：有權限時 debug 子指令回覆這個存檔的設定，沒有權限時無法執行，也沒有回覆設定。
     *
     * 這個子指令預覽玩家看到的滑鼠提示，主控台也照樣收到提示，所以設定檔位置在提示內容中。
     */
    fun AutotestServerContext.checkDebugPermission() {
        val command = "$ROOT debug hovered_text server_config"
        val displayPath = world().configManager.displayPath
        val allowed = CapturingSource()
        val allowedResult = performCommand(server, allowed.stack(OP_PERMISSION_LEVEL), command)
        val reply = allowed.replies.singleOrNull()
        check(
            name = "An operator runs the debug subcommand and sees this world's config file",
            passed = allowedResult > 0 && reply != null && MinecraftConfigCommandKeys.SERVER_CONFIG in reply.keys() && displayPath in reply.hoverLiterals(),
            detail = "result $allowedResult, ${reply?.keys()} ${reply?.hoverLiterals()}",
        )
        val denied = CapturingSource()
        val deniedResult = performCommand(server, denied.stack(permission = 0), command)
        check(
            name = "A source without permission cannot run the debug subcommand",
            passed = deniedResult == 0 && denied.replies.none { MinecraftConfigCommandKeys.SERVER_CONFIG in it.keys() },
            detail = "result $deniedResult, ${denied.replies.map { it.keys() }}",
        )
    }

    /**
     * 在目前的分派器上取得 `room ai strategy <target>` 的補全候選。
     *
     * @param host 執行指令的房主。
     * @return 候選文字。
     */
    private suspend fun AutotestServerContext.aiTargetSuggestions(host: ServerPlayer): List<String> {
        val dispatcher = server.commands.dispatcher
        val parsed = dispatcher.parse("$ROOT room ai strategy ", host.createCommandSourceStack())
        val suggestions = dispatcher.getCompletionSuggestions(parsed).asDeferred()
        val result = awaitOutcome("the AI target suggestions") { deferredOutcome("the AI target suggestions", suggestions) }
        check(result is AutotestWaitResult.Ready) { "No suggestions: $result" }
        return result.value.list.map { it.text }
    }

    /** 沒有實體的指令來源，記錄收到的回覆。 */
    private inner class CapturingSource : CommandSource {
        /** 收到的回覆，依收到順序。 */
        val replies = CopyOnWriteArrayList<Component>()

        override fun sendSystemMessage(component: Component) {
            replies += component
        }

        override fun acceptsSuccess(): Boolean = true

        override fun acceptsFailure(): Boolean = true

        override fun shouldInformAdmins(): Boolean = false

        /**
         * 以這個來源建立指令來源。
         *
         * @param permission 權限等級。
         * @return 指令來源。
         */
        fun stack(permission: Int): CommandSourceStack = CommandSourceStack(
            this,
            Vec3.ZERO,
            Vec2.ZERO,
            server.overworld(),
            permission,
            SOURCE_NAME,
            Component.literal(SOURCE_NAME),
            server,
            null,
        )
    }

    private companion object {
        /** 本體指令的根。 */
        const val ROOT = MinecraftModMetadata.MOD_ID

        /** 管理員的權限等級，與主控台相同。 */
        const val OP_PERMISSION_LEVEL = 4

        /** 測試指令來源的名稱。 */
        const val SOURCE_NAME = "MahjongAutotest"

        /** @return 訊息與它的子訊息、翻譯參數中出現的翻譯鍵。 */
        fun Component.keys(): Set<String> = nodes().mapNotNull { (it.contents as? TranslatableContents)?.key }.toSet()

        /** @return 訊息與它的子訊息中直接寫出的文字，以及翻譯參數中的字串。 */
        fun Component.literals(): List<String> = nodes().flatMap { node ->
            when (val contents = node.contents) {
                is TranslatableContents -> contents.args.filterIsInstance<String>()
                else -> buildList { contents.visit(FormattedText.ContentConsumer<Unit> { text -> add(text).let { Optional.empty() } }) }
            }
        }

        /** @return 訊息各段滑鼠提示中直接寫出的文字。 */
        fun Component.hoverLiterals(): List<String> = nodes().mapNotNull { it.style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT) }.flatMap { it.literals() }

        /** @return 訊息中有任何一段帶滑鼠提示時為 true。 */
        fun Component.hasHover(): Boolean = nodes().any { it.style.hoverEvent != null }

        /** @return 訊息本身、子訊息與翻譯參數，深度優先。 */
        fun Component.nodes(): List<Component> = buildList {
            add(this@nodes)
            (contents as? TranslatableContents)?.args?.filterIsInstance<Component>()?.forEach { addAll(it.nodes()) }
            siblings.forEach { addAll(it.nodes()) }
        }
    }
}
