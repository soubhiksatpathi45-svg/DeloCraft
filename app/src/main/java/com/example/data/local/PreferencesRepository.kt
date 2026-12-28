package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppPreferences
import com.example.domain.model.ColorPalette
import com.example.domain.model.CompressionTier
import com.example.domain.model.CornerStyle
import com.example.domain.model.GlassSurfaceStyle
import com.example.domain.model.MotionStyle
import com.example.domain.model.PageMarginOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.PerformanceMode
import com.example.domain.model.ReaderScrollMode
import com.example.domain.model.ThemeMode
import com.example.domain.model.WatermarkBgRemoveMode
import com.example.domain.model.WatermarkPageScope
import com.example.domain.model.WatermarkPlacement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "delocraft_prefs")

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_PALETTE = stringPreferencesKey("color_palette")
        val MOTION_STYLE = stringPreferencesKey("motion_style")
        val GLASS_SURFACE_STYLE = stringPreferencesKey("glass_surface_style")
        val CORNER_STYLE = stringPreferencesKey("corner_style")
        val AMBIENT_GLOW_ENABLED = booleanPreferencesKey("ambient_glow_enabled")
        val DEFAULT_COMPRESSION = stringPreferencesKey("default_compression")
        val DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
        val DEFAULT_MARGIN = stringPreferencesKey("default_margin")
        val READER_SCROLL_MODE = stringPreferencesKey("reader_scroll_mode")
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")
        val PERFORMANCE_MODE = stringPreferencesKey("performance_mode")
        val WATERMARK_ENABLED = booleanPreferencesKey("paper_watermark_enabled")
        val WATERMARK_LOGO_PATH = stringPreferencesKey("paper_watermark_logo_path")
        val WATERMARK_OPACITY = intPreferencesKey("paper_watermark_opacity")
        val WATERMARK_SIZE = intPreferencesKey("paper_watermark_size")
        val WATERMARK_GRAYSCALE = booleanPreferencesKey("paper_watermark_grayscale")
        val WATERMARK_PLACEMENT = stringPreferencesKey("paper_watermark_placement")
        val WATERMARK_PAGE_SCOPE = stringPreferencesKey("paper_watermark_page_scope")
        val WATERMARK_ORIGINAL_LOGO_PATH = stringPreferencesKey("paper_watermark_original_logo_path")
        val WATERMARK_BG_REMOVE_MODE = stringPreferencesKey("paper_watermark_bg_remove_mode")
        val WATERMARK_BG_TOLERANCE = intPreferencesKey("paper_watermark_bg_tolerance")
    }

    val preferences: Flow<AppPreferences> = context.dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
        val recentSearches = prefs[Keys.RECENT_SEARCHES]?.let { json ->
            runCatching { Json.decodeFromString<List<String>>(json) }.getOrDefault(emptyList())
        } ?: emptyList()

        AppPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            colorPalette = prefs[Keys.COLOR_PALETTE]?.let { runCatching { ColorPalette.valueOf(it) }.getOrNull() }
                ?: ColorPalette.IMPERIAL_NAVY,
            motionStyle = when (prefs[Keys.MOTION_STYLE]) {
                MotionStyle.PRECISION.name, "KINETIC" -> MotionStyle.PRECISION
                MotionStyle.CINEMA.name, "SERENE" -> MotionStyle.CINEMA
                else -> MotionStyle.FLUID
            },
            glassSurfaceStyle = prefs[Keys.GLASS_SURFACE_STYLE]?.let {
                runCatching { GlassSurfaceStyle.valueOf(it) }.getOrNull()
            } ?: GlassSurfaceStyle.FROSTED,
            cornerStyle = prefs[Keys.CORNER_STYLE]?.let {
                runCatching { CornerStyle.valueOf(it) }.getOrNull()
            } ?: CornerStyle.SOFT,
            ambientGlowEnabled = prefs[Keys.AMBIENT_GLOW_ENABLED] ?: true,
            defaultCompression = prefs[Keys.DEFAULT_COMPRESSION]?.let { runCatching { CompressionTier.valueOf(it) }.getOrNull() }
                ?: CompressionTier.MEDIUM,
            defaultPageSize = prefs[Keys.DEFAULT_PAGE_SIZE]?.let { runCatching { PageSizePreset.valueOf(it) }.getOrNull() }
                ?: PageSizePreset.FIT_TO_IMAGE,
            defaultMargin = prefs[Keys.DEFAULT_MARGIN]?.let { runCatching { PageMarginOption.valueOf(it) }.getOrNull() }
                ?: PageMarginOption.NONE,
            defaultReaderScrollMode = prefs[Keys.READER_SCROLL_MODE]?.let { runCatching { ReaderScrollMode.valueOf(it) }.getOrNull() }
                ?: ReaderScrollMode.VERTICAL,
            isGridView = prefs[Keys.IS_GRID_VIEW] ?: false,
            recentSearches = recentSearches,
            performanceMode = prefs[Keys.PERFORMANCE_MODE]?.let { runCatching { PerformanceMode.valueOf(it) }.getOrNull() }
                ?: PerformanceMode.AUTO,
            paperWatermark = PaperWatermarkConfig(
                enabled = prefs[Keys.WATERMARK_ENABLED] ?: false,
                logoPath = prefs[Keys.WATERMARK_LOGO_PATH]?.takeIf { it.isNotBlank() },
                originalLogoPath = prefs[Keys.WATERMARK_ORIGINAL_LOGO_PATH]?.takeIf { it.isNotBlank() },
                opacityPercent = (prefs[Keys.WATERMARK_OPACITY] ?: PaperWatermarkConfig.DEFAULT_OPACITY_PERCENT)
                    .coerceIn(PaperWatermarkConfig.MIN_OPACITY_PERCENT, PaperWatermarkConfig.MAX_OPACITY_PERCENT),
                sizePercent = (prefs[Keys.WATERMARK_SIZE] ?: PaperWatermarkConfig.DEFAULT_SIZE_PERCENT)
                    .coerceIn(PaperWatermarkConfig.MIN_SIZE_PERCENT, PaperWatermarkConfig.MAX_SIZE_PERCENT),
                grayscaleWashout = prefs[Keys.WATERMARK_GRAYSCALE] ?: true,
                placement = prefs[Keys.WATERMARK_PLACEMENT]?.let { runCatching { WatermarkPlacement.valueOf(it) }.getOrNull() }
                    ?: WatermarkPlacement.CENTER,
                pageScope = prefs[Keys.WATERMARK_PAGE_SCOPE]?.let { runCatching { WatermarkPageScope.valueOf(it) }.getOrNull() }
                    ?: WatermarkPageScope.ALL_PAGES,
                bgRemoveMode = prefs[Keys.WATERMARK_BG_REMOVE_MODE]?.let { runCatching { WatermarkBgRemoveMode.valueOf(it) }.getOrNull() }
                    ?: WatermarkBgRemoveMode.AUTO_WHITE,
                bgTolerance = (prefs[Keys.WATERMARK_BG_TOLERANCE] ?: PaperWatermarkConfig.DEFAULT_BG_TOLERANCE)
                    .coerceIn(PaperWatermarkConfig.MIN_BG_TOLERANCE, PaperWatermarkConfig.MAX_BG_TOLERANCE)
            )
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorPalette(palette: ColorPalette) {
        context.dataStore.edit { it[Keys.COLOR_PALETTE] = palette.name }
    }

    suspend fun setMotionStyle(style: MotionStyle) {
        context.dataStore.edit { it[Keys.MOTION_STYLE] = style.name }
    }

    suspend fun setGlassSurfaceStyle(style: GlassSurfaceStyle) {
        context.dataStore.edit { it[Keys.GLASS_SURFACE_STYLE] = style.name }
    }

    suspend fun setCornerStyle(style: CornerStyle) {
        context.dataStore.edit { it[Keys.CORNER_STYLE] = style.name }
    }

    suspend fun setAmbientGlowEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AMBIENT_GLOW_ENABLED] = enabled }
    }

    suspend fun setDefaultCompression(tier: CompressionTier) {
        context.dataStore.edit { it[Keys.DEFAULT_COMPRESSION] = tier.name }
    }

    suspend fun setDefaultPageSize(size: PageSizePreset) {
        context.dataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size.name }
    }

    suspend fun setDefaultMargin(margin: PageMarginOption) {
        context.dataStore.edit { it[Keys.DEFAULT_MARGIN] = margin.name }
    }

    suspend fun setReaderScrollMode(mode: ReaderScrollMode) {
        context.dataStore.edit { it[Keys.READER_SCROLL_MODE] = mode.name }
    }

    suspend fun setGridView(isGrid: Boolean) {
        context.dataStore.edit { it[Keys.IS_GRID_VIEW] = isGrid }
    }

    suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]?.let { json ->
                runCatching { Json.decodeFromString<List<String>>(json) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) })
                .take(8)
            prefs[Keys.RECENT_SEARCHES] = Json.encodeToString(updated)
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) {
        context.dataStore.edit { it[Keys.PERFORMANCE_MODE] = mode.name }
    }

    suspend fun updatePaperWatermark(config: PaperWatermarkConfig) {
        val clean = config.sanitized()
        context.dataStore.edit { prefs ->
            prefs[Keys.WATERMARK_ENABLED] = clean.enabled && !clean.logoPath.isNullOrBlank()
            if (clean.logoPath.isNullOrBlank()) {
                prefs.remove(Keys.WATERMARK_LOGO_PATH)
                prefs.remove(Keys.WATERMARK_ORIGINAL_LOGO_PATH)
            } else {
                prefs[Keys.WATERMARK_LOGO_PATH] = clean.logoPath
                if (clean.originalLogoPath.isNullOrBlank()) {
                    prefs.remove(Keys.WATERMARK_ORIGINAL_LOGO_PATH)
                } else {
                    prefs[Keys.WATERMARK_ORIGINAL_LOGO_PATH] = clean.originalLogoPath
                }
            }
            prefs[Keys.WATERMARK_OPACITY] = clean.opacityPercent
            prefs[Keys.WATERMARK_SIZE] = clean.sizePercent
            prefs[Keys.WATERMARK_GRAYSCALE] = clean.grayscaleWashout
            prefs[Keys.WATERMARK_PLACEMENT] = clean.placement.name
            prefs[Keys.WATERMARK_PAGE_SCOPE] = clean.pageScope.name
            prefs[Keys.WATERMARK_BG_REMOVE_MODE] = clean.bgRemoveMode.name
            prefs[Keys.WATERMARK_BG_TOLERANCE] = clean.bgTolerance
        }
    }
}
