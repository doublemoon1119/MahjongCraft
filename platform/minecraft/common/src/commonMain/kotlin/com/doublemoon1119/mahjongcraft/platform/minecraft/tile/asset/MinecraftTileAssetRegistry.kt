package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileResources
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileSetAppearanceDefinition
/**
 * 管理 [TileTypeId] 對應 Minecraft 素材識別字串與資源描述的 runtime registry。擴充只透過 [MinecraftTileAssetRegistrar] 登記。
 *
 * 保存牌種 asset key、牌種資源與牌組共用外觀的完整資源 ID，不保存 Minecraft `Identifier` 或實際材質檔案。核心
 * `mahjong-logic` 不依賴此介面，由 Minecraft adapter 自行決定如何將資源 ID 解析成模型與貼圖。
 */
interface MinecraftTileAssetRegistry : MinecraftTileAssetRegistrar {

    /** 目前已登記牌組外觀識別碼的快照。 */
    val appearanceRegistrationKeys: Set<String>

    /** 目前已登記規則外觀綁定規則 ID 的快照。 */
    val ruleAppearanceBindingKeys: Set<String>

    /** 目前已登記牌組外觀的分離快照，供資源預載入使用。 */
    val registeredAppearances: List<MinecraftTileSetAppearanceDefinition>

    /** 凍結 registry。後續呼叫 [register] 將失敗。 */
    fun freeze()

    /**
     * 依 [typeId] 尋找對應的 asset key。尚未註冊時回傳 null。
     *
     * @param typeId 牌種的穩定識別碼。
     * @return 已登記的 asset key。未登記時為 `null`。
     */
    fun find(typeId: TileTypeId): String?

    /**
     * 依外觀樣式與基本牌面尋找素材 key。未登記時回傳 null，由呼叫端改用基本牌面的素材。
     *
     * @param styleId 牌張外觀樣式的完整 ID。
     * @param tile 基本牌面。
     * @return 已登記的素材 key。未登記時為 `null`。
     */
    fun findStyle(styleId: String, tile: Tile): String?

    /**
     * 依 asset key 尋找完整的貼圖與模型資源 ID。
     *
     * @param assetKey 要查詢的素材 key。
     * @return 已登記的資源描述。未登記時為 `null`。
     */
    fun findResources(assetKey: String): MinecraftTileResources?

    /**
     * 取得素材 key 所屬的基本牌面素材 key。外觀樣式的素材回傳其基本牌面的 key，其餘原樣回傳。
     *
     * @param assetKey 要查詢的素材 key。
     * @return 基本牌面的素材 key。
     */
    fun baseAssetKey(assetKey: String): String

    /**
     * 取得素材 key 代表的牌面，與 [toAssetKey] 相反。多個牌種共用素材 key 時，取得最先登記的牌種。
     * 裝飾用的麻將牌只記錄素材 key，因此顯示名稱不同的牌種應使用不同的素材 key，兩個 key 可以指定相同的圖案資源。
     *
     * @param assetKey 要查詢的素材 key。
     * @return 對應的牌面，外觀樣式的素材帶有樣式 ID。未知牌或未登記的 key 為 `null`。
     */
    fun findFace(assetKey: String): TileFaceView?

    /**
     * 依素材 key 尋找外觀樣式指定的牌身外觀。
     *
     * @param assetKey 要繪製的素材 key。
     * @return 樣式指定的牌組外觀。素材不屬於指定牌身的樣式時為 `null`，由呼叫端使用規則的牌組外觀。
     */
    fun findBodyAppearance(assetKey: String): MinecraftTileSetAppearanceDefinition?

    /**
     * 依外觀 ID 尋找牌組共用外觀。未登記時回傳 `null`。
     *
     * @param appearanceId 要查詢的牌組外觀識別碼。
     * @return 已登記的牌組外觀。找不到時為 `null`。
     */
    fun findAppearance(appearanceId: String): MinecraftTileSetAppearanceDefinition?

    /**
     * 依規則 ID 尋找牌組外觀。沒有綁定時回傳內建預設外觀。
     *
     * @param ruleModuleId 要查詢的規則模組識別碼。
     * @return 規則指定的牌組外觀，或已登記的內建預設外觀。
     */
    fun findAppearanceForRule(ruleModuleId: String): MinecraftTileSetAppearanceDefinition?

    /**
     * 是否有任何已註冊的擴充牌種對應到這個 asset key。供正規化外部輸入時判斷第三方 key 是否合法。
     *
     * @param assetKey 要查詢的素材 key。
     * @return 有對應牌種時為 `true`。
     */
    fun isRegisteredAssetKey(assetKey: String): Boolean

    /** 目前所有已註冊的 asset key。供指令 Tab 補全等需要列舉第三方牌種的場景使用。 */
    val registeredAssetKeys: Set<String>
}
