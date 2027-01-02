package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCandidates
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.replaceSavedData
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldSavedData
import net.minecraft.server.MinecraftServer

/**
 * 將單次 Minecraft server session 與桌子的桌面紀錄（[MahjongTableAdoptionSavedData]）接起來。
 *
 * - 接上（[attach]）：讀取存檔中的紀錄放進 [candidates]，之後每次存檔寫出當下擷取的內容。
 *   讀不懂時記錄並視為沒有紀錄，等於全部改為重建，不回報資料問題，也不讓世界載入失敗。
 * - 凍結（[freeze]）：停機時在第一個清除動作之前擷取一次，之後的寫出（包括最後一次存檔）都用這份內容。
 * - 解除（[detach]）：清除這次 session 的紀錄。已凍結的資料仍由世界在最後存檔時寫出。
 * - 都在伺服器主執行緒呼叫。
 *
 * @property candidates 讀檔後還沒判斷的紀錄。
 * @property capture 擷取目前的紀錄。
 * @property presentations 紀錄中的表演識別碼在接手判斷之前以候選放入，讓存檔中的一次性演出等待判斷。
 */
class TableAdoptionPersistence(
    private val candidates: TableAdoptionCandidates,
    private val capture: TableAdoptionCapture,
    private val presentations: ActiveTablePresentations,
) {
    /** 記錄讀取失敗。 */
    private val logger = mahjongCraftLogger(TableAdoptionPersistence::class)

    /** 目前 session 的資料。沒有接上時為 null。 */
    private var savedData: MahjongTableAdoptionSavedData? = null

    /** 這次 session 是否已凍結。 */
    private var frozen = false

    /**
     * 讀取 [server] 存檔中的紀錄並開始在存檔時寫出。
     *
     * @param server 目前的伺服器。
     */
    fun attach(server: MinecraftServer) {
        check(savedData == null) { "Table adoption persistence is already attached to a server session" }
        val data = try {
            loadSavedDataStrict(
                server = server,
                key = MahjongTableAdoptionSavedData.STORAGE_KEY,
                decode = MahjongTableAdoptionSavedData::fromNbt,
                create = MahjongTableAdoptionSavedData::create,
            )
        } catch (failure: Exception) {
            logger.warn("Mahjong table adoption data could not be read; tables will be rebuilt", failure)
            MahjongTableAdoptionSavedData.create().also { server.worldSavedData.replaceSavedData(MahjongTableAdoptionSavedData.STORAGE_KEY, it) }
        }
        val loaded = data.records()
        candidates.load(loaded)
        loaded.forEach { record ->
            val presented = record.presented ?: return@forEach
            presented.presentationKey?.let { key -> presentations.importCandidate(record.entry.tableId, presented.matchId, key) }
        }
        data.records = { capture.capture(server) }
        savedData = data
        frozen = false
        logger.debug("Attached table adoption persistence with {} saved table(s)", candidates.remaining().size)
    }

    /**
     * 擷取一次並固定之後寫出的內容。沒有接上時不做任何事。
     *
     * @param server 目前的伺服器。
     */
    fun freeze(server: MinecraftServer) {
        val data = savedData ?: return
        val captured = try {
            capture.capture(server)
        } catch (failure: Exception) {
            logger.warn("Could not record Mahjong tables for reuse after a reload; they will be rebuilt", failure)
            emptyList()
        }
        data.records = { captured }
        frozen = true
    }

    /** 清除這次 session 的紀錄並停止擷取。尚未凍結時改為不寫出任何紀錄。 */
    fun detach() {
        savedData?.let { data -> if (!frozen) data.records = { emptyList() } }
        savedData = null
        frozen = false
        candidates.clear()
    }
}
