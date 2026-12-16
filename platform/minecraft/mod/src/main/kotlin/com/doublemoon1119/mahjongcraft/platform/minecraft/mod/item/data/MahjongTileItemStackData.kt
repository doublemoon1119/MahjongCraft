package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.storeTileAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.storedTileAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MahjongTileItemData
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import net.minecraft.world.item.ItemStack
import org.koin.core.context.GlobalContext

/** 麻將牌 ItemStack 的牌面資料讀寫邊界。 */
object MahjongTileItemStackData {
    /**
     * 缺少牌面時使用配方預設牌。無效名稱交由牌面 registry 回退。
     *
     * @param stack 要讀取的麻將牌物品堆疊。
     * @return 正規化後的牌面 asset key。
     */
    fun read(stack: ItemStack): String = MahjongTileItemData.read(stack.storedTileAssetKey(), GlobalContext.get().get<MinecraftTileAssetRegistry>())

    /**
     * 以正規化名稱寫入牌面。
     *
     * @param stack 要更新的麻將牌物品堆疊。
     * @param assetKey 要保存的牌面 key。會由 registry 正規化。
     */
    fun write(stack: ItemStack, assetKey: String) {
        stack.storeTileAssetKey(MahjongTileItemData.write(assetKey, GlobalContext.get().get<MinecraftTileAssetRegistry>()))
    }
}
