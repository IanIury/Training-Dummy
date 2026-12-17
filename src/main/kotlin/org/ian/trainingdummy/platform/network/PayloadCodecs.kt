package org.ian.trainingdummy.platform.network

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.world.item.ItemStack
import org.ian.trainingdummy.platform.combat.WeaponStackCodec
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.engine.DpsRankingEntry
import org.ian.trainingdummy.core.engine.SingleHitRankingEntry
import org.ian.trainingdummy.core.engine.TankRankingEntry
import org.ian.trainingdummy.core.model.AccumulatorSession
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.ComparisonSnapshot
import org.ian.trainingdummy.core.model.ComparisonSortMetric
import org.ian.trainingdummy.core.model.DamageBreakdown
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.model.HitHistoryEntry
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.ProjectileMetrics
import org.ian.trainingdummy.core.model.PureArmorSetStats
import org.ian.trainingdummy.core.model.WeaponComparisonEntry
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.core.ui.CssColorMode
import org.ian.trainingdummy.core.ui.CssFillMode
import org.ian.trainingdummy.core.ui.CssOutlineStyle
import org.ian.trainingdummy.core.ui.FloatingDamageAnimation
import org.ian.trainingdummy.core.ui.FloatingDamageStyle
import org.ian.trainingdummy.core.ui.OutputDisplayMode
import org.ian.trainingdummy.core.ui.UiBorderStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile

/**
 * Compact binary and NBT codecs for core/ models over NeoForge FriendlyByteBuf.
 */
object PayloadCodecs {

    fun writeWeapon(buf: RegistryFriendlyByteBuf, w: WeaponDescriptor) {
        buf.writeUtf(w.itemId, 256)
        buf.writeUtf(w.displayName, 256)
        buf.writeBoolean(w.isRanged)
        buf.writeVarInt(w.categories.size)
        w.categories.forEach { buf.writeUtf(it, 128) }
        val exactStack = WeaponStackCodec.resolveExactItemStack(w, buf.registryAccess())
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, exactStack)
    }

    fun readWeapon(buf: RegistryFriendlyByteBuf): WeaponDescriptor {
        val id = buf.readUtf(256)
        val name = buf.readUtf(256)
        val ranged = buf.readBoolean()
        val count = buf.readVarInt().coerceIn(0, 64)
        val cats = linkedSetOf<String>()
        repeat(count) { cats.add(buf.readUtf(128)) }
        val decodedStack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
        val base = WeaponDescriptor(id, name, cats, ranged)
        return WeaponStackCodec.attachItemStack(base, decodedStack, buf.registryAccess())
    }

    fun writeMimicry(buf: FriendlyByteBuf, m: EntityMimicryProfile) {
        buf.writeUtf(m.entityTypeId, 256)
        buf.writeUtf(m.displayName, 256)
        buf.writeUtf(m.creatureCategory, 64)
        buf.writeVarInt(m.tags.size)
        m.tags.forEach { buf.writeUtf(it, 128) }
    }

    fun readMimicry(buf: FriendlyByteBuf): EntityMimicryProfile {
        val id = buf.readUtf(256)
        val name = buf.readUtf(256)
        val cat = buf.readUtf(64)
        val count = buf.readVarInt().coerceIn(0, 64)
        val tags = linkedSetOf<String>()
        repeat(count) { tags.add(buf.readUtf(128)) }
        return EntityMimicryProfile(id, name, cat, tags)
    }

    fun writeThemeProfile(buf: FriendlyByteBuf, t: UiThemeProfile) {
        buf.writeUtf(t.themeId, 64)
        buf.writeInt(t.overlayBackground)
        buf.writeInt(t.panelBackground)
        buf.writeInt(t.cardBackground)
        buf.writeInt(t.cardHoverBackground)
        buf.writeInt(t.subtleBorder)
        buf.writeInt(t.accentPrimary)
        buf.writeInt(t.accentSecondary)
        buf.writeInt(t.semanticSuccess)
        buf.writeInt(t.semanticWarning)
        buf.writeInt(t.semanticError)
        buf.writeInt(t.textPrimary)
        buf.writeInt(t.textSecondary)
        buf.writeInt(t.textMuted)
        buf.writeInt(t.shadowColor)
        buf.writeInt(t.scrollbarColor)
        buf.writeFloat(t.globalOpacity)
        buf.writeUtf(t.fontId, 128)
        buf.writeFloat(t.fontScale)
        buf.writeBoolean(t.fontShadow)
        buf.writeBoolean(t.fontUppercaseHeaders)
        buf.writeVarInt(t.borderStyle.ordinal)
        buf.writeInt(t.borderSecondaryColor)
        buf.writeFloat(t.borderWidth)
        buf.writeFloat(t.borderAnimationSpeed)
        buf.writeFloat(t.borderFadeAlpha)
        buf.writeNullable(t.frameThemeId) { b, v -> b.writeUtf(v, 64) }
        buf.writeVarInt(t.outputDisplayMode.ordinal)
        buf.writeFloat(t.worldPanelScale)
        buf.writeBoolean(t.worldPanelPlacement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD)
        buf.writeVarInt(t.worldPanelPlacement.ordinal)
        buf.writeFloat(t.worldPanelBaseTiltDeg)
        buf.writeFloat(t.worldPanelTimeoutSeconds)
        buf.writeBoolean(t.worldPanelAlwaysVisible)
        buf.writeVarInt(t.floatingStyle.ordinal)
        buf.writeInt(t.floatingPrimaryColor)
        buf.writeInt(t.floatingSecondaryColor)
        buf.writeInt(t.floatingOutlineColor)
        buf.writeFloat(t.floatingScale)
        buf.writeBoolean(t.floatingUseDamageTypeColor)
        buf.writeVarInt(t.floatingOutlineStyle.ordinal)
        buf.writeFloat(t.floatingOutlineWidth)
        buf.writeVarInt(t.floatingOutlineMode.ordinal)
        buf.writeVarInt(t.floatingTextFillMode.ordinal)
        buf.writeVarInt(t.floatingAnimation.ordinal)
        buf.writeBoolean(t.floatingBadgeEnabled)
        buf.writeFloat(t.floatingBadgeRadius)
        buf.writeFloat(t.floatingBadgeBorderWidth)
        buf.writeFloat(t.floatingBadgePadding)
        buf.writeVarInt(t.floatingBadgeBorderStyle.ordinal)
        buf.writeInt(t.floatingBadgeBgColor)
        buf.writeVarInt(t.panelFillMode.ordinal)
        buf.writeInt(t.panelFillSecondaryColor)
        buf.writeFloat(t.panelGradientAngleDeg)
        buf.writeBoolean(t.enablePanelScanlines)
        buf.writeBoolean(t.enableDropShadows)
        buf.writeBoolean(t.enableHoverScale)
        buf.writeBoolean(t.enableBorderPulse)
        buf.writeBoolean(t.enableAmbientParticles)
    }

    fun readThemeProfile(buf: FriendlyByteBuf): UiThemeProfile {
        val themeId = buf.readUtf(64).ifBlank { "dark_glass" }
        val overlayBg = buf.readInt()
        val panelBg = buf.readInt()
        val cardBg = buf.readInt()
        val cardHoverBg = buf.readInt()
        val subtleBorder = buf.readInt()
        val accentPrimary = buf.readInt()
        val accentSecondary = buf.readInt()
        val semSuccess = buf.readInt()
        val semWarning = buf.readInt()
        val semError = buf.readInt()
        val textPrimary = buf.readInt()
        val textSecondary = buf.readInt()
        val textMuted = buf.readInt()
        val shadowColor = buf.readInt()
        val scrollbarColor = buf.readInt()
        val globalOpacity = buf.readFloat()
        val fontId = UiThemeProfile.sanitizeFontId(buf.readUtf(128))
        val fontScale = buf.readFloat()
        val fontShadow = buf.readBoolean()
        val fontUpper = buf.readBoolean()
        val styles = UiBorderStyle.entries
        val borderStyle = styles[buf.readVarInt().coerceIn(0, styles.lastIndex)]
        val borderSec = buf.readInt()
        val borderW = buf.readFloat()
        val borderSpeed = buf.readFloat()
        val borderFade = buf.readFloat()
        val frameId = buf.readNullable { it.readUtf(64) }
        val modes = OutputDisplayMode.entries
        val outputMode = modes[buf.readVarInt().coerceIn(0, modes.lastIndex)]
        val wpScale = buf.readFloat()
        val wpBill = buf.readBoolean()
        val wpPlacements = org.ian.trainingdummy.core.ui.WorldPanelPlacement.entries
        val wpPlacement = wpPlacements[buf.readVarInt().coerceIn(0, wpPlacements.lastIndex)]
        val wpBaseTilt = buf.readFloat()
        val wpTimeout = buf.readFloat()
        val wpAlwaysVisible = buf.readBoolean()
        val floatStyles = FloatingDamageStyle.entries
        val floatingStyle = floatStyles[buf.readVarInt().coerceIn(0, floatStyles.lastIndex)]
        val floatingPrimary = buf.readInt()
        val floatingSecondary = buf.readInt()
        val floatingOutline = buf.readInt()
        val floatingScale = buf.readFloat()
        val floatingUseTypeColor = buf.readBoolean()
        val outlineStyles = CssOutlineStyle.entries
        val floatingOutlineStyle = outlineStyles[buf.readVarInt().coerceIn(0, outlineStyles.lastIndex)]
        val floatingOutlineWidth = buf.readFloat()
        val colorModes = CssColorMode.entries
        val floatingOutlineMode = colorModes[buf.readVarInt().coerceIn(0, colorModes.lastIndex)]
        val floatingTextFillMode = colorModes[buf.readVarInt().coerceIn(0, colorModes.lastIndex)]
        val anims = FloatingDamageAnimation.entries
        val floatingAnimation = anims[buf.readVarInt().coerceIn(0, anims.lastIndex)]
        val badgeEnabled = buf.readBoolean()
        val badgeRadius = buf.readFloat()
        val badgeBorderWidth = buf.readFloat()
        val badgePadding = buf.readFloat()
        val badgeBorderStyle = styles[buf.readVarInt().coerceIn(0, styles.lastIndex)]
        val badgeBgColor = buf.readInt()
        val fillModes = CssFillMode.entries
        val panelFillMode = fillModes[buf.readVarInt().coerceIn(0, fillModes.lastIndex)]
        val panelFillSecondary = buf.readInt()
        val panelGradientAngle = buf.readFloat()
        val panelScanlines = buf.readBoolean()
        val dropShadows = buf.readBoolean()
        val hoverScale = buf.readBoolean()
        val borderPulse = buf.readBoolean()
        val ambientParticles = buf.readBoolean()
        return UiThemeProfile(
            themeId = themeId,
            overlayBackground = overlayBg,
            panelBackground = panelBg,
            cardBackground = cardBg,
            cardHoverBackground = cardHoverBg,
            subtleBorder = subtleBorder,
            accentPrimary = accentPrimary,
            accentSecondary = accentSecondary,
            semanticSuccess = semSuccess,
            semanticWarning = semWarning,
            semanticError = semError,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            textMuted = textMuted,
            shadowColor = shadowColor,
            scrollbarColor = scrollbarColor,
            globalOpacity = globalOpacity,
            fontId = fontId,
            fontScale = fontScale,
            fontShadow = fontShadow,
            fontUppercaseHeaders = fontUpper,
            borderStyle = borderStyle,
            borderSecondaryColor = borderSec,
            borderWidth = borderW,
            borderAnimationSpeed = borderSpeed,
            borderFadeAlpha = borderFade,
            frameThemeId = frameId,
            outputDisplayMode = outputMode,
            worldPanelScale = wpScale,
            worldPanelBillboard = wpBill,
            worldPanelPlacement = wpPlacement,
            worldPanelBaseTiltDeg = wpBaseTilt,
            worldPanelTimeoutSeconds = wpTimeout,
            worldPanelAlwaysVisible = wpAlwaysVisible,
            floatingStyle = floatingStyle,
            floatingPrimaryColor = floatingPrimary,
            floatingSecondaryColor = floatingSecondary,
            floatingOutlineColor = floatingOutline,
            floatingScale = floatingScale,
            floatingUseDamageTypeColor = floatingUseTypeColor,
            floatingOutlineStyle = floatingOutlineStyle,
            floatingOutlineWidth = floatingOutlineWidth,
            floatingOutlineMode = floatingOutlineMode,
            floatingTextFillMode = floatingTextFillMode,
            floatingAnimation = floatingAnimation,
            floatingBadgeEnabled = badgeEnabled,
            floatingBadgeRadius = badgeRadius,
            floatingBadgeBorderWidth = badgeBorderWidth,
            floatingBadgePadding = badgePadding,
            floatingBadgeBorderStyle = badgeBorderStyle,
            floatingBadgeBgColor = badgeBgColor,
            panelFillMode = panelFillMode,
            panelFillSecondaryColor = panelFillSecondary,
            panelGradientAngleDeg = panelGradientAngle,
            enablePanelScanlines = panelScanlines,
            enableDropShadows = dropShadows,
            enableHoverScale = hoverScale,
            enableBorderPulse = borderPulse,
            enableAmbientParticles = ambientParticles
        ).coerced()
    }

    fun writeThemeTag(t: UiThemeProfile): CompoundTag = CompoundTag().apply {
        putString("ThemeId", t.themeId)
        putInt("OverlayBg", t.overlayBackground)
        putInt("PanelBg", t.panelBackground)
        putInt("CardBg", t.cardBackground)
        putInt("CardHoverBg", t.cardHoverBackground)
        putInt("SubtleBorder", t.subtleBorder)
        putInt("AccentPrimary", t.accentPrimary)
        putInt("AccentSecondary", t.accentSecondary)
        putInt("SemSuccess", t.semanticSuccess)
        putInt("SemWarning", t.semanticWarning)
        putInt("SemError", t.semanticError)
        putInt("TextPrimary", t.textPrimary)
        putInt("TextSecondary", t.textSecondary)
        putInt("TextMuted", t.textMuted)
        putInt("ShadowColor", t.shadowColor)
        putInt("ScrollbarColor", t.scrollbarColor)
        putFloat("GlobalOpacity", t.globalOpacity)
        putString("FontId", t.fontId)
        putFloat("FontScale", t.fontScale)
        putBoolean("FontShadow", t.fontShadow)
        putBoolean("FontUpper", t.fontUppercaseHeaders)
        putString("BorderStyle", t.borderStyle.name)
        putInt("BorderSec", t.borderSecondaryColor)
        putFloat("BorderWidth", t.borderWidth)
        putFloat("BorderSpeed", t.borderAnimationSpeed)
        putFloat("BorderFade", t.borderFadeAlpha)
        if (!t.frameThemeId.isNullOrBlank()) {
            putString("FrameThemeId", t.frameThemeId)
        }
        putString("OutputMode", t.outputDisplayMode.name)
        putFloat("WorldPanelScale", t.worldPanelScale)
        putBoolean("WorldPanelBillboard", t.worldPanelPlacement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD)
        putString("WorldPanelPlacement", t.worldPanelPlacement.name)
        putFloat("WorldPanelBaseTilt", t.worldPanelBaseTiltDeg)
        putFloat("WorldPanelTimeout", t.worldPanelTimeoutSeconds)
        putBoolean("WorldPanelAlwaysVisible", t.worldPanelAlwaysVisible)
        putString("FloatingStyle", t.floatingStyle.name)
        putInt("FloatingPrimary", t.floatingPrimaryColor)
        putInt("FloatingSecondary", t.floatingSecondaryColor)
        putInt("FloatingOutline", t.floatingOutlineColor)
        putFloat("FloatingScale", t.floatingScale)
        putBoolean("FloatingUseTypeColor", t.floatingUseDamageTypeColor)
        putString("FloatingOutlineStyle", t.floatingOutlineStyle.name)
        putFloat("FloatingOutlineWidth", t.floatingOutlineWidth)
        putString("FloatingOutlineMode", t.floatingOutlineMode.name)
        putString("FloatingTextFillMode", t.floatingTextFillMode.name)
        putString("FloatingAnim", t.floatingAnimation.name)
        putBoolean("FloatingBadgeEnabled", t.floatingBadgeEnabled)
        putFloat("FloatingBadgeRadius", t.floatingBadgeRadius)
        putFloat("FloatingBadgeBorderWidth", t.floatingBadgeBorderWidth)
        putFloat("FloatingBadgePadding", t.floatingBadgePadding)
        putString("FloatingBadgeBorderStyle", t.floatingBadgeBorderStyle.name)
        putInt("FloatingBadgeBg", t.floatingBadgeBgColor)
        putString("PanelFillMode", t.panelFillMode.name)
        putInt("PanelFillSecondary", t.panelFillSecondaryColor)
        putFloat("PanelGradientAngle", t.panelGradientAngleDeg)
        putBoolean("PanelScanlines", t.enablePanelScanlines)
        putBoolean("DropShadows", t.enableDropShadows)
        putBoolean("HoverScale", t.enableHoverScale)
        putBoolean("BorderPulse", t.enableBorderPulse)
        putBoolean("AmbientParticles", t.enableAmbientParticles)
    }

    fun readThemeTag(tag: CompoundTag): UiThemeProfile {
        val d = UiThemeProfile.DEFAULT
        val borderStyle = runCatching { UiBorderStyle.valueOf(tag.getString("BorderStyle")) }.getOrDefault(d.borderStyle)
        val outputMode = runCatching { OutputDisplayMode.valueOf(tag.getString("OutputMode")) }.getOrDefault(d.outputDisplayMode)
        val floatingStyle = if (tag.contains("FloatingStyle")) {
            runCatching { FloatingDamageStyle.valueOf(tag.getString("FloatingStyle")) }.getOrDefault(d.floatingStyle)
        } else d.floatingStyle
        val floatingOutlineStyle = if (tag.contains("FloatingOutlineStyle")) {
            runCatching { CssOutlineStyle.valueOf(tag.getString("FloatingOutlineStyle")) }.getOrDefault(d.floatingOutlineStyle)
        } else d.floatingOutlineStyle
        val floatingOutlineMode = if (tag.contains("FloatingOutlineMode")) {
            runCatching { CssColorMode.valueOf(tag.getString("FloatingOutlineMode")) }.getOrDefault(d.floatingOutlineMode)
        } else d.floatingOutlineMode
        val floatingTextFillMode = if (tag.contains("FloatingTextFillMode")) {
            runCatching { CssColorMode.valueOf(tag.getString("FloatingTextFillMode")) }.getOrDefault(d.floatingTextFillMode)
        } else d.floatingTextFillMode
        val floatingAnim = if (tag.contains("FloatingAnim")) {
            runCatching { FloatingDamageAnimation.valueOf(tag.getString("FloatingAnim")) }.getOrDefault(d.floatingAnimation)
        } else d.floatingAnimation
        val badgeBorderStyle = if (tag.contains("FloatingBadgeBorderStyle")) {
            runCatching { UiBorderStyle.valueOf(tag.getString("FloatingBadgeBorderStyle")) }.getOrDefault(d.floatingBadgeBorderStyle)
        } else d.floatingBadgeBorderStyle
        val panelFillMode = if (tag.contains("PanelFillMode")) {
            runCatching { CssFillMode.valueOf(tag.getString("PanelFillMode")) }.getOrDefault(d.panelFillMode)
        } else d.panelFillMode
        val wpBillboard = if (tag.contains("WorldPanelBillboard")) tag.getBoolean("WorldPanelBillboard") else d.worldPanelBillboard
        val wpPlacement = if (tag.contains("WorldPanelPlacement")) {
            runCatching { org.ian.trainingdummy.core.ui.WorldPanelPlacement.valueOf(tag.getString("WorldPanelPlacement")) }
                .getOrDefault(if (wpBillboard) org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD else org.ian.trainingdummy.core.ui.WorldPanelPlacement.FIXED_SIDE)
        } else {
            if (wpBillboard) org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD else org.ian.trainingdummy.core.ui.WorldPanelPlacement.FIXED_SIDE
        }

        return UiThemeProfile(
            themeId = tag.getString("ThemeId").ifBlank { d.themeId },
            overlayBackground = if (tag.contains("OverlayBg")) tag.getInt("OverlayBg") else d.overlayBackground,
            panelBackground = if (tag.contains("PanelBg")) tag.getInt("PanelBg") else d.panelBackground,
            cardBackground = if (tag.contains("CardBg")) tag.getInt("CardBg") else d.cardBackground,
            cardHoverBackground = if (tag.contains("CardHoverBg")) tag.getInt("CardHoverBg") else d.cardHoverBackground,
            subtleBorder = if (tag.contains("SubtleBorder")) tag.getInt("SubtleBorder") else d.subtleBorder,
            accentPrimary = if (tag.contains("AccentPrimary")) tag.getInt("AccentPrimary") else d.accentPrimary,
            accentSecondary = if (tag.contains("AccentSecondary")) tag.getInt("AccentSecondary") else d.accentSecondary,
            semanticSuccess = if (tag.contains("SemSuccess")) tag.getInt("SemSuccess") else d.semanticSuccess,
            semanticWarning = if (tag.contains("SemWarning")) tag.getInt("SemWarning") else d.semanticWarning,
            semanticError = if (tag.contains("SemError")) tag.getInt("SemError") else d.semanticError,
            textPrimary = if (tag.contains("TextPrimary")) tag.getInt("TextPrimary") else d.textPrimary,
            textSecondary = if (tag.contains("TextSecondary")) tag.getInt("TextSecondary") else d.textSecondary,
            textMuted = if (tag.contains("TextMuted")) tag.getInt("TextMuted") else d.textMuted,
            shadowColor = if (tag.contains("ShadowColor")) tag.getInt("ShadowColor") else d.shadowColor,
            scrollbarColor = if (tag.contains("ScrollbarColor")) tag.getInt("ScrollbarColor") else d.scrollbarColor,
            globalOpacity = if (tag.contains("GlobalOpacity")) tag.getFloat("GlobalOpacity").coerceIn(0.35f, 1.0f) else d.globalOpacity,
            fontId = UiThemeProfile.sanitizeFontId(if (tag.contains("FontId")) tag.getString("FontId") else d.fontId),
            fontScale = if (tag.contains("FontScale")) tag.getFloat("FontScale").coerceIn(0.75f, 1.35f) else d.fontScale,
            fontShadow = if (tag.contains("FontShadow")) tag.getBoolean("FontShadow") else d.fontShadow,
            fontUppercaseHeaders = if (tag.contains("FontUpper")) tag.getBoolean("FontUpper") else d.fontUppercaseHeaders,
            borderStyle = borderStyle,
            borderSecondaryColor = if (tag.contains("BorderSec")) tag.getInt("BorderSec") else d.borderSecondaryColor,
            borderWidth = if (tag.contains("BorderWidth")) tag.getFloat("BorderWidth").coerceIn(0.5f, 3.0f) else d.borderWidth,
            borderAnimationSpeed = if (tag.contains("BorderSpeed")) tag.getFloat("BorderSpeed").coerceIn(0.2f, 4.0f) else d.borderAnimationSpeed,
            borderFadeAlpha = if (tag.contains("BorderFade")) tag.getFloat("BorderFade").coerceIn(0.05f, 1.0f) else d.borderFadeAlpha,
            frameThemeId = if (tag.contains("FrameThemeId")) tag.getString("FrameThemeId").ifBlank { null } else null,
            outputDisplayMode = outputMode,
            worldPanelScale = if (tag.contains("WorldPanelScale")) tag.getFloat("WorldPanelScale").coerceIn(0.5f, 2.0f) else d.worldPanelScale,
            worldPanelBillboard = wpPlacement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD,
            worldPanelPlacement = wpPlacement,
            worldPanelBaseTiltDeg = if (tag.contains("WorldPanelBaseTilt")) kotlin.math.round(tag.getFloat("WorldPanelBaseTilt")).coerceIn(UiThemeProfile.MIN_BASE_TILT_DEG, UiThemeProfile.MAX_BASE_TILT_DEG) else d.worldPanelBaseTiltDeg,
            worldPanelTimeoutSeconds = if (tag.contains("WorldPanelTimeout")) tag.getFloat("WorldPanelTimeout").coerceIn(2.0f, 30.0f) else d.worldPanelTimeoutSeconds,
            worldPanelAlwaysVisible = if (tag.contains("WorldPanelAlwaysVisible")) tag.getBoolean("WorldPanelAlwaysVisible") else d.worldPanelAlwaysVisible,
            floatingStyle = floatingStyle,
            floatingPrimaryColor = if (tag.contains("FloatingPrimary")) tag.getInt("FloatingPrimary") else d.floatingPrimaryColor,
            floatingSecondaryColor = if (tag.contains("FloatingSecondary")) tag.getInt("FloatingSecondary") else d.floatingSecondaryColor,
            floatingOutlineColor = if (tag.contains("FloatingOutline")) tag.getInt("FloatingOutline") else d.floatingOutlineColor,
            floatingScale = if (tag.contains("FloatingScale")) tag.getFloat("FloatingScale").coerceIn(0.6f, 2.0f) else d.floatingScale,
            floatingUseDamageTypeColor = if (tag.contains("FloatingUseTypeColor")) tag.getBoolean("FloatingUseTypeColor") else d.floatingUseDamageTypeColor,
            floatingOutlineStyle = floatingOutlineStyle,
            floatingOutlineWidth = if (tag.contains("FloatingOutlineWidth")) tag.getFloat("FloatingOutlineWidth").coerceIn(0.5f, 3.0f) else d.floatingOutlineWidth,
            floatingOutlineMode = floatingOutlineMode,
            floatingTextFillMode = floatingTextFillMode,
            floatingAnimation = floatingAnim,
            floatingBadgeEnabled = if (tag.contains("FloatingBadgeEnabled")) tag.getBoolean("FloatingBadgeEnabled") else d.floatingBadgeEnabled,
            floatingBadgeRadius = if (tag.contains("FloatingBadgeRadius")) tag.getFloat("FloatingBadgeRadius").coerceIn(0f, 12f) else d.floatingBadgeRadius,
            floatingBadgeBorderWidth = if (tag.contains("FloatingBadgeBorderWidth")) tag.getFloat("FloatingBadgeBorderWidth").coerceIn(0f, 3f) else d.floatingBadgeBorderWidth,
            floatingBadgePadding = if (tag.contains("FloatingBadgePadding")) tag.getFloat("FloatingBadgePadding").coerceIn(1f, 10f) else d.floatingBadgePadding,
            floatingBadgeBorderStyle = badgeBorderStyle,
            floatingBadgeBgColor = if (tag.contains("FloatingBadgeBg")) tag.getInt("FloatingBadgeBg") else d.floatingBadgeBgColor,
            panelFillMode = panelFillMode,
            panelFillSecondaryColor = if (tag.contains("PanelFillSecondary")) tag.getInt("PanelFillSecondary") else d.panelFillSecondaryColor,
            panelGradientAngleDeg = if (tag.contains("PanelGradientAngle")) tag.getFloat("PanelGradientAngle") else d.panelGradientAngleDeg,
            enablePanelScanlines = if (tag.contains("PanelScanlines")) tag.getBoolean("PanelScanlines") else d.enablePanelScanlines,
            enableDropShadows = if (tag.contains("DropShadows")) tag.getBoolean("DropShadows") else d.enableDropShadows,
            enableHoverScale = if (tag.contains("HoverScale")) tag.getBoolean("HoverScale") else d.enableHoverScale,
            enableBorderPulse = if (tag.contains("BorderPulse")) tag.getBoolean("BorderPulse") else d.enableBorderPulse,
            enableAmbientParticles = if (tag.contains("AmbientParticles")) tag.getBoolean("AmbientParticles") else d.enableAmbientParticles
        ).coerced()
    }

    fun writeDummyConfig(buf: FriendlyByteBuf, c: DummyConfig) {
        buf.writeUtf(c.tier.id, 32)
        buf.writeUtf(c.activeMode.id, 32)
        buf.writeBoolean(c.floatingDamageEnabled)
        buf.writeDouble(c.tankMaxHp)
        buf.writeLong(c.dpsWindowMs)
        buf.writeLong(c.dpsInactivityResetMs)
        writeMimicry(buf, c.mimicryProfile)
        buf.writeUtf(c.customName, 128)
        buf.writeNullable(c.themeProfile) { b, t -> writeThemeProfile(b, t) }
        buf.writeBoolean(c.allowWorldRightClickEquip)
        buf.writeBoolean(c.openMenuOnlyFromBase)
        buf.writeUtf(c.behaviorMode.id, 32)
    }

    fun readDummyConfig(buf: FriendlyByteBuf): DummyConfig = DummyConfig(
        tier = DummyTier.fromId(buf.readUtf(32)),
        activeMode = CombatMode.fromId(buf.readUtf(32)),
        floatingDamageEnabled = buf.readBoolean(),
        tankMaxHp = buf.readDouble(),
        dpsWindowMs = buf.readLong(),
        dpsInactivityResetMs = buf.readLong(),
        mimicryProfile = readMimicry(buf),
        customName = buf.readUtf(128),
        themeProfile = buf.readNullable { readThemeProfile(it) },
        allowWorldRightClickEquip = buf.readBoolean(),
        openMenuOnlyFromBase = buf.readBoolean(),
        behaviorMode = org.ian.trainingdummy.core.model.DummyBehaviorMode.fromId(buf.readUtf(32))
    )

    fun writeDamageBreakdown(buf: FriendlyByteBuf, b: DamageBreakdown) {
        buf.writeDouble(b.rawDamage)
        buf.writeDouble(b.preMitigationDamage)
        buf.writeDouble(b.finalDamage)
        buf.writeBoolean(b.isCritical)
        buf.writeDouble(b.criticalMultiplier)
        buf.writeBoolean(b.wasBlockedByShield)
        buf.writeDouble(b.shieldBlockedAmount)
        buf.writeUtf(b.damageType.id, 256)
        buf.writeUtf(b.damageType.displayName, 256)
        buf.writeUtf(b.damageType.category.id, 32)
        buf.writeBoolean(b.damageType.bypassesArmor)
        buf.writeBoolean(b.damageType.bypassesShield)
        buf.writeBoolean(b.damageType.bypassesEnchantments)
        buf.writeVarInt(b.steps.size)
        for (step in b.steps) {
            buf.writeVarInt(step.type.ordinal)
            buf.writeUtf(step.label, 256)
            buf.writeDouble(step.delta)
            buf.writeBoolean(step.multiplier != null)
            if (step.multiplier != null) buf.writeDouble(step.multiplier)
            buf.writeBoolean(step.sourceId != null)
            if (step.sourceId != null) buf.writeUtf(step.sourceId, 256)
            buf.writeBoolean(step.level != null)
            if (step.level != null) buf.writeVarInt(step.level)
        }
    }

    fun readDamageBreakdown(buf: FriendlyByteBuf): DamageBreakdown {
        val raw = buf.readDouble()
        val preMit = buf.readDouble()
        val finalDmg = buf.readDouble()
        val isCrit = buf.readBoolean()
        val critMult = buf.readDouble()
        val blocked = buf.readBoolean()
        val shieldAmt = buf.readDouble()
        val dt = DamageTypeDescriptor(
            id = buf.readUtf(256),
            displayName = buf.readUtf(256),
            category = DamageCategory.fromId(buf.readUtf(32)),
            bypassesArmor = buf.readBoolean(),
            bypassesShield = buf.readBoolean(),
            bypassesEnchantments = buf.readBoolean()
        )
        val count = buf.readVarInt().coerceIn(0, 64)
        val steps = ArrayList<DamageStep>(count)
        val stepTypes = DamageStepType.entries
        repeat(count) {
            val ord = buf.readVarInt().coerceIn(0, stepTypes.lastIndex)
            val label = buf.readUtf(256)
            val delta = buf.readDouble()
            val mult = if (buf.readBoolean()) buf.readDouble() else null
            val srcId = if (buf.readBoolean()) buf.readUtf(256) else null
            val lvl = if (buf.readBoolean()) buf.readVarInt() else null
            steps.add(DamageStep(stepTypes[ord], label, delta, mult, srcId, lvl))
        }
        return DamageBreakdown(raw, preMit, finalDmg, isCrit, critMult, blocked, shieldAmt, dt, steps)
    }

    fun writeHitRecord(buf: RegistryFriendlyByteBuf, h: HitRecord) {
        buf.writeLong(h.hitId)
        buf.writeLong(h.timestampMs)
        buf.writeUtf(h.attackerId, 64)
        buf.writeUtf(h.attackerName, 128)
        writeWeapon(buf, h.weapon)
        writeDamageBreakdown(buf, h.breakdown)
        buf.writeDouble(h.dummyMaxHp)
        buf.writeBoolean(h.projectileMetrics != null)
        h.projectileMetrics?.let { p ->
            buf.writeUtf(p.projectileTypeId, 256)
            buf.writeUtf(p.projectileDisplayName, 256)
            buf.writeDouble(p.distanceBlocks)
            buf.writeDouble(p.impactSpeedBlocksPerTick)
            buf.writeLong(p.flightDurationMs)
            buf.writeBoolean(p.isHeadshot)
        }
        writeMimicry(buf, h.mimickedEntity)
        buf.writeUtf(h.armorProfileSignature, 512)
        buf.writeUtf(h.pureArmorSet.signature, 512)
        buf.writeUtf(h.pureArmorSet.summaryLabel, 256)
        buf.writeDouble(h.pureArmorSet.armorPoints)
        buf.writeDouble(h.pureArmorSet.armorToughness)
        buf.writeDouble(h.pureArmorSet.protectionEpf)
        buf.writeBoolean(h.dummyHasAnyEquipment)
        buf.writeUtf(h.attackerEntityTypeId, 256)
        buf.writeBoolean(h.attackerIsPlayer)
        buf.writeBoolean(!h.ownerName.isNullOrBlank())
        h.ownerName?.takeIf { it.isNotBlank() }?.let { buf.writeUtf(it, 128) }
    }

    fun readHitRecord(buf: RegistryFriendlyByteBuf): HitRecord {
        val hitId = buf.readLong()
        val ts = buf.readLong()
        val attId = buf.readUtf(64)
        val attName = buf.readUtf(128)
        val weapon = readWeapon(buf)
        val breakdown = readDamageBreakdown(buf)
        val maxHp = buf.readDouble()
        val proj = if (buf.readBoolean()) {
            ProjectileMetrics(
                projectileTypeId = buf.readUtf(256),
                projectileDisplayName = buf.readUtf(256),
                distanceBlocks = buf.readDouble(),
                impactSpeedBlocksPerTick = buf.readDouble(),
                flightDurationMs = buf.readLong(),
                isHeadshot = buf.readBoolean()
            )
        } else null
        val mimic = readMimicry(buf)
        val armorSig = buf.readUtf(512)
        val pureArmor = PureArmorSetStats(
            signature = buf.readUtf(512),
            summaryLabel = buf.readUtf(256),
            armorPoints = buf.readDouble(),
            armorToughness = buf.readDouble(),
            protectionEpf = buf.readDouble()
        )
        val hasEquip = buf.readBoolean()
        val attackerEntityTypeId = buf.readUtf(256)
        val attackerIsPlayer = buf.readBoolean()
        val ownerName = if (buf.readBoolean()) buf.readUtf(128) else null
        return HitRecord(
            hitId, ts, attId, attName, weapon, breakdown, maxHp, proj, mimic, armorSig, pureArmor, hasEquip,
            attackerEntityTypeId, attackerIsPlayer, ownerName
        )
    }

    fun writeDpsSession(buf: FriendlyByteBuf, s: DpsSession) {
        buf.writeBoolean(s.isActive)
        buf.writeLong(s.startTimeMs)
        buf.writeLong(s.lastHitTimeMs)
        buf.writeDouble(s.totalDamage)
        buf.writeDouble(s.totalRawDamage)
        buf.writeDouble(s.totalMitigatedDamage)
        buf.writeVarInt(s.hitCount)
        buf.writeDouble(s.currentWindowDps)
        buf.writeDouble(s.averageDps)
        buf.writeDouble(s.peakDps)
        buf.writeDouble(s.highestHit)
        buf.writeDouble(s.lastHitDamage)
        buf.writeDouble(s.combatDurationSeconds)
        buf.writeDouble(s.idleRemainingSeconds)
    }

    fun readDpsSession(buf: FriendlyByteBuf): DpsSession = DpsSession(
        isActive = buf.readBoolean(),
        startTimeMs = buf.readLong(),
        lastHitTimeMs = buf.readLong(),
        totalDamage = buf.readDouble(),
        totalRawDamage = buf.readDouble(),
        totalMitigatedDamage = buf.readDouble(),
        hitCount = buf.readVarInt(),
        currentWindowDps = buf.readDouble(),
        averageDps = buf.readDouble(),
        peakDps = buf.readDouble(),
        highestHit = buf.readDouble(),
        lastHitDamage = buf.readDouble(),
        combatDurationSeconds = buf.readDouble(),
        idleRemainingSeconds = buf.readDouble()
    )

    fun writeAccumulatorSession(buf: FriendlyByteBuf, a: AccumulatorSession) {
        buf.writeDouble(a.totalDamage)
        buf.writeDouble(a.totalRawDamage)
        buf.writeDouble(a.totalMitigatedDamage)
        buf.writeVarInt(a.hitCount)
        buf.writeDouble(a.highestHit)
        buf.writeDouble(a.lastHitDamage)
        buf.writeLong(a.firstHitTimeMs)
        buf.writeLong(a.lastHitTimeMs)
    }

    fun readAccumulatorSession(buf: FriendlyByteBuf): AccumulatorSession = AccumulatorSession(
        totalDamage = buf.readDouble(),
        totalRawDamage = buf.readDouble(),
        totalMitigatedDamage = buf.readDouble(),
        hitCount = buf.readVarInt().coerceAtLeast(0),
        highestHit = buf.readDouble(),
        lastHitDamage = buf.readDouble(),
        firstHitTimeMs = buf.readLong(),
        lastHitTimeMs = buf.readLong()
    )

    fun writeComparison(buf: RegistryFriendlyByteBuf, c: ComparisonSnapshot) {
        buf.writeVarInt(c.sortMetric.ordinal)
        buf.writeNullable(c.bestByDpsKey) { b, v -> b.writeUtf(v, 512) }
        buf.writeNullable(c.bestByAvgHitKey) { b, v -> b.writeUtf(v, 512) }
        buf.writeNullable(c.bestByMaxHitKey) { b, v -> b.writeUtf(v, 512) }
        buf.writeNullable(c.bestByConsistencyKey) { b, v -> b.writeUtf(v, 512) }
        buf.writeVarInt(c.entries.size)
        for (e in c.entries) {
            buf.writeUtf(e.weaponKey, 512)
            writeWeapon(buf, e.weapon)
            buf.writeVarInt(e.hitCount)
            buf.writeDouble(e.totalDamage)
            buf.writeDouble(e.averageDamagePerHit)
            buf.writeDouble(e.minHit)
            buf.writeDouble(e.maxHit)
            buf.writeDouble(e.standardDeviation)
            buf.writeDouble(e.consistencyScore)
            buf.writeDouble(e.dps)
            buf.writeDouble(e.critRate)
            buf.writeNullable(e.averageProjectileDistance) { b, v -> b.writeDouble(v) }
            buf.writeNullable(e.averageProjectileSpeedBps) { b, v -> b.writeDouble(v) }
            buf.writeLong(e.lastUsedTimestampMs)
        }
    }

    fun readComparison(buf: RegistryFriendlyByteBuf): ComparisonSnapshot {
        val metrics = ComparisonSortMetric.entries
        val sortMetric = metrics[buf.readVarInt().coerceIn(0, metrics.lastIndex)]
        val bestDps = buf.readNullable { it.readUtf(512) }
        val bestAvg = buf.readNullable { it.readUtf(512) }
        val bestMax = buf.readNullable { it.readUtf(512) }
        val bestCons = buf.readNullable { it.readUtf(512) }
        val count = buf.readVarInt().coerceIn(0, 32)
        val entries = ArrayList<WeaponComparisonEntry>(count)
        repeat(count) {
            entries.add(
                WeaponComparisonEntry(
                    weaponKey = buf.readUtf(512),
                    weapon = readWeapon(buf),
                    hitCount = buf.readVarInt(),
                    totalDamage = buf.readDouble(),
                    averageDamagePerHit = buf.readDouble(),
                    minHit = buf.readDouble(),
                    maxHit = buf.readDouble(),
                    standardDeviation = buf.readDouble(),
                    consistencyScore = buf.readDouble(),
                    dps = buf.readDouble(),
                    critRate = buf.readDouble(),
                    averageProjectileDistance = buf.readNullable { it.readDouble() },
                    averageProjectileSpeedBps = buf.readNullable { it.readDouble() },
                    lastUsedTimestampMs = buf.readLong()
                )
            )
        }
        return ComparisonSnapshot(entries, sortMetric, bestDps, bestAvg, bestMax, bestCons)
    }

    fun writeRankingFilter(buf: FriendlyByteBuf, f: RankingFilter) {
        buf.writeVarInt(f.category.ordinal)
        buf.writeNullable(f.weaponCategoryTag) { b, v -> b.writeUtf(v, 128) }
        buf.writeNullable(f.playerId) { b, v -> b.writeUtf(v, 64) }
        buf.writeNullable(f.playerNameQuery) { b, v -> b.writeUtf(v, 128) }
        buf.writeVarInt(f.limit)
        buf.writeBoolean(f.includeMimicryTargets)
    }

    fun readRankingFilter(buf: FriendlyByteBuf): RankingFilter {
        val cats = RankingCategory.entries
        return RankingFilter(
            category = cats[buf.readVarInt().coerceIn(0, cats.lastIndex)],
            weaponCategoryTag = buf.readNullable { it.readUtf(128) },
            playerId = buf.readNullable { it.readUtf(64) },
            playerNameQuery = buf.readNullable { it.readUtf(128) },
            limit = buf.readVarInt(),
            includeMimicryTargets = buf.readBoolean()
        )
    }

    fun writeSingleHitEntry(buf: RegistryFriendlyByteBuf, e: SingleHitRankingEntry) {
        buf.writeUtf(e.entryKey, 512)
        buf.writeUtf(e.playerId, 64)
        buf.writeUtf(e.playerName, 128)
        writeWeapon(buf, e.weapon)
        buf.writeDouble(e.finalDamage)
        buf.writeDouble(e.rawDamage)
        buf.writeBoolean(e.isCritical)
        buf.writeLong(e.timestampMs)
        buf.writeUtf(e.mimickedEntityId, 256)
        buf.writeUtf(e.attackerEntityTypeId, 256)
        buf.writeBoolean(e.attackerIsPlayer)
        buf.writeBoolean(!e.ownerName.isNullOrBlank())
        e.ownerName?.takeIf { it.isNotBlank() }?.let { buf.writeUtf(it, 128) }
    }

    fun readSingleHitEntry(buf: RegistryFriendlyByteBuf): SingleHitRankingEntry = SingleHitRankingEntry(
        entryKey = buf.readUtf(512),
        playerId = buf.readUtf(64),
        playerName = buf.readUtf(128),
        weapon = readWeapon(buf),
        finalDamage = buf.readDouble(),
        rawDamage = buf.readDouble(),
        isCritical = buf.readBoolean(),
        timestampMs = buf.readLong(),
        mimickedEntityId = buf.readUtf(256),
        attackerEntityTypeId = buf.readUtf(256),
        attackerIsPlayer = buf.readBoolean(),
        ownerName = if (buf.readBoolean()) buf.readUtf(128) else null
    )

    fun writeDpsEntry(buf: RegistryFriendlyByteBuf, e: DpsRankingEntry) {
        buf.writeUtf(e.entryKey, 512)
        buf.writeUtf(e.playerId, 64)
        buf.writeUtf(e.playerName, 128)
        writeWeapon(buf, e.weapon)
        buf.writeDouble(e.peakDps)
        buf.writeDouble(e.averageDps)
        buf.writeVarInt(e.hitCount)
        buf.writeLong(e.timestampMs)
        buf.writeUtf(e.mimickedEntityId, 256)
        buf.writeUtf(e.attackerEntityTypeId, 256)
        buf.writeBoolean(e.attackerIsPlayer)
        buf.writeBoolean(!e.ownerName.isNullOrBlank())
        e.ownerName?.takeIf { it.isNotBlank() }?.let { buf.writeUtf(it, 128) }
    }

    fun readDpsEntry(buf: RegistryFriendlyByteBuf): DpsRankingEntry = DpsRankingEntry(
        entryKey = buf.readUtf(512),
        playerId = buf.readUtf(64),
        playerName = buf.readUtf(128),
        weapon = readWeapon(buf),
        peakDps = buf.readDouble(),
        averageDps = buf.readDouble(),
        hitCount = buf.readVarInt(),
        timestampMs = buf.readLong(),
        mimickedEntityId = buf.readUtf(256),
        attackerEntityTypeId = buf.readUtf(256),
        attackerIsPlayer = buf.readBoolean(),
        ownerName = if (buf.readBoolean()) buf.readUtf(128) else null
    )

    fun writeTankEntry(buf: RegistryFriendlyByteBuf, e: TankRankingEntry) {
        buf.writeUtf(e.entryKey, 512)
        buf.writeUtf(e.playerId, 64)
        buf.writeUtf(e.playerName, 128)
        buf.writeUtf(e.armorProfileSignature, 512)
        buf.writeUtf(e.armorSummary, 256)
        buf.writeDouble(e.armorProtectionPoints)
        buf.writeDouble(e.armorToughnessPoints)
        buf.writeDouble(e.armorProtectionEpf)
        buf.writeDouble(e.maxSingleHitTanked)
        writeWeapon(buf, e.weaponUsed)
        buf.writeDouble(e.preMitigationDamage)
        buf.writeDouble(e.finalDamageTaken)
        buf.writeDouble(e.mitigatedDamage)
        buf.writeDouble(e.dummyMaxHp)
        buf.writeLong(e.timestampMs)
        buf.writeUtf(e.attackerEntityTypeId, 256)
        buf.writeBoolean(e.attackerIsPlayer)
        buf.writeBoolean(!e.ownerName.isNullOrBlank())
        e.ownerName?.takeIf { it.isNotBlank() }?.let { buf.writeUtf(it, 128) }
    }

    fun readTankEntry(buf: RegistryFriendlyByteBuf): TankRankingEntry = TankRankingEntry(
        entryKey = buf.readUtf(512),
        playerId = buf.readUtf(64),
        playerName = buf.readUtf(128),
        armorProfileSignature = buf.readUtf(512),
        armorSummary = buf.readUtf(256),
        armorProtectionPoints = buf.readDouble(),
        armorToughnessPoints = buf.readDouble(),
        armorProtectionEpf = buf.readDouble(),
        maxSingleHitTanked = buf.readDouble(),
        weaponUsed = readWeapon(buf),
        preMitigationDamage = buf.readDouble(),
        finalDamageTaken = buf.readDouble(),
        mitigatedDamage = buf.readDouble(),
        dummyMaxHp = buf.readDouble(),
        timestampMs = buf.readLong(),
        attackerEntityTypeId = buf.readUtf(256),
        attackerIsPlayer = buf.readBoolean(),
        ownerName = if (buf.readBoolean()) buf.readUtf(128) else null
    )

    fun writeHitHistoryEntry(buf: RegistryFriendlyByteBuf, e: HitHistoryEntry) {
        buf.writeDouble(e.finalDamage)
        buf.writeDouble(e.rawDamage)
        writeWeapon(buf, e.weapon)
        buf.writeUtf(e.damageTypeId, 256)
        buf.writeUtf(e.damageTypeName, 256)
        buf.writeUtf(e.damageCategory.id, 32)
        buf.writeBoolean(e.isCritical)
        buf.writeBoolean(e.wasBlockedByShield)
        buf.writeVarInt(e.count)
        buf.writeLong(e.lastTimestampMs)
    }

    fun readHitHistoryEntry(buf: RegistryFriendlyByteBuf): HitHistoryEntry = HitHistoryEntry(
        finalDamage = buf.readDouble(),
        rawDamage = buf.readDouble(),
        weapon = readWeapon(buf),
        damageTypeId = buf.readUtf(256),
        damageTypeName = buf.readUtf(256),
        damageCategory = DamageCategory.fromId(buf.readUtf(32)),
        isCritical = buf.readBoolean(),
        wasBlockedByShield = buf.readBoolean(),
        count = buf.readVarInt().coerceAtLeast(1),
        lastTimestampMs = buf.readLong()
    )

    fun writeHitRecordTag(h: HitRecord, registries: HolderLookup.Provider? = null): CompoundTag = CompoundTag().apply {
        putLong("HitId", h.hitId)
        putLong("Ts", h.timestampMs)
        putString("AttId", h.attackerId)
        putString("AttName", h.attackerName)
        putDouble("MaxHp", h.dummyMaxHp)
        putString("WeaponId", h.weapon.itemId)
        putString("WeaponName", h.weapon.displayName)
        putBoolean("WeaponRanged", h.weapon.isRanged)
        if (registries != null) {
            val exactStack = WeaponStackCodec.resolveExactItemStack(h.weapon, registries)
            val stackTag = WeaponStackCodec.encodeToTag(exactStack, registries)
            if (stackTag != null) {
                put("WeaponStack", stackTag)
            }
        } else if (!h.weapon.serializedStackSnbt.isNullOrBlank()) {
            putString("WeaponStackSnbt", h.weapon.serializedStackSnbt)
        }

        val b = h.breakdown
        putDouble("RawDmg", b.rawDamage)
        putDouble("PreDmg", b.preMitigationDamage)
        putDouble("FinalDmg", b.finalDamage)
        putBoolean("IsCrit", b.isCritical)
        putDouble("CritMult", b.criticalMultiplier)
        putBoolean("Blocked", b.wasBlockedByShield)
        putDouble("BlockedAmt", b.shieldBlockedAmount)
        putString("DtId", b.damageType.id)
        putString("DtName", b.damageType.displayName)
        putString("DtCat", b.damageType.category.id)

        val stepList = net.minecraft.nbt.ListTag()
        for (s in b.steps.take(16)) {
            stepList.add(CompoundTag().apply {
                putString("T", s.type.name)
                putString("L", s.label)
                putDouble("D", s.delta)
                s.multiplier?.let { putDouble("M", it) }
            })
        }
        put("Steps", stepList)

        h.projectileMetrics?.let { p ->
            put("Proj", CompoundTag().apply {
                putString("Id", p.projectileTypeId)
                putString("Name", p.projectileDisplayName)
                putDouble("Dist", p.distanceBlocks)
                putDouble("Spd", p.impactSpeedBlocksPerTick)
                putLong("FlyMs", p.flightDurationMs)
                putBoolean("Head", p.isHeadshot)
            })
        }

        putString("ArmorSig", h.pureArmorSet.signature)
        putString("ArmorLbl", h.pureArmorSet.summaryLabel)
        putDouble("ArmorPts", h.pureArmorSet.armorPoints)
        putDouble("ArmorTough", h.pureArmorSet.armorToughness)
        putDouble("ArmorEpf", h.pureArmorSet.protectionEpf)
    }

    fun readHitRecordTag(tag: CompoundTag, registries: HolderLookup.Provider? = null): HitRecord {
        val stepList = tag.getList("Steps", net.minecraft.nbt.Tag.TAG_COMPOUND.toInt())
        val steps = ArrayList<DamageStep>(stepList.size)
        for (i in 0 until stepList.size) {
            val st = stepList.getCompound(i)
            val stepType = runCatching { DamageStepType.valueOf(st.getString("T")) }.getOrDefault(DamageStepType.RAW_BASE)
            steps.add(
                DamageStep(
                    type = stepType,
                    label = st.getString("L"),
                    delta = st.getDouble("D"),
                    multiplier = if (st.contains("M")) st.getDouble("M") else null
                )
            )
        }
        val bd = DamageBreakdown(
            rawDamage = tag.getDouble("RawDmg"),
            preMitigationDamage = tag.getDouble("PreDmg"),
            finalDamage = tag.getDouble("FinalDmg"),
            isCritical = tag.getBoolean("IsCrit"),
            criticalMultiplier = if (tag.contains("CritMult")) tag.getDouble("CritMult") else 1.0,
            wasBlockedByShield = tag.getBoolean("Blocked"),
            shieldBlockedAmount = tag.getDouble("BlockedAmt"),
            damageType = DamageTypeDescriptor(
                id = tag.getString("DtId").ifBlank { "minecraft:generic" },
                displayName = tag.getString("DtName").ifBlank { "Generic" },
                category = DamageCategory.fromId(tag.getString("DtCat"))
            ),
            steps = steps
        )
        val proj = if (tag.contains("Proj", net.minecraft.nbt.Tag.TAG_COMPOUND.toInt())) {
            val p = tag.getCompound("Proj")
            ProjectileMetrics(
                projectileTypeId = p.getString("Id"),
                projectileDisplayName = p.getString("Name"),
                distanceBlocks = p.getDouble("Dist"),
                impactSpeedBlocksPerTick = p.getDouble("Spd"),
                flightDurationMs = p.getLong("FlyMs"),
                isHeadshot = p.getBoolean("Head")
            )
        } else null

        val baseWeapon = WeaponDescriptor(
            itemId = tag.getString("WeaponId").ifBlank { "minecraft:air" },
            displayName = tag.getString("WeaponName").ifBlank { "Unarmed" },
            isRanged = tag.getBoolean("WeaponRanged"),
            serializedStackSnbt = if (tag.contains("WeaponStackSnbt")) tag.getString("WeaponStackSnbt") else null
        )
        val resolvedWeapon = if (registries != null && tag.contains("WeaponStack")) {
            val decodedStack = WeaponStackCodec.decodeFromTag(tag.get("WeaponStack"), registries)
            WeaponStackCodec.attachItemStack(baseWeapon, decodedStack, registries)
        } else {
            baseWeapon
        }

        return HitRecord(
            hitId = tag.getLong("HitId"),
            timestampMs = tag.getLong("Ts"),
            attackerId = tag.getString("AttId"),
            attackerName = tag.getString("AttName"),
            weapon = resolvedWeapon,
            breakdown = bd,
            dummyMaxHp = if (tag.contains("MaxHp")) tag.getDouble("MaxHp") else 20.0,
            projectileMetrics = proj,
            pureArmorSet = PureArmorSetStats(
                signature = tag.getString("ArmorSig").ifBlank { "unarmored" },
                summaryLabel = tag.getString("ArmorLbl").ifBlank { "Sem Armadura" },
                armorPoints = tag.getDouble("ArmorPts"),
                armorToughness = tag.getDouble("ArmorTough"),
                protectionEpf = tag.getDouble("ArmorEpf")
            )
        )
    }
}
