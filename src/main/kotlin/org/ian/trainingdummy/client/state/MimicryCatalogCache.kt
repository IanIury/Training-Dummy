package org.ian.trainingdummy.client.state

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.MobCategory
import org.ian.trainingdummy.core.engine.MimicrySearchEntry
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.platform.entity.EntityMimicryBridge
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Client-side catalog cache indexing every registered EntityType with:
 * - Current Minecraft language name (localizedName)
 * - Original English en_us name loaded directly from assets/<ns>/lang/en_us.json
 * - Mod ID (@namespace) and LivingEntity status (cached once per session)
 */
object MimicryCatalogCache {

    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, String>>() {}.type

    private var cachedLanguageCode: String = ""
    private var enUsMap: Map<String, String>? = null
    private val livingMiscCache = HashMap<String, Boolean>()
    private var cachedEntries: List<MimicrySearchEntry> = emptyList()
    private var entryById: Map<String, MimicrySearchEntry> = emptyMap()

    fun getEntries(): List<MimicrySearchEntry> {
        val mc = Minecraft.getInstance()
        val lang = runCatching { mc.languageManager.selected }.getOrDefault("en_us")
        if (cachedEntries.isEmpty() || cachedLanguageCode != lang) {
            rebuild(mc, lang)
        }
        return cachedEntries
    }

    fun findEntry(entityId: String): MimicrySearchEntry? {
        if (cachedEntries.isEmpty()) getEntries()
        return entryById[entityId]
    }

    fun invalidate() {
        cachedLanguageCode = ""
        enUsMap = null
        cachedEntries = emptyList()
        entryById = emptyMap()
    }

    private fun rebuild(mc: Minecraft, langCode: String) {
        val enMap = enUsMap ?: loadEnUsTranslations(mc).also { enUsMap = it }
        val level = mc.level
        val list = ArrayList<MimicrySearchEntry>(BuiltInRegistries.ENTITY_TYPE.size() + 1)
        val map = HashMap<String, MimicrySearchEntry>(BuiltInRegistries.ENTITY_TYPE.size() + 1)

        val defaultEntry = MimicrySearchEntry(
            entityId = EntityMimicryProfile.DEFAULT_ID,
            modId = "trainingdummy",
            localizedName = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.default_dummy"),
            englishName = "Training Dummy",
            category = "none",
            isLiving = true
        )
        list.add(defaultEntry)
        map[defaultEntry.entityId] = defaultEntry

        for (rl in BuiltInRegistries.ENTITY_TYPE.keySet().sortedBy { it.toString() }) {
            val id = rl.toString()
            val type = BuiltInRegistries.ENTITY_TYPE.get(rl)
            val locName = runCatching { type.description.string }.getOrDefault(rl.path)
            val descKey = runCatching { type.descriptionId }.getOrDefault("")
            val enName = enMap[descKey]?.takeIf { it.isNotBlank() } ?: prettyFallbackName(rl.path)
            val cat = runCatching { EntityMimicryBridge.inferCategory(type) }.getOrDefault("custom")
            val isLiving = resolveIsLiving(id, type, level)
            val entry = MimicrySearchEntry(
                entityId = id,
                modId = rl.namespace,
                localizedName = locName,
                englishName = enName,
                category = cat,
                isLiving = isLiving
            )
            list.add(entry)
            map[id] = entry
        }

        cachedLanguageCode = langCode
        cachedEntries = list
        entryById = map
    }

    private fun resolveIsLiving(id: String, type: EntityType<*>, level: net.minecraft.world.level.Level?): Boolean {
        if (type == EntityType.PLAYER || type == EntityType.ARMOR_STAND) return true
        if (type.category != MobCategory.MISC) return true
        livingMiscCache[id]?.let { return it }
        if (level == null) return false
        val living = try {
            type.create(level) is LivingEntity
        } catch (_: Throwable) {
            false
        }
        livingMiscCache[id] = living
        return living
    }

    private fun loadEnUsTranslations(mc: Minecraft): Map<String, String> {
        val out = HashMap<String, String>(2048)
        runCatching {
            val rm = mc.resourceManager
            for (ns in rm.namespaces) {
                val rl = ResourceLocation.fromNamespaceAndPath(ns, "lang/en_us.json")
                for (res in rm.getResourceStack(rl)) {
                    runCatching {
                        res.open().use { stream ->
                            InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                                val parsed: Map<String, String>? = gson.fromJson(reader, mapType)
                                parsed?.forEach { (k, v) ->
                                    if (k.startsWith("entity.") || k.startsWith("trainingdummy.")) {
                                        out[k] = v
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    private fun prettyFallbackName(path: String): String =
        path.substringAfterLast('/')
            .split('_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }
            .ifBlank { path }
}
