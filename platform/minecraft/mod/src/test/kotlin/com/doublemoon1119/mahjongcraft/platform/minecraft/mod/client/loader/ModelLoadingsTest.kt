package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.unbakedModelOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.client.resources.model.UnbakedModel
import net.minecraft.server.packs.resources.ResourceManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** 驗證模型載入在每次重載時準備資料，並只為準備好的 ID 提供模型。 */
class ModelLoadingsTest {
    /** 準備後交出要額外載入的模型，並為這次準備的 ID 提供模型。其他 ID 交回原版。 */
    @Test
    fun `prepares each reload and resolves only prepared models`() {
        val first = unbakedModelOf(name = "test", json = "{}")
        val second = unbakedModelOf(name = "test", json = "{}")
        val loading = FixedModelLoading()
        ModelLoadings.add(loading)

        loading.next = PROVIDED to first
        assertEquals(listOf(PROVIDED), ModelLoadings.prepare(ResourceManager.Empty.INSTANCE))
        assertSame(first, ModelLoadings.resolve(PROVIDED))
        assertNull(ModelLoadings.resolve(resourceId("test", "other")))

        loading.next = PROVIDED to second
        ModelLoadings.prepare(ResourceManager.Empty.INSTANCE)
        assertSame(second, ModelLoadings.resolve(PROVIDED), "A later reload must replace the prepared models")
    }

    /** 每次重載只提供一個指定模型的測試用模型載入。 */
    private class FixedModelLoading : ModelLoading<Pair<Identifier, UnbakedModel>> {
        /** 下一次準備要提供的模型。 */
        lateinit var next: Pair<Identifier, UnbakedModel>

        override fun prepare(resourceManager: ResourceManager, executor: Executor): CompletableFuture<Pair<Identifier, UnbakedModel>> = CompletableFuture.supplyAsync({ next }, executor)

        override fun additionalModels(data: Pair<Identifier, UnbakedModel>): Collection<Identifier> = listOf(data.first)

        override fun resolveModel(data: Pair<Identifier, UnbakedModel>, id: Identifier): UnbakedModel? = data.second.takeIf { id == data.first }
    }

    private companion object {
        /** 程式提供的模型 ID。 */
        val PROVIDED = resourceId("test", "provided")
    }
}
