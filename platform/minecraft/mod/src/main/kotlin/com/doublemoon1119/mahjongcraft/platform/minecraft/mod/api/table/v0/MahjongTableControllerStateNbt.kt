package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.migrateNbt
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag

/** 方塊實體 NBT 中放 MahjongCraft 桌子資料的子區塊名稱。 */
private const val NBT_KEY_ROOT: String = "MahjongCraftTable"

/** 桌子資料格式版本的 NBT 欄位名稱。 */
private const val NBT_KEY_VERSION: String = "Version"

/** 桌子資料目前的格式版本。 */
private const val FORMAT_VERSION: Int = 1

/** 穩定桌子 UUID 的 NBT 欄位名稱。 */
private const val NBT_KEY_TABLE_ID: String = "TableId"

/** 整桌呈現忙碌期限的 NBT 欄位名稱。 */
private const val NBT_KEY_PRESENTATION_BUSY_UNTIL_GAME_TIME: String = "PresentationBusyUntilGameTime"

/** 中途胡牌呈現忙碌期限的 NBT 欄位名稱。 */
private const val NBT_KEY_CONTINUING_WIN_PRESENTATION_BUSY_UNTIL_GAME_TIME: String = "ContinuingWinPresentationBusyUntilGameTime"

/** 桌上呈現場次的 NBT 欄位名稱。 */
private const val NBT_KEY_PRESENTED_MATCH_ID: String = "PresentedMatchId"

/**
 * 從方塊實體 NBT 還原麻將桌狀態。方塊實體在自己讀取存檔資料的方法中呼叫。
 *
 * - 沒有 MahjongCraft 桌子資料時（例如剛放下的桌子）保留目前的桌子 ID，清除呈現時間軸。
 * - 舊版資料先升級到目前版本再讀取。
 * - 資料存在但讀不懂時（桌子 ID 缺失或無效、較新的版本、升級步驟不完整），原始內容原樣保留並在存檔時寫回，
 *   桌子記為讀不懂，見 [MahjongTableControllerState.isUnreadable]。
 * - 呈現時間軸與呈現場次缺失或無效時當成沒有。
 *
 * @param nbt 方塊實體讀檔時取得的 NBT。
 */
fun MahjongTableControllerState.readNbt(nbt: CompoundTag) {
    readNbt(nbt, builtInTableMigrations())
}

/**
 * 以指定的升級鏈從方塊實體 NBT 還原麻將桌狀態，見公開的 [readNbt]。
 *
 * @param nbt 方塊實體讀檔時取得的 NBT。
 * @param migrations 桌子資料的升級鏈。
 */
internal fun MahjongTableControllerState.readNbt(nbt: CompoundTag, migrations: ConsecutiveMigrations<CompoundTag>) {
    val stored = nbt.get(NBT_KEY_ROOT)
    if (stored == null) {
        restore(tableId = null, presentationBusyUntilGameTime = 0L, continuingWinPresentationBusyUntilGameTime = 0L, presentedMatchId = null)
        return
    }
    val table = try {
        readTable(stored, migrations)
    } catch (error: IllegalArgumentException) {
        keepUnreadable(UnreadableTableData(stored.copy(), error.message ?: "invalid table data"))
        return
    } catch (error: PersistenceVersionException) {
        keepUnreadable(UnreadableTableData(stored.copy(), error.message ?: "unsupported table data version"))
        return
    }
    restore(
        tableId = table.storedTableId,
        presentationBusyUntilGameTime = table.getLong(NBT_KEY_PRESENTATION_BUSY_UNTIL_GAME_TIME),
        continuingWinPresentationBusyUntilGameTime = table.getLong(NBT_KEY_CONTINUING_WIN_PRESENTATION_BUSY_UNTIL_GAME_TIME),
        presentedMatchId = table.getString(NBT_KEY_PRESENTED_MATCH_ID)
            .takeIf(String::isNotBlank)
            ?.let { encoded -> parseCanonicalUuidOrNull(encoded) },
    )
}

/**
 * 把麻將桌狀態寫入方塊實體 NBT 的 MahjongCraft 子區塊。欄位名稱與格式由 MahjongCraft 決定。方塊實體在自己寫入存檔資料的方法中呼叫。
 *
 * 讀檔時讀不懂的桌子寫回當時讀到的原始內容。
 *
 * @param nbt 方塊實體存檔時接收欄位的 NBT。
 */
fun MahjongTableControllerState.writeNbt(nbt: CompoundTag) {
    val unreadable = unreadableData as? UnreadableTableData
    if (unreadable != null) {
        nbt.put(NBT_KEY_ROOT, unreadable.original.copy())
        return
    }
    nbt.put(
        NBT_KEY_ROOT,
        CompoundTag().apply {
            putInt(NBT_KEY_VERSION, FORMAT_VERSION)
            putString(NBT_KEY_TABLE_ID, tableId.toString())
            putLong(NBT_KEY_PRESENTATION_BUSY_UNTIL_GAME_TIME, presentationBusyUntilGameTime)
            putLong(NBT_KEY_CONTINUING_WIN_PRESENTATION_BUSY_UNTIL_GAME_TIME, continuingWinPresentationBusyUntilGameTime)
            presentedMatchId?.let { matchId -> putString(NBT_KEY_PRESENTED_MATCH_ID, matchId.toString()) }
        },
    )
}

/** 讀不懂的原因，沒有讀不懂時為 null。用於回報給管理員。 */
internal val MahjongTableControllerState.unreadableReason: String?
    get() = (unreadableData as? UnreadableTableData)?.reason

/**
 * 桌子資料內建的升級鏈。
 *
 * @return 目前版本、沒有升級步驟的升級鏈。
 */
internal fun builtInTableMigrations(): ConsecutiveMigrations<CompoundTag> = ConsecutiveMigrations(
    formatName = "mahjong table block data",
    currentVersion = FORMAT_VERSION,
)

/**
 * 檢查版本、升級到目前版本，並確認桌子 ID 可用。
 *
 * @param stored 方塊實體 NBT 中的 MahjongCraft 子區塊。
 * @param migrations 桌子資料的升級鏈。
 * @return 目前版本的桌子資料。
 * @throws IllegalArgumentException 子區塊不是 compound、沒有整數版本或桌子 ID 無效時。
 * @throws PersistenceVersionException 版本無效、較新或升級鏈不完整時。
 */
private fun readTable(stored: Tag, migrations: ConsecutiveMigrations<CompoundTag>): CompoundTag {
    require(stored is CompoundTag) { "Mahjong table data is not a compound" }
    require(stored.contains(NBT_KEY_VERSION, Tag.TAG_INT.toInt())) { "Mahjong table data has no version" }
    val table = migrations.migrateNbt(stored, NBT_KEY_VERSION)
    requireNotNull(table.storedTableId) { "Mahjong table data has no valid table ID" }
    return table
}

/** 桌子資料中的桌子 ID。缺失或無效時為 null。 */
private val CompoundTag.storedTableId
    get() = getString(NBT_KEY_TABLE_ID).takeIf(String::isNotBlank)?.let { encoded -> parseCanonicalUuidOrNull(encoded) }

/**
 * 讀不懂的桌子資料。
 *
 * @property original 讀檔時取得的原始子區塊，存檔時原樣寫回。
 * @property reason 讀不懂的原因。
 */
private class UnreadableTableData(
    val original: Tag,
    val reason: String,
)
