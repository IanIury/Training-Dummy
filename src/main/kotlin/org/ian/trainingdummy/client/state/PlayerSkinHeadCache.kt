package org.ian.trainingdummy.client.state

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.PlayerFaceRenderer
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.resources.DefaultPlayerSkin
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.SkullBlockEntity
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.max

/**
 * Local asynchronous cache for player skin face + 2nd hat layer textures.
 * Checks online ClientPacketListener PlayerInfo first, then falls back to
 * cached SkullBlockEntity profile lookup + SkinManager load with failure cooldown.
 */
object PlayerSkinHeadCache {

    private data class CacheEntry(
        val texture: ResourceLocation? = null,
        val loading: Boolean = false,
        val lastAttemptMs: Long = 0L
    )

    private const val RETRY_COOLDOWN_MS = 20_000L
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val validUsernameRegex = Regex("^[A-Za-z0-9_]{3,16}$")

    // Crash-safe 3D entity miniature cache & failure blacklist for non-player Ranking entries
    private var cachedEntityLevel: Level? = null
    private val entityPreviewCache = HashMap<String, Entity>()
    private val failedEntityPreviewIds = HashSet<String>()

    fun resolveSkinTexture(playerId: String, playerName: String): ResourceLocation? {
        if (playerId.equals("environment", ignoreCase = true) || playerName.equals("Environment", ignoreCase = true)) {
            return null
        }

        val mc = Minecraft.getInstance()
        val parsedUuid = runCatching { UUID.fromString(playerId) }.getOrNull()

        // 1. Fast path: online player info in current session
        val onlineInfo = if (parsedUuid != null) {
            mc.connection?.getPlayerInfo(parsedUuid)
        } else {
            mc.connection?.getPlayerInfo(playerName)
        }
        if (onlineInfo != null) {
            val onlineTex = onlineInfo.skin.texture()
            val key = "$playerId|$playerName"
            cache[key] = CacheEntry(texture = onlineTex, loading = false, lastAttemptMs = System.currentTimeMillis())
            return onlineTex
        }

        val key = "$playerId|$playerName"
        val existing = cache[key]
        if (existing?.texture != null) {
            return existing.texture
        }

        val now = System.currentTimeMillis()
        if (existing == null || (!existing.loading && (now - existing.lastAttemptMs) > RETRY_COOLDOWN_MS)) {
            if (parsedUuid != null || validUsernameRegex.matches(playerName)) {
                triggerAsyncFetch(key, parsedUuid, playerName, mc, now)
            } else {
                cache[key] = CacheEntry(
                    texture = DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(playerName.toByteArray())).texture(),
                    loading = false,
                    lastAttemptMs = now
                )
            }
        }

        val fallbackUuid = parsedUuid ?: UUID.nameUUIDFromBytes(playerName.toByteArray())
        return DefaultPlayerSkin.get(fallbackUuid).texture()
    }

    private fun triggerAsyncFetch(
        key: String,
        uuid: UUID?,
        playerName: String,
        mc: Minecraft,
        nowMs: Long
    ) {
        cache[key] = CacheEntry(texture = null, loading = true, lastAttemptMs = nowMs)
        try {
            val profileFuture = if (uuid != null) {
                SkullBlockEntity.fetchGameProfile(uuid)
            } else {
                SkullBlockEntity.fetchGameProfile(playerName)
            }
            profileFuture.thenComposeAsync({ optProfile ->
                val profile = optProfile.orElse(null)
                if (profile != null) {
                    mc.skinManager.getOrLoad(profile).thenApply { skin -> skin?.texture() }
                } else {
                    CompletableFuture.completedFuture<ResourceLocation?>(null)
                }
            }, mc).whenComplete { tex, err ->
                if (err == null && tex != null) {
                    cache[key] = CacheEntry(texture = tex, loading = false, lastAttemptMs = System.currentTimeMillis())
                } else {
                    cache[key] = CacheEntry(texture = null, loading = false, lastAttemptMs = System.currentTimeMillis())
                }
            }
        } catch (_: Throwable) {
            cache[key] = CacheEntry(texture = null, loading = false, lastAttemptMs = nowMs)
        }
    }

    /**
     * Draws the appropriate Ranking avatar:
     * - Player entries: player skin head + hat layer via PlayerFaceRenderer
     * - Environment entries: stylized warning badge
     * - Non-player entities (mobs, pets, modded summons): crash-safe 3D entity miniature
     *   reusing the Mimicry try/catch + blacklist + fallback pattern.
     */
    fun drawAttackerAvatar(
        guiGraphics: GuiGraphics,
        playerId: String,
        playerName: String,
        attackerEntityTypeId: String,
        attackerIsPlayer: Boolean,
        x: Float,
        y: Float,
        size: Int,
        theme: UiThemeProfile
    ) {
        val isEnv = attackerEntityTypeId.equals("environment", ignoreCase = true) ||
            playerId.equals("environment", ignoreCase = true)
        if (isEnv) {
            drawEnvironmentBadge(guiGraphics, x, y, size, theme)
            return
        }
        if (attackerIsPlayer || attackerEntityTypeId == "minecraft:player") {
            drawHead(guiGraphics, playerId, playerName, x, y, size, theme)
            return
        }
        drawEntityMiniatureSafe(guiGraphics, attackerEntityTypeId, x, y, size, theme)
    }

    private fun drawEnvironmentBadge(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        size: Int,
        theme: UiThemeProfile
    ) {
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            x,
            y,
            size.toFloat(),
            size.toFloat(),
            3f,
            UiThemeProfile.withOpacity(theme.semanticWarning, 0.20f),
            UiThemeProfile.withOpacity(theme.semanticWarning, 0.65f),
            1f
        )
        val iconSize = (size - 5f).coerceAtLeast(7f)
        ModernUiRenderer.drawVectorIcon(
            guiGraphics,
            VectorIcon.SPARKLES,
            x + (size - iconSize) * 0.5f,
            y + (size - iconSize) * 0.5f,
            iconSize,
            theme.semanticWarning,
            1.15f
        )
    }

    private fun drawEntityMiniatureSafe(
        guiGraphics: GuiGraphics,
        entityTypeId: String,
        x: Float,
        y: Float,
        size: Int,
        theme: UiThemeProfile
    ) {
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            x - 1f,
            y - 1f,
            size + 2f,
            size + 2f,
            3f,
            theme.effectiveColor(theme.panelBackground),
            UiThemeProfile.withOpacity(theme.accentSecondary, 0.65f),
            1f
        )
        guiGraphics.flush()

        val living = resolvePreviewEntity(entityTypeId) as? LivingEntity
        val renderedOk = if (living != null && entityTypeId !in failedEntityPreviewIds) {
            val prevBodyRot = living.yBodyRot
            val prevBodyRotO = living.yBodyRotO
            val prevYRot = living.yRot
            val prevYRotO = living.yRotO
            val prevHeadRot = living.yHeadRot
            val prevHeadRotO = living.yHeadRotO
            val prevXRot = living.xRot
            val prevXRotO = living.xRotO
            try {
                living.yBodyRot = 180f
                living.yBodyRotO = 180f
                living.yRot = 180f
                living.yRotO = 180f
                living.yHeadRot = 180f
                living.yHeadRotO = 180f
                living.xRot = 0f
                living.xRotO = 0f

                val bbH = living.bbHeight.coerceIn(0.4f, 6.0f)
                val bbW = living.bbWidth.coerceIn(0.4f, 6.0f)
                val maxExtent = max(bbH / 1.75f, bbW / 1.0f).coerceAtLeast(0.65f)
                val scale = (size * 0.48f / maxExtent).coerceIn(3.5f, size * 0.72f)
                val centerX = x + size * 0.5f
                val baseY = y + size - 1.5f

                val pose = Quaternionf()
                    .rotateZ(PI.toFloat())
                    .rotateX(Math.toRadians(10.0).toFloat())
                    .rotateY(Math.toRadians(28.0).toFloat())
                val camOrientation = Quaternionf().rotateX(Math.toRadians(12.0).toFloat())

                ModernUiRenderer.withScissor(guiGraphics, x.toInt(), y.toInt(), size, size) {
                    InventoryScreen.renderEntityInInventory(
                        guiGraphics,
                        centerX,
                        baseY,
                        scale,
                        Vector3f(0f, 0.05f, 0f),
                        pose,
                        camOrientation,
                        living
                    )
                    guiGraphics.flush()
                }
                true
            } catch (_: Throwable) {
                failedEntityPreviewIds.add(entityTypeId)
                false
            } finally {
                living.yBodyRot = prevBodyRot
                living.yBodyRotO = prevBodyRotO
                living.yRot = prevYRot
                living.yRotO = prevYRotO
                living.yHeadRot = prevHeadRot
                living.yHeadRotO = prevHeadRotO
                living.xRot = prevXRot
                living.xRotO = prevXRotO
            }
        } else {
            false
        }

        if (!renderedOk) {
            val iconSize = (size - 4f).coerceAtLeast(7f)
            ModernUiRenderer.drawVectorIcon(
                guiGraphics,
                VectorIcon.CUBE,
                x + (size - iconSize) * 0.5f,
                y + (size - iconSize) * 0.5f,
                iconSize,
                theme.accentSecondary,
                1.1f
            )
        }
    }

    private fun resolvePreviewEntity(entityTypeId: String): Entity? {
        if (entityTypeId.isBlank() || entityTypeId in failedEntityPreviewIds) return null
        val level = Minecraft.getInstance().level ?: return null
        if (cachedEntityLevel !== level) {
            cachedEntityLevel = level
            entityPreviewCache.clear()
        }
        entityPreviewCache[entityTypeId]?.let { return it }
        if (entityPreviewCache.size >= 48) {
            entityPreviewCache.clear()
        }
        return try {
            val rl = ResourceLocation.tryParse(entityTypeId)
            val created = if (rl != null && BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) {
                BuiltInRegistries.ENTITY_TYPE.get(rl).create(level)
            } else {
                null
            }
            if (created == null) {
                failedEntityPreviewIds.add(entityTypeId)
            } else {
                entityPreviewCache[entityTypeId] = created
            }
            created
        } catch (_: Throwable) {
            failedEntityPreviewIds.add(entityTypeId)
            null
        }
    }

    fun drawHead(
        guiGraphics: GuiGraphics,
        playerId: String,
        playerName: String,
        x: Float,
        y: Float,
        size: Int,
        theme: UiThemeProfile
    ) {
        val tex = resolveSkinTexture(playerId, playerName)
        if (tex == null) {
            drawEnvironmentBadge(guiGraphics, x, y, size, theme)
            return
        }

        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            x - 1f,
            y - 1f,
            size + 2f,
            size + 2f,
            2f,
            theme.effectiveColor(theme.panelBackground),
            theme.effectiveColor(theme.subtleBorder),
            1f
        )
        guiGraphics.flush()
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        guiGraphics.setColor(1f, 1f, 1f, 1f)
        PlayerFaceRenderer.draw(guiGraphics, tex, x.toInt(), y.toInt(), size)
    }

    fun clear() {
        cache.clear()
        entityPreviewCache.clear()
        failedEntityPreviewIds.clear()
        cachedEntityLevel = null
    }
}
