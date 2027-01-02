package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.createDetached
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.lacksBlockModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.lacksItemModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugDataPackFolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.acceptsNothing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.isBlockLootTableMissing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.loadedItemTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.loadedRecipeIngredients
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.locale.Language
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.world.item.crafting.Ingredient
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * 檢查本 mod 的資源：物品與方塊模型、實體繪製器、配方、進度、物品標籤、方塊戰利品表、聲音、翻譯與自訂著色器。
 *
 * - 發布的 JAR 含有完整的語系檔與聲音清單，由建置時的檢查負責。
 * - 這裡檢查遊戲實際載入的翻譯與聲音，涵蓋開發執行時同名的資源檔互相遮蓋的情況。
 */
internal object AutotestResourcesStep : AutotestStep {
    override val id: String = "resources"

    override suspend fun run(context: AutotestContext) {
        checkModels(context)
        checkEntityRenderers(context)
        checkServerData(context)
        checkSounds(context)
        checkMergedResources(context)
        context.check("Translucent figure shader is loaded", SceneEntityTranslucency.isShaderLoaded)
    }

    /**
     * 每個物品與方塊狀態都有自己的模型，不是缺少模型時的紫黑方塊。
     *
     * @param context 步驟環境。
     */
    private fun checkModels(context: AutotestContext) {
        val client = context.client
        val items = BuiltInRegistries.ITEM.filter { BuiltInRegistries.ITEM.getKey(it).namespace == NAMESPACE }
        val itemsWithoutModel = items.filter { lacksItemModel(client, it) }
            .map { BuiltInRegistries.ITEM.getKey(it).toString() }
        context.check("All ${items.size} items have models", itemsWithoutModel.isEmpty(), itemsWithoutModel.joinToString().ifEmpty { null })
        val states = BuiltInRegistries.BLOCK.filter { BuiltInRegistries.BLOCK.getKey(it).namespace == NAMESPACE }
            .flatMap { it.stateDefinition.possibleStates }
        val statesWithoutModel = states.filter { lacksBlockModel(client, it) }.map(Any::toString)
        context.check("All ${states.size} block states have models", statesWithoutModel.isEmpty(), statesWithoutModel.joinToString().ifEmpty { null })
    }

    /**
     * 每個實體類型都有繪製器。
     *
     * @param context 步驟環境。
     */
    private fun checkEntityRenderers(context: AutotestContext) {
        val client = context.client
        val level = client.level ?: return
        val types = BuiltInRegistries.ENTITY_TYPE.filter { BuiltInRegistries.ENTITY_TYPE.getKey(it).namespace == NAMESPACE }
        val withoutRenderer = types.filter { type ->
            val entity = type.createDetached(level) ?: return@filter false
            try {
                runCatching { client.entityRenderDispatcher.getRenderer(entity) }.getOrNull() == null
            } finally {
                entity.discard()
            }
        }.map { BuiltInRegistries.ENTITY_TYPE.getKey(it).toString() }
        context.check("All ${types.size} entity types have renderers", withoutRenderer.isEmpty(), withoutRenderer.joinToString().ifEmpty { null })
    }

    /**
     * 檢查伺服器載入了本 mod 的資料。
     *
     * - 資料包中的每個配方、進度與物品標籤，以及每個方塊的戰利品表都有載入。資料檔讀取失敗時原版只記錄錯誤並略過該檔案，
     *   所以逐一比對資料包中的檔案與伺服器載入的內容。
     * - 本 mod 配方的每一格材料都要有物品能放入。
     *
     * @param context 步驟環境。
     */
    private fun checkServerData(context: AutotestContext) {
        val server = context.client.singleplayerServer ?: return run { context.check("Integrated server is running", false) }
        val resources = server.resourceManager
        val recipeIngredients = loadedRecipeIngredients(server)
        checkDataFiles(context, label = "recipes", files = dataFileIds(resources, DebugDataPackFolders.RECIPES), isLoaded = recipeIngredients::containsKey)
        checkRecipeIngredients(context, recipeIngredients)
        val loadedAdvancements = server.advancements.allAdvancements.map { it.id }.toSet()
        checkDataFiles(
            context = context,
            label = "advancements",
            files = dataFileIds(resources, DebugDataPackFolders.ADVANCEMENTS),
            isLoaded = loadedAdvancements::contains,
        )
        val loadedTags = loadedItemTags()
        checkDataFiles(context, label = "item tags", files = dataFileIds(resources, DebugDataPackFolders.ITEM_TAGS), isLoaded = loadedTags::contains)
        val blocks = BuiltInRegistries.BLOCK.filter { BuiltInRegistries.BLOCK.getKey(it).namespace == NAMESPACE }
        val withoutLoot = blocks.filter { block -> isBlockLootTableMissing(server, block) }.map { BuiltInRegistries.BLOCK.getKey(it).toString() }
        context.check("All ${blocks.size} blocks have loot tables", withoutLoot.isEmpty(), withoutLoot.joinToString().ifEmpty { null })
    }

    /**
     * 本 mod 每個配方的每一格材料，都至少有一種物品能放入。
     *
     * - 配方引用的標籤不存在或是空的時，原版照樣載入配方，那一格卻沒有物品符合，配方永遠做不出來。
     *
     * @param context 步驟環境。
     * @param recipeIngredients 伺服器載入的配方與它的材料格。
     */
    private fun checkRecipeIngredients(context: AutotestContext, recipeIngredients: Map<Identifier, List<Ingredient>>) {
        val modRecipes = recipeIngredients.filterKeys { it.namespace == NAMESPACE }
        val unusable = modRecipes.mapNotNull { (id, ingredients) ->
            val emptySlots = ingredients.count(Ingredient::acceptsNothing)
            if (emptySlots == 0) null else "$id ($emptySlots slot(s))"
        }
        context.check(
            name = "Every ingredient of all ${modRecipes.size} recipes accepts an item",
            passed = modRecipes.isNotEmpty() && unusable.isEmpty(),
            detail = unusable.joinToString().ifEmpty { null },
        )
    }

    /**
     * 資料包中本 mod 命名空間下某類資料的檔案，換算成資料的識別碼。
     *
     * @param resources 伺服器的資源。
     * @param folder 這類資料的資料夾。
     * @return 資料的識別碼。
     */
    private fun dataFileIds(resources: ResourceManager, folder: String): List<Identifier> = resources.listResources(folder) { it.namespace == NAMESPACE && it.path.endsWith(JSON_SUFFIX) }.keys
        .map { resourceId(NAMESPACE, it.path.removePrefix("$folder/").removeSuffix(JSON_SUFFIX)) }

    /**
     * 檢查某類資料的每個檔案都已載入。
     *
     * @param context 步驟環境。
     * @param label 這類資料在報告中的名稱。
     * @param files 資料包中的檔案。
     * @param isLoaded 伺服器是否載入了這筆資料。
     */
    private fun checkDataFiles(context: AutotestContext, label: String, files: List<Identifier>, isLoaded: (Identifier) -> Boolean) {
        val missing = files.filterNot(isLoaded).map(Identifier::toString)
        context.check(
            name = "All ${files.size} $label are loaded",
            passed = files.isNotEmpty() && missing.isEmpty(),
            detail = missing.joinToString().ifEmpty { null },
        )
    }

    /**
     * `sounds.json` 指到的音檔都存在，遊戲也找得到每個聲音事件。
     *
     * @param context 步驟環境。
     */
    private fun checkSounds(context: AutotestContext) {
        val client = context.client
        val resources = client.resourceManager
        val events = resources.getResourceStack(resourceId(NAMESPACE, "sounds.json"))
            .flatMap { resource -> resource.openAsReader().use { JSON.parseToJsonElement(it.readText()).jsonObject.entries } }
        val unknownEvents = events.map { it.key }.filter { client.soundManager.getSoundEvent(resourceId(NAMESPACE, it)) == null }
        context.check("All ${events.size} sound events are known", unknownEvents.isEmpty(), unknownEvents.joinToString().ifEmpty { null })
        val files = events.flatMap { (_, definition) ->
            definition.jsonObject["sounds"]?.jsonArray.orEmpty().map { sound ->
                val name = if (sound is JsonPrimitive) sound.content else (sound as JsonObject).getValue("name").jsonPrimitive.content
                val isEvent = (sound as? JsonObject)?.get("type")?.jsonPrimitive?.content == "event"
                name to isEvent
            }
        }.filterNot { it.second }.map { it.first }.distinct()
        val missingFiles = files.filter { name ->
            val location = resourceId(if (':' in name) name.substringBefore(':') else NAMESPACE, "sounds/${name.substringAfter(':')}.ogg")
            resources.getResource(location).isEmpty
        }
        context.check("All ${files.size} sound files exist", missingFiles.isEmpty(), missingFiles.joinToString().ifEmpty { null })
    }

    /**
     * 建置合併的語系檔與聲音清單，每一個鍵在遊戲裡都找得到：英文翻譯都已載入，聲音事件都已登記。
     *
     * - 合併結果所在的資料夾由系統屬性 [MERGED_RESOURCES_PROPERTY] 指定，見建置的 `autotestSystemProperties`。
     * - 自動測試的遊戲語言是英文，所以只比對 `en_us.json`。
     *
     * @param context 步驟環境。
     */
    private fun checkMergedResources(context: AutotestContext) {
        val roots = System.getProperty(MERGED_RESOURCES_PROPERTY)?.split(File.pathSeparator)?.map(Path::of).orEmpty()
        val languageFiles = roots.flatMap { root -> mergedFiles(root, "lang/en_us.json") }
        val keys = languageFiles.flatMap { (_, file) -> JSON.parseToJsonElement(Files.readString(file)).jsonObject.keys }
        val language = Language.getInstance()
        val untranslated = keys.filterNot(language::has)
        context.check(
            name = "All ${keys.size} merged English translations are loaded",
            passed = keys.isNotEmpty() && untranslated.isEmpty(),
            detail = untranslated.take(MISSING_SAMPLE_SIZE).joinToString().ifEmpty { if (keys.isEmpty()) "No merged language file under $roots" else null },
        )
        val events = roots.flatMap { root -> mergedFiles(root, "sounds.json") }.flatMap { (namespace, file) ->
            JSON.parseToJsonElement(Files.readString(file)).jsonObject.keys.map { resourceId(namespace, it) }
        }
        val unregistered = events.filter { context.client.soundManager.getSoundEvent(it) == null }.map(Identifier::toString)
        context.check(
            name = "All ${events.size} merged sound events are known",
            passed = events.isNotEmpty() && unregistered.isEmpty(),
            detail = unregistered.take(MISSING_SAMPLE_SIZE).joinToString().ifEmpty { if (events.isEmpty()) "No merged sound event under $roots" else null },
        )
    }

    /**
     * 合併結果資料夾中每個命名空間的某個資源檔。
     *
     * @param root 合併結果所在的資料夾。
     * @param path 相對於命名空間資料夾的路徑，例如 `lang/en_us.json`。
     * @return 命名空間與檔案。
     */
    private fun mergedFiles(root: Path, path: String): List<Pair<String, Path>> {
        val assets = root.resolve("assets")
        if (!Files.isDirectory(assets)) return emptyList()
        return Files.list(assets).use { namespaces ->
            namespaces.toList().map { it.fileName.toString() to it.resolve(path) }.filter { Files.isRegularFile(it.second) }
        }
    }

    /** 建置傳入的系統屬性：合併後的語系檔與聲音清單所在的資料夾，以路徑分隔字元隔開。 */
    private const val MERGED_RESOURCES_PROPERTY: String = "mahjongcraft.autotest.mergedResources"

    /** 報告中最多列出幾個缺少的鍵。 */
    private const val MISSING_SAMPLE_SIZE: Int = 20

    /** 本 mod 的命名空間。 */
    private const val NAMESPACE: String = MinecraftModMetadata.MOD_ID

    /** 資料檔的副檔名。 */
    private const val JSON_SUFFIX: String = ".json"

    /** 讀取 `sounds.json` 的 JSON 設定。 */
    private val JSON = Json { ignoreUnknownKeys = true }
}
