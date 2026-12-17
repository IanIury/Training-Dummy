package org.ian.trainingdummy.client.state

import com.google.gson.GsonBuilder
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.ResourceLocation
import org.ian.trainingdummy.core.ui.CssColorMode
import org.ian.trainingdummy.core.ui.CssFillMode
import org.ian.trainingdummy.core.ui.CssOutlineStyle
import org.ian.trainingdummy.core.ui.FloatingDamageAnimation
import org.ian.trainingdummy.core.ui.FloatingDamageStyle
import org.ian.trainingdummy.core.ui.OutputDisplayMode
import org.ian.trainingdummy.core.ui.UiBorderStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.TrainingDummyMod
import java.nio.file.Files
import java.nio.file.Path

data class ThemePackEntry(
    val id: String,
    val displayName: String,
    val profile: UiThemeProfile,
    val frameTexture: ResourceLocation? = null,
    val frameSlicePx: Int = 14
)

/**
 * Loads custom theme packs (theme.json + optional 9-slice frame.png) from
 * config/trainingdummy/themes/<id>/ and generates polished starter themes:
 * cherry_grove, sculk_echo, the_end, nether_crimson, scarecrow_harvest (plus native dark_glass).
 */
object ThemePackManager {
    private const val CURRENT_PRESET_VERSION = 3
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val loadedPacks = linkedMapOf<String, ThemePackEntry>()
    private var initialized = false

    private data class ThemePackJson(
        val presetVersion: Int? = null,
        val displayName: String = "Custom Theme",
        val panelBackground: String? = null,
        val panelFillMode: String? = null,
        val panelFillSecondaryColor: String? = null,
        val panelGradientAngleDeg: Float? = null,
        val enablePanelScanlines: Boolean? = null,
        val cardBackground: String? = null,
        val cardHoverBackground: String? = null,
        val subtleBorder: String? = null,
        val accentPrimary: String? = null,
        val accentSecondary: String? = null,
        val borderSecondaryColor: String? = null,
        val borderStyle: String? = null,
        val borderWidth: Float? = null,
        val fontId: String? = null,
        val fontScale: Float? = null,
        val fontShadow: Boolean? = null,
        val globalOpacity: Float? = null,
        val floatingStyle: String? = null,
        val floatingPrimaryColor: String? = null,
        val floatingSecondaryColor: String? = null,
        val floatingOutlineColor: String? = null,
        val floatingOutlineStyle: String? = null,
        val floatingOutlineWidth: Float? = null,
        val floatingOutlineMode: String? = null,
        val floatingTextFillMode: String? = null,
        val floatingAnimation: String? = null,
        val floatingBadgeEnabled: Boolean? = null,
        val floatingBadgeBgColor: String? = null,
        val floatingBadgeRadius: Float? = null,
        val frameSlicePx: Int? = null
    )

    fun themesDir(): Path =
        Minecraft.getInstance().gameDirectory.toPath()
            .resolve("config")
            .resolve(TrainingDummyMod.ID)
            .resolve("themes")

    fun ensureInitialized() {
        if (initialized) return
        initialized = true
        reload()
    }

    fun reload() {
        val dir = themesDir()
        runCatching { Files.createDirectories(dir) }
        ensureStarterThemes(dir)

        loadedPacks.clear()
        val mc = Minecraft.getInstance()
        val stream = runCatching { Files.list(dir) }.getOrNull() ?: return
        stream.use { paths ->
            paths.filter { Files.isDirectory(it) }
                .sorted()
                .forEach { folder ->
                    val id = folder.fileName.toString().lowercase().replace(Regex("[^a-z0-9_\\-]"), "_")
                    val pack = loadPackFromFolder(mc, id, folder)
                    if (pack != null) {
                        loadedPacks[id] = pack
                    }
                }
        }
    }

    fun availablePacks(): List<ThemePackEntry> {
        ensureInitialized()
        return loadedPacks.values.toList()
    }

    fun getPack(id: String?): ThemePackEntry? {
        if (id.isNullOrBlank()) return null
        ensureInitialized()
        return loadedPacks[id]
    }

    fun applyPackToProfile(base: UiThemeProfile, id: String?): UiThemeProfile {
        if (id.isNullOrBlank() || id == "dark_glass") {
            return base.copy(
                themeId = "dark_glass",
                frameThemeId = null,
                panelBackground = UiThemeProfile.DEFAULT_PANEL_BG,
                cardBackground = UiThemeProfile.DEFAULT_CARD_BG,
                cardHoverBackground = UiThemeProfile.DEFAULT_CARD_HOVER_BG,
                subtleBorder = UiThemeProfile.DEFAULT_SUBTLE_BORDER,
                accentPrimary = UiThemeProfile.DEFAULT_ACCENT_PRIMARY,
                accentSecondary = UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
                borderSecondaryColor = UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
                borderStyle = UiBorderStyle.SOLID,
                panelFillMode = CssFillMode.SOLID,
                panelFillSecondaryColor = UiThemeProfile.DEFAULT_PANEL_FILL_SECONDARY,
                panelGradientAngleDeg = 135f,
                enablePanelScanlines = false,
                fontId = "minecraft:default",
                floatingStyle = FloatingDamageStyle.SOLID_OUTLINE,
                floatingPrimaryColor = UiThemeProfile.DEFAULT_ACCENT_PRIMARY,
                floatingSecondaryColor = UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
                floatingOutlineColor = 0xFF0A0F1A.toInt(),
                floatingOutlineStyle = CssOutlineStyle.SOLID_8WAY,
                floatingOutlineWidth = 1.0f,
                floatingOutlineMode = CssColorMode.SOLID,
                floatingTextFillMode = CssColorMode.SOLID,
                floatingAnimation = FloatingDamageAnimation.ELASTIC_POP,
                floatingBadgeEnabled = false,
                floatingBadgeBgColor = UiThemeProfile.DEFAULT_BADGE_BG,
                floatingBadgeRadius = 5.0f
            ).coerced()
        }
        val pack = getPack(id) ?: return base
        return pack.profile.copy(
            fontShadow = base.fontShadow,
            fontScale = base.fontScale,
            fontUppercaseHeaders = base.fontUppercaseHeaders,
            outputDisplayMode = base.outputDisplayMode,
            worldPanelScale = base.worldPanelScale,
            worldPanelBillboard = base.worldPanelBillboard,
            worldPanelPlacement = base.worldPanelPlacement,
            worldPanelBaseTiltDeg = base.worldPanelBaseTiltDeg,
            worldPanelTimeoutSeconds = base.worldPanelTimeoutSeconds,
            worldPanelAlwaysVisible = base.worldPanelAlwaysVisible,
            floatingScale = base.floatingScale,
            floatingUseDamageTypeColor = base.floatingUseDamageTypeColor,
            enableDropShadows = base.enableDropShadows,
            enableHoverScale = base.enableHoverScale,
            enableBorderPulse = base.enableBorderPulse,
            enableAmbientParticles = base.enableAmbientParticles
        ).coerced()
    }

    private fun loadPackFromFolder(mc: Minecraft, id: String, folder: Path): ThemePackEntry? {
        val jsonPath = folder.resolve("theme.json")
        val pngPath = folder.resolve("frame.png")

        val jsonObj = if (Files.exists(jsonPath)) {
            runCatching { gson.fromJson(Files.readString(jsonPath), ThemePackJson::class.java) }.getOrNull()
        } else {
            null
        }

        val frameLoc: ResourceLocation? = if (Files.exists(pngPath)) {
            runCatching {
                Files.newInputStream(pngPath).use { input ->
                    val img = NativeImage.read(input)
                    val dyn = DynamicTexture(img)
                    dyn.setFilter(true, false)
                    val loc = ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "dynamic_theme_${id}_frame")
                    mc.textureManager.register(loc, dyn)
                    loc
                }
            }.onFailure {
                TrainingDummyMod.LOGGER.warn("Failed to load theme frame PNG: {}", pngPath, it)
            }.getOrNull()
        } else {
            null
        }

        if (jsonObj == null && frameLoc == null) return null

        val borderStyle = jsonObj?.borderStyle
            ?.let { s -> runCatching { UiBorderStyle.valueOf(s.uppercase()) }.getOrNull() }
            ?: UiBorderStyle.SOLID
        val panelFillMode = jsonObj?.panelFillMode
            ?.let { s -> runCatching { CssFillMode.valueOf(s.uppercase()) }.getOrNull() }
            ?: CssFillMode.SOLID
        val floatStyle = jsonObj?.floatingStyle
            ?.let { s -> runCatching { FloatingDamageStyle.valueOf(s.uppercase()) }.getOrNull() }
            ?: FloatingDamageStyle.SOLID_OUTLINE
        val outlineStyle = jsonObj?.floatingOutlineStyle
            ?.let { s -> runCatching { CssOutlineStyle.valueOf(s.uppercase()) }.getOrNull() }
            ?: CssOutlineStyle.SOLID_8WAY
        val outlineMode = jsonObj?.floatingOutlineMode
            ?.let { s -> runCatching { CssColorMode.valueOf(s.uppercase()) }.getOrNull() }
            ?: CssColorMode.SOLID
        val textFillMode = jsonObj?.floatingTextFillMode
            ?.let { s -> runCatching { CssColorMode.valueOf(s.uppercase()) }.getOrNull() }
            ?: CssColorMode.SOLID
        val floatAnim = jsonObj?.floatingAnimation
            ?.let { s -> runCatching { FloatingDamageAnimation.valueOf(s.uppercase()) }.getOrNull() }
            ?: FloatingDamageAnimation.ELASTIC_POP

        val profile = UiThemeProfile(
            themeId = id,
            panelBackground = parseHex(jsonObj?.panelBackground) ?: UiThemeProfile.DEFAULT_PANEL_BG,
            panelFillMode = panelFillMode,
            panelFillSecondaryColor = parseHex(jsonObj?.panelFillSecondaryColor) ?: UiThemeProfile.DEFAULT_PANEL_FILL_SECONDARY,
            panelGradientAngleDeg = jsonObj?.panelGradientAngleDeg ?: 135f,
            enablePanelScanlines = jsonObj?.enablePanelScanlines ?: false,
            cardBackground = parseHex(jsonObj?.cardBackground) ?: UiThemeProfile.DEFAULT_CARD_BG,
            cardHoverBackground = parseHex(jsonObj?.cardHoverBackground) ?: UiThemeProfile.DEFAULT_CARD_HOVER_BG,
            subtleBorder = parseHex(jsonObj?.subtleBorder) ?: UiThemeProfile.DEFAULT_SUBTLE_BORDER,
            accentPrimary = parseHex(jsonObj?.accentPrimary) ?: UiThemeProfile.DEFAULT_ACCENT_PRIMARY,
            accentSecondary = parseHex(jsonObj?.accentSecondary) ?: UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
            borderSecondaryColor = parseHex(jsonObj?.borderSecondaryColor) ?: parseHex(jsonObj?.accentSecondary) ?: UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
            borderStyle = borderStyle,
            borderWidth = (jsonObj?.borderWidth ?: 1.0f).coerceIn(0.5f, 3.0f),
            fontId = UiThemeProfile.sanitizeFontId(jsonObj?.fontId),
            fontScale = (jsonObj?.fontScale ?: 1.0f).coerceIn(0.75f, 1.35f),
            fontShadow = jsonObj?.fontShadow ?: true,
            globalOpacity = (jsonObj?.globalOpacity ?: 1.0f).coerceIn(0.35f, 1.0f),
            floatingStyle = floatStyle,
            floatingPrimaryColor = parseHex(jsonObj?.floatingPrimaryColor) ?: parseHex(jsonObj?.accentPrimary) ?: UiThemeProfile.DEFAULT_ACCENT_PRIMARY,
            floatingSecondaryColor = parseHex(jsonObj?.floatingSecondaryColor) ?: parseHex(jsonObj?.accentSecondary) ?: UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
            floatingOutlineColor = parseHex(jsonObj?.floatingOutlineColor) ?: 0xFF0A0F1A.toInt(),
            floatingOutlineStyle = outlineStyle,
            floatingOutlineWidth = (jsonObj?.floatingOutlineWidth ?: 1.0f).coerceIn(0.5f, 3.0f),
            floatingOutlineMode = outlineMode,
            floatingTextFillMode = textFillMode,
            floatingAnimation = floatAnim,
            floatingBadgeEnabled = jsonObj?.floatingBadgeEnabled ?: false,
            floatingBadgeBgColor = parseHex(jsonObj?.floatingBadgeBgColor) ?: UiThemeProfile.DEFAULT_BADGE_BG,
            floatingBadgeRadius = (jsonObj?.floatingBadgeRadius ?: 5.0f).coerceIn(0f, 12f),
            frameThemeId = if (frameLoc != null) id else null,
            outputDisplayMode = OutputDisplayMode.HUD
        ).coerced()

        return ThemePackEntry(
            id = id,
            displayName = jsonObj?.displayName?.takeIf { it.isNotBlank() } ?: id.replace('_', ' '),
            profile = profile,
            frameTexture = frameLoc,
            frameSlicePx = (jsonObj?.frameSlicePx ?: 14).coerceIn(4, 24)
        )
    }

    private fun shouldUpgradeBuiltInPreset(folder: Path): Boolean {
        val jsonPath = folder.resolve("theme.json")
        if (!Files.exists(jsonPath)) return true
        val parsed = runCatching { gson.fromJson(Files.readString(jsonPath), ThemePackJson::class.java) }.getOrNull()
        return (parsed?.presetVersion ?: 0) < CURRENT_PRESET_VERSION
    }

    private fun ensureStarterThemes(baseDir: Path) {
        // 1. Cherry Grove Blossom Frame
        writeStarterTheme(
            baseDir = baseDir,
            id = "cherry_grove",
            cfg = ThemePackJson(
                presetVersion = CURRENT_PRESET_VERSION,
                displayName = "Cherry Grove",
                panelBackground = "0xEB1B111E",
                panelFillMode = "LINEAR_GRADIENT",
                panelFillSecondaryColor = "0xEB2F182D",
                panelGradientAngleDeg = 135f,
                enablePanelScanlines = false,
                cardBackground = "0xCC241726",
                cardHoverBackground = "0xE6342038",
                subtleBorder = "0x55F9A8D4",
                accentPrimary = "0xFFF472B6",
                accentSecondary = "0xFFFBCFE8",
                borderSecondaryColor = "0xFFFBCFE8",
                borderStyle = "GRADIENT_FADE",
                borderWidth = 1.2f,
                fontId = "trainingdummy:clean_sans",
                floatingStyle = "GRADIENT",
                floatingPrimaryColor = "0xFFF472B6",
                floatingSecondaryColor = "0xFFFEF08A",
                floatingOutlineColor = "0xFF3A0E29",
                floatingOutlineStyle = "SOLID_8WAY",
                floatingOutlineWidth = 1.1f,
                floatingOutlineMode = "SOLID",
                floatingTextFillMode = "GRADIENT",
                floatingAnimation = "SMOOTH_FLOAT",
                frameSlicePx = 14
            ),
            writePng = ::writeCherryFramePng
        )

        // 2. Sculk Echo Frame
        writeStarterTheme(
            baseDir = baseDir,
            id = "sculk_echo",
            cfg = ThemePackJson(
                presetVersion = CURRENT_PRESET_VERSION,
                displayName = "Sculk Echo",
                panelBackground = "0xEB07131A",
                panelFillMode = "LINEAR_GRADIENT",
                panelFillSecondaryColor = "0xEB0E2733",
                panelGradientAngleDeg = 155f,
                enablePanelScanlines = true,
                cardBackground = "0xCC0D1E28",
                cardHoverBackground = "0xE6132C3A",
                subtleBorder = "0x552DD4BF",
                accentPrimary = "0xFF2DD4BF",
                accentSecondary = "0xFF38BDF8",
                borderSecondaryColor = "0xFF0EA5E9",
                borderStyle = "ANIMATED_PULSE",
                borderWidth = 1.2f,
                fontId = "trainingdummy:fira_code",
                floatingStyle = "NEON_GLOW",
                floatingPrimaryColor = "0xFF2DD4BF",
                floatingSecondaryColor = "0xFF38BDF8",
                floatingOutlineColor = "0xFF042F2E",
                floatingOutlineStyle = "NEON_GLOW",
                floatingOutlineWidth = 1.2f,
                floatingOutlineMode = "GRADIENT",
                floatingTextFillMode = "SOLID",
                floatingAnimation = "ELASTIC_POP",
                frameSlicePx = 14
            ),
            writePng = ::writeSculkFramePng
        )

        // 3. The End Frame
        writeStarterTheme(
            baseDir = baseDir,
            id = "the_end",
            cfg = ThemePackJson(
                presetVersion = CURRENT_PRESET_VERSION,
                displayName = "The End",
                panelBackground = "0xEB10091B",
                panelFillMode = "LINEAR_GRADIENT",
                panelFillSecondaryColor = "0xEB22103A",
                panelGradientAngleDeg = 125f,
                enablePanelScanlines = false,
                cardBackground = "0xCC19102A",
                cardHoverBackground = "0xE6281942",
                subtleBorder = "0x55C084FC",
                accentPrimary = "0xFFC084FC",
                accentSecondary = "0xFFE879F9",
                borderSecondaryColor = "0xFF818CF8",
                borderStyle = "GRADIENT",
                borderWidth = 1.2f,
                fontId = "trainingdummy:classic_mono",
                floatingStyle = "GRADIENT_FADE",
                floatingPrimaryColor = "0xFFE879F9",
                floatingSecondaryColor = "0xFF818CF8",
                floatingOutlineColor = "0xFF1A0733",
                floatingOutlineStyle = "SOLID_8WAY",
                floatingOutlineWidth = 1.1f,
                floatingOutlineMode = "FADE",
                floatingTextFillMode = "GRADIENT",
                floatingAnimation = "GRAVITY_ARC",
                floatingBadgeEnabled = true,
                floatingBadgeBgColor = "0xCC160B28",
                floatingBadgeRadius = 6.0f,
                frameSlicePx = 14
            ),
            writePng = ::writeEndFramePng
        )

        // 4. Nether Crimson Frame
        writeStarterTheme(
            baseDir = baseDir,
            id = "nether_crimson",
            cfg = ThemePackJson(
                presetVersion = CURRENT_PRESET_VERSION,
                displayName = "Nether Crimson",
                panelBackground = "0xEB1A0C0E",
                panelFillMode = "LINEAR_GRADIENT",
                panelFillSecondaryColor = "0xEB331312",
                panelGradientAngleDeg = 145f,
                enablePanelScanlines = false,
                cardBackground = "0xCC241114",
                cardHoverBackground = "0xE638191D",
                subtleBorder = "0x55FB7185",
                accentPrimary = "0xFFFB7185",
                accentSecondary = "0xFFF59E0B",
                borderSecondaryColor = "0xFFF97316",
                borderStyle = "ANIMATED_PULSE",
                borderWidth = 1.2f,
                fontId = "trainingdummy:classic_serif",
                floatingStyle = "ANIMATED_GRADIENT",
                floatingPrimaryColor = "0xFFF97316",
                floatingSecondaryColor = "0xFFFACC15",
                floatingOutlineColor = "0xFF3A0909",
                floatingOutlineStyle = "SOLID_8WAY",
                floatingOutlineWidth = 1.2f,
                floatingOutlineMode = "GRADIENT",
                floatingTextFillMode = "GRADIENT",
                floatingAnimation = "ELASTIC_POP",
                frameSlicePx = 14
            ),
            writePng = ::writeNetherFramePng
        )

        // 5. Scarecrow / Harvest Frame (inspired by the Training Dummy wood, straw, pumpkin & crimson target)
        writeStarterTheme(
            baseDir = baseDir,
            id = "scarecrow_harvest",
            cfg = ThemePackJson(
                presetVersion = CURRENT_PRESET_VERSION,
                displayName = "Scarecrow / Harvest",
                panelBackground = "0xEB261B12",
                panelFillMode = "LINEAR_GRADIENT",
                panelFillSecondaryColor = "0xEB3B291B",
                panelGradientAngleDeg = 135f,
                enablePanelScanlines = false,
                cardBackground = "0xCC332216",
                cardHoverBackground = "0xE6462F1F",
                subtleBorder = "0x669E2A2B",
                accentPrimary = "0xFFD4B43B",
                accentSecondary = "0xFFD97724",
                borderSecondaryColor = "0xFF9E2A2B",
                borderStyle = "GRADIENT",
                borderWidth = 1.25f,
                fontId = "trainingdummy:classic_serif",
                floatingStyle = "GRADIENT",
                floatingPrimaryColor = "0xFFD97724",
                floatingSecondaryColor = "0xFFFACC15",
                floatingOutlineColor = "0xFF1F140C",
                floatingOutlineStyle = "SOLID_8WAY",
                floatingOutlineWidth = 1.1f,
                floatingOutlineMode = "SOLID",
                floatingTextFillMode = "GRADIENT",
                floatingAnimation = "ELASTIC_POP",
                floatingBadgeEnabled = false,
                floatingBadgeBgColor = "0xCC24180F",
                floatingBadgeRadius = 5.0f,
                frameSlicePx = 14
            ),
            writePng = ::writeScarecrowFramePng
        )
    }

    private fun writeStarterTheme(
        baseDir: Path,
        id: String,
        cfg: ThemePackJson,
        writePng: (Path) -> Unit
    ) {
        val dir = baseDir.resolve(id)
        if (!shouldUpgradeBuiltInPreset(dir)) return
        runCatching {
            Files.createDirectories(dir)
            Files.writeString(dir.resolve("theme.json"), gson.toJson(cfg))
            writePng(dir.resolve("frame.png"))
        }.onFailure {
            TrainingDummyMod.LOGGER.warn("Failed to write built-in theme preset {}", id, it)
        }
    }

    /**
     * Draws a rounded-friendly chamfered perimeter ring (no sharp square outer corner pixels),
     * keeping the entire interior strictly transparent so HUD/modal text stays 100% clean.
     */
    private fun drawRoundedFrameBase(
        img: NativeImage,
        outerArgb: Int,
        midArgb: Int,
        innerArgb: Int
    ) {
        val outer = argbToAbgr(outerArgb)
        val mid = argbToAbgr(midArgb)
        val inner = argbToAbgr(innerArgb)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                val dx = minOf(x, 63 - x)
                val dy = minOf(y, 63 - y)
                // Chamfer outermost 3 pixels at corners to harmonize with rounded card radii
                if (dx + dy < 2) continue
                val dEdge = minOf(dx, dy)
                val cornerChamferEdge = (dx + dy == 2)
                when {
                    dEdge == 0 || cornerChamferEdge -> img.setPixelRGBA(x, y, outer)
                    dEdge == 1 -> img.setPixelRGBA(x, y, mid)
                    dEdge == 2 -> img.setPixelRGBA(x, y, inner)
                }
            }
        }
    }

    private fun writeCherryFramePng(target: Path) {
        NativeImage(64, 64, true).use { img ->
            drawRoundedFrameBase(
                img = img,
                outerArgb = 0xFFF472B6.toInt(),
                midArgb = 0xE6581C47.toInt(),
                innerArgb = 0xAAFFE4F1.toInt()
            )
            val petal = argbToAbgr(0xFFFDA4AF.toInt())
            val petalLight = argbToAbgr(0xFFFCE7F3.toInt())
            val blossomCenter = argbToAbgr(0xFFFEF08A.toInt())
            val leaf = argbToAbgr(0xDD86EFAC.toInt())

            // Delicate blossoms nestled near corners without intruding deep into text area
            val corners = listOf(6 to 6, 57 to 6, 6 to 57, 57 to 57)
            for ((cx, cy) in corners) {
                for (dx in -3..3) {
                    for (dy in -3..3) {
                        val dist = dx * dx + dy * dy
                        if (dist in 2..8) {
                            val px = (cx + dx).coerceIn(1, 62)
                            val py = (cy + dy).coerceIn(1, 62)
                            img.setPixelRGBA(px, py, if ((dx + dy) % 2 == 0) petal else petalLight)
                        }
                    }
                }
                img.setPixelRGBA(cx, cy, blossomCenter)
                val lx = if (cx < 32) cx + 4 else cx - 4
                val ly = if (cy < 32) cy + 1 else cy - 1
                img.setPixelRGBA(lx, ly, leaf)
            }
            img.writeToFile(target)
        }
    }

    private fun writeSculkFramePng(target: Path) {
        NativeImage(64, 64, true).use { img ->
            drawRoundedFrameBase(
                img = img,
                outerArgb = 0xFF0F2936.toInt(),
                midArgb = 0xDD134E4A.toInt(),
                innerArgb = 0xAA2DD4BF.toInt()
            )
            val glow = argbToAbgr(0xFF2DD4BF.toInt())
            val core = argbToAbgr(0xFF38BDF8.toInt())

            // Subtle sculk sensor dashes along perimeter
            for (i in 10 until 54) {
                if (i % 7 in 0..2) {
                    img.setPixelRGBA(i, 1, glow)
                    img.setPixelRGBA(i, 62, glow)
                    img.setPixelRGBA(1, i, glow)
                    img.setPixelRGBA(62, i, glow)
                }
            }
            val bracketOffsets = listOf(1 to 3, 2 to 2, 3 to 1, 3 to 2, 2 to 3, 4 to 2, 2 to 4, 4 to 4)
            for ((ox, oy) in bracketOffsets) {
                val c = if (ox == 4 && oy == 4) core else glow
                img.setPixelRGBA(ox, oy, c)
                img.setPixelRGBA(63 - ox, oy, c)
                img.setPixelRGBA(ox, 63 - oy, c)
                img.setPixelRGBA(63 - ox, 63 - oy, c)
            }
            img.writeToFile(target)
        }
    }

    private fun writeEndFramePng(target: Path) {
        NativeImage(64, 64, true).use { img ->
            drawRoundedFrameBase(
                img = img,
                outerArgb = 0xFFC084FC.toInt(),
                midArgb = 0xEE2E1065.toInt(),
                innerArgb = 0xAA818CF8.toInt()
            )
            val crystal = argbToAbgr(0xFFE879F9.toInt())
            val eye = argbToAbgr(0xFFFDE047.toInt())
            val shardOffsets = listOf(2 to 2, 3 to 2, 2 to 3, 4 to 2, 2 to 4, 5 to 3, 3 to 5)
            for ((ox, oy) in shardOffsets) {
                img.setPixelRGBA(ox, oy, crystal)
                img.setPixelRGBA(63 - ox, oy, crystal)
                img.setPixelRGBA(ox, 63 - oy, crystal)
                img.setPixelRGBA(63 - ox, 63 - oy, crystal)
            }
            // Tiny ender-gold sparkle in corners
            for ((cx, cy) in listOf(4 to 4, 59 to 4, 4 to 59, 59 to 59)) {
                img.setPixelRGBA(cx, cy, eye)
            }
            img.writeToFile(target)
        }
    }

    private fun writeNetherFramePng(target: Path) {
        NativeImage(64, 64, true).use { img ->
            drawRoundedFrameBase(
                img = img,
                outerArgb = 0xFFFB7185.toInt(),
                midArgb = 0xEE3F1515.toInt(),
                innerArgb = 0xAAF59E0B.toInt()
            )
            val ember = argbToAbgr(0xFFF97316.toInt())
            val gold = argbToAbgr(0xFFFACC15.toInt())
            for (i in 12 until 52) {
                if (i % 8 in 0..3) {
                    img.setPixelRGBA(i, 1, ember)
                    img.setPixelRGBA(i, 62, ember)
                    img.setPixelRGBA(1, i, ember)
                    img.setPixelRGBA(62, i, ember)
                }
            }
            val runeOffsets = listOf(2 to 2, 3 to 2, 2 to 3, 4 to 3, 3 to 4, 5 to 2, 2 to 5)
            for ((ox, oy) in runeOffsets) {
                val c = if (ox == oy) gold else ember
                img.setPixelRGBA(ox, oy, c)
                img.setPixelRGBA(63 - ox, oy, c)
                img.setPixelRGBA(ox, 63 - oy, c)
                img.setPixelRGBA(63 - ox, 63 - oy, c)
            }
            img.writeToFile(target)
        }
    }

    private fun writeScarecrowFramePng(target: Path) {
        NativeImage(64, 64, true).use { img ->
            drawRoundedFrameBase(
                img = img,
                outerArgb = 0xFF1F140C.toInt(),
                midArgb = 0xEE8C4B1B.toInt(),
                innerArgb = 0xAA9E2A2B.toInt()
            )
            val strawGold = argbToAbgr(0xFFD4B43B.toInt())
            val pumpkin = argbToAbgr(0xFFD97724.toInt())
            val crimson = argbToAbgr(0xFF9E2A2B.toInt())

            // Straw stitching ticks along perimeter edges
            for (i in 10 until 54) {
                if (i % 6 in 0..2) {
                    img.setPixelRGBA(i, 1, strawGold)
                    img.setPixelRGBA(i, 62, strawGold)
                    img.setPixelRGBA(1, i, strawGold)
                    img.setPixelRGBA(62, i, strawGold)
                }
            }
            // Corner target & pumpkin accents
            val cornerMarks = listOf(
                2 to 2, 3 to 2, 2 to 3,
                4 to 2, 2 to 4, 3 to 3
            )
            for ((ox, oy) in cornerMarks) {
                val c = when {
                    ox == 3 && oy == 3 -> crimson
                    ox + oy == 4 -> pumpkin
                    else -> strawGold
                }
                img.setPixelRGBA(ox, oy, c)
                img.setPixelRGBA(63 - ox, oy, c)
                img.setPixelRGBA(ox, 63 - oy, c)
                img.setPixelRGBA(63 - ox, 63 - oy, c)
            }
            img.writeToFile(target)
        }
    }

    private fun argbToAbgr(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (a shl 24) or (b shl 16) or (g shl 8) or r
    }

    private fun parseHex(hex: String?): Int? {
        if (hex.isNullOrBlank()) return null
        val cleaned = hex.trim().removePrefix("0x").removePrefix("0X").removePrefix("#")
        return runCatching {
            val parsed = cleaned.toLong(16)
            if (cleaned.length <= 6) ((0xFFL shl 24) or parsed).toInt() else parsed.toInt()
        }.getOrNull()
    }
}
