package com.example.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class HomeTab(val label: String) {
    ALL("All PDFs"),
    CREATED("Created"),
    RECENT("Recent"),
    FAVORITES("Favorites")
}

enum class SortField(val label: String) {
    MODIFIED_DATE("Modified Date"),
    CREATED_DATE("Created Date"),
    NAME("Name"),
    FILE_SIZE("File Size")
}

enum class SortDirection {
    ASCENDING,
    DESCENDING
}

@Immutable
data class SortOption(
    val field: SortField = SortField.MODIFIED_DATE,
    val direction: SortDirection = SortDirection.DESCENDING
)

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ColorPalette(val label: String, val tagline: String) {
    IMPERIAL_NAVY("Imperial Navy", "Midnight blue, ruby & gold"),
    EMERALD_ATELIER("Emerald Atelier", "Forest emerald & bronze"),
    VELVET_BURGUNDY("Velvet Burgundy", "Deep wine, indigo & rose"),
    OBSIDIAN_GOLD("Obsidian Gold", "Carbon black & brushed gold"),
    ARCTIC_SLATE("Arctic Slate", "Glacier cobalt & copper"),
    ROYAL_AMETHYST("Royal Amethyst", "Plum velvet, iris & champagne"),
    CEDAR_TERRACOTTA("Cedar Terracotta", "Warm clay, espresso & brass"),
    MIDNIGHT_JADE("Midnight Jade", "Deep sea teal, mint & silver")
}

enum class GlassSurfaceStyle(val label: String, val description: String) {
    FROSTED("Frosted", "Balanced translucent glass & rim"),
    CRYSTAL("Crystal", "Sharp specular sheen & rich depth"),
    MATTE("Matte", "Calm flat paper, ultra-low glare")
}

enum class CornerStyle(val label: String, val description: String) {
    SHARP("Sharp", "Architectural crisp corners"),
    SOFT("Soft", "Balanced DeloCraft curves"),
    ROUNDED("Pill", "Expressive generous radii")
}

enum class MotionStyle(val label: String, val description: String) {
    PRECISION("Precision", "Taut mechanical snap"),
    FLUID("Fluid", "Weighted architectural settle"),
    CINEMA("Cinema", "Calm gallery glide")
}

enum class PerformanceMode(val label: String, val description: String) {
    AUTO("Auto", "Matches your phone automatically"),
    BALANCED("Balanced", "Full glass look and sharper pages"),
    LITE("Lite", "Uses half the memory on older phones")
}

enum class ReaderScrollMode(val label: String) {
    VERTICAL("Vertical"),
    HORIZONTAL("Swipe")
}

enum class CompressionTier(
    val label: String,
    val jpegQuality: Int,
    val maxLongEdgePx: Int,
    val description: String
) {
    ORIGINAL("Original", 100, Int.MAX_VALUE, "Full quality, no resizing"),
    HIGH("High", 85, 2400, "Sharp look, reasonable size"),
    MEDIUM("Medium", 65, 1600, "Good balance (default)"),
    LOW("Low", 40, 1080, "Smallest file size")
}

enum class PageSizePreset(
    val label: String,
    val widthPt: Float,
    val heightPt: Float
) {
    FIT_TO_IMAGE("Fit to Image (Auto)", 0f, 0f),
    A4("A4 (210×297 mm)", 595.28f, 841.89f),
    US_LETTER("US Letter (8.5×11 in)", 612f, 792f),
    LEGAL("Legal (8.5×14 in)", 612f, 1008f),
    A3("A3 (297×420 mm)", 841.89f, 1190.55f),
    A5("A5 (148×210 mm)", 419.53f, 595.28f),
    BUSINESS_CARD("Business Card (3.5×2 in)", 252f, 144f),
    CUSTOM("Custom Size (mm)", 595.28f, 841.89f)
}

enum class PageBackgroundOption(val label: String, val r: Int, val g: Int, val b: Int) {
    WHITE("White", 255, 255, 255),
    WARM_PAPER("Warm Cream", 250, 246, 238),
    SOFT_GRAY("Soft Gray", 241, 244, 249),
    DARK("Dark Canvas", 20, 23, 32)
}

enum class PageOrientationOption(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PageMarginOption(val label: String, val marginPt: Float) {
    NONE("None (0mm)", 0f),
    SMALL("Small (8mm)", 22.68f),
    NORMAL("Normal (16mm)", 45.35f),
    LARGE("Large (24mm)", 68.03f)
}

enum class ScalingOption(val label: String) {
    FIT_INSIDE("Fit Inside"),
    FILL_PAGE("Fill Page")
}

enum class WatermarkPlacement(val label: String) {
    CENTER("Center"),
    TOP_CENTER("Top-Center"),
    TILED("Tiled")
}

enum class WatermarkPageScope(val label: String) {
    ALL_PAGES("All Pages"),
    FIRST_PAGE_ONLY("First Page Only")
}

enum class WatermarkBgRemoveMode(val label: String, val description: String) {
    AUTO_WHITE("White BG", "Removes white outer borders"),
    SMART_AI("AI Cutout", "On-device ML Kit subject removal"),
    SOLID_COLOR("Color BG", "Removes any corner/border color"),
    NONE("Original", "Keeps original logo background")
}

@Immutable
@Serializable
data class PaperWatermarkConfig(
    val enabled: Boolean = false,
    val logoPath: String? = null,
    val originalLogoPath: String? = null,
    val opacityPercent: Int = DEFAULT_OPACITY_PERCENT,
    val sizePercent: Int = DEFAULT_SIZE_PERCENT,
    val grayscaleWashout: Boolean = true,
    val placement: WatermarkPlacement = WatermarkPlacement.CENTER,
    val pageScope: WatermarkPageScope = WatermarkPageScope.ALL_PAGES,
    val bgRemoveMode: WatermarkBgRemoveMode = WatermarkBgRemoveMode.AUTO_WHITE,
    val bgTolerance: Int = DEFAULT_BG_TOLERANCE
) {
    val isActive: Boolean
        get() = enabled && !logoPath.isNullOrBlank()

    fun shouldApplyToPage(pageIndexZeroBased: Int): Boolean {
        if (!isActive) return false
        return when (pageScope) {
            WatermarkPageScope.ALL_PAGES -> true
            WatermarkPageScope.FIRST_PAGE_ONLY -> pageIndexZeroBased == 0
        }
    }

    fun sanitized(): PaperWatermarkConfig = copy(
        opacityPercent = opacityPercent.coerceIn(MIN_OPACITY_PERCENT, MAX_OPACITY_PERCENT),
        sizePercent = sizePercent.coerceIn(MIN_SIZE_PERCENT, MAX_SIZE_PERCENT),
        bgTolerance = bgTolerance.coerceIn(MIN_BG_TOLERANCE, MAX_BG_TOLERANCE)
    )

    companion object {
        const val MIN_OPACITY_PERCENT = 5
        const val MAX_OPACITY_PERCENT = 40
        const val DEFAULT_OPACITY_PERCENT = 12
        const val MIN_SIZE_PERCENT = 20
        const val MAX_SIZE_PERCENT = 70
        const val DEFAULT_SIZE_PERCENT = 40
        const val MIN_BG_TOLERANCE = 12
        const val MAX_BG_TOLERANCE = 72
        const val DEFAULT_BG_TOLERANCE = 32
    }
}

enum class PagesPerSheetPreset(
    val label: String,
    val cols: Int,
    val rows: Int
) {
    ONE("1 / sheet", 1, 1),
    TWO("2 / sheet", 2, 1),
    FOUR("4 / sheet", 2, 2),
    SIX("6 / sheet", 2, 3),
    NINE("9 / sheet", 3, 3),
    SIXTEEN("16 / sheet", 4, 4),
    CUSTOM("Custom", 2, 2);

    val count: Int get() = cols * rows
}

enum class SheetOrderOption(val label: String) {
    HORIZONTAL("Left → Right"),
    VERTICAL("Top → Bottom")
}

data class PagesPerSheetConfig(
    val preset: PagesPerSheetPreset = PagesPerSheetPreset.FOUR,
    val customCols: Int = 2,
    val customRows: Int = 2,
    val pageSize: PageSizePreset = PageSizePreset.A4,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val orientation: PageOrientationOption = PageOrientationOption.AUTO,
    val order: SheetOrderOption = SheetOrderOption.HORIZONTAL,
    val marginMm: Float = 8f,
    val cellGapMm: Float = 4f,
    val drawCellBorders: Boolean = true,
    val includeSheetNumbers: Boolean = false
) {
    val effectiveCols: Int
        get() = if (preset == PagesPerSheetPreset.CUSTOM) customCols.coerceIn(1, 6) else preset.cols

    val effectiveRows: Int
        get() = if (preset == PagesPerSheetPreset.CUSTOM) customRows.coerceIn(1, 6) else preset.rows

    val pagesPerSheet: Int
        get() = (effectiveCols * effectiveRows).coerceAtLeast(1)
}

enum class DocumentFilter(val label: String) {
    ORIGINAL("Original"),
    DOCS("Docs"),
    IMAGE("Image"),
    SUPER("Super"),
    AUTO_ENHANCE("Enhance"),
    ENHANCE2("Enhance2"),
    CRISP_BW("B&W"),
    BW2("B&W2"),
    GRAYSCALE("Gray"),
    INVERT("Invert"),
    MAGIC_COLOR("Magic"),
    LIGHTEN("Lighten");

    companion object {
        val EditorStrip: List<DocumentFilter> = listOf(
            ORIGINAL, DOCS, IMAGE, SUPER, AUTO_ENHANCE, ENHANCE2, CRISP_BW, BW2, GRAYSCALE, INVERT
        )
    }
}

enum class CropAspectPreset(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    FREE("Free", null),
    A4("A4", 210f / 297f),
    US_LETTER("US Letter", 8.5f / 11f),
    ID_CARD("ID Card", 85.6f / 53.98f),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f)
}

enum class TargetDpiOption(val label: String, val maxLongEdgePx: Int) {
    AUTO("Auto-Fit", 0),
    DPI_72("72 DPI (Screen)", 1000),
    DPI_150("150 DPI (Standard)", 1800),
    DPI_300("300 DPI (Print)", 3500)
}

@Serializable
data class NormalizedPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class NormalizedRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
)

@Serializable
data class DoodlePath(
    val points: List<NormalizedPoint>,
    val colorArgb: Long,
    val strokeWidthNorm: Float,
    val alpha: Float = 1f,
    val isHighlighter: Boolean = false
)

@Serializable
data class ImageEditConfig(
    val rotationDegrees: Int = 0,
    val straightenDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropRect: NormalizedRect = NormalizedRect(),
    val perspectiveCorners: List<NormalizedPoint>? = null, // TL, TR, BR, BL in 0..1
    val filter: DocumentFilter = DocumentFilter.ORIGINAL,
    val brightness: Float = 0f, // -0.5..0.5
    val contrast: Float = 1f,   // 0.5..1.8
    val saturation: Float = 1f, // 0..2
    val details: Float = 0f,    // 0..1 sharpen / clarity
    val scalePercent: Int = 100,
    val targetDpi: TargetDpiOption = TargetDpiOption.AUTO,
    val compressionTierOverride: CompressionTier? = null,
    val doodles: List<DoodlePath> = emptyList()
)

@Serializable
data class WorkspaceImage(
    val id: String,
    val sourcePath: String,
    val displayName: String,
    val sizeBytes: Long,
    val dateAddedMs: Long,
    val editConfig: ImageEditConfig = ImageEditConfig()
)

data class ConversionConfig(
    val fileName: String,
    val compressionTier: CompressionTier = CompressionTier.MEDIUM,
    val customJpegQuality: Int? = null,
    val pageSize: PageSizePreset = PageSizePreset.FIT_TO_IMAGE,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val orientation: PageOrientationOption = PageOrientationOption.AUTO,
    val margin: PageMarginOption = PageMarginOption.NONE,
    val customMarginMm: Float? = null,
    val scaling: ScalingOption = ScalingOption.FIT_INSIDE,
    val pageBackground: PageBackgroundOption = PageBackgroundOption.WHITE,
    val includePageNumbers: Boolean = false,
    val addThinBorder: Boolean = false,
    val pagesPerSheet: PagesPerSheetPreset = PagesPerSheetPreset.ONE,
    val sheetCustomCols: Int = 2,
    val sheetCustomRows: Int = 2,
    val sheetOrder: SheetOrderOption = SheetOrderOption.HORIZONTAL,
    val cellGapMm: Float = 4f,
    val password: String? = null,
    val reduceSizeFurther: Boolean = false,
    val watermark: PaperWatermarkConfig = PaperWatermarkConfig()
) {
    val effectiveCols: Int
        get() = if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) sheetCustomCols.coerceIn(1, 6) else pagesPerSheet.cols

    val effectiveRows: Int
        get() = if (pagesPerSheet == PagesPerSheetPreset.CUSTOM) sheetCustomRows.coerceIn(1, 6) else pagesPerSheet.rows
}

@Immutable
data class PdfDocument(
    val id: Long = 0,
    val filePath: String,
    val contentUri: String?,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val createdAt: Long,
    val modifiedAt: Long,
    val lastOpenedAt: Long,
    val lastReadPage: Int,
    val isFavorite: Boolean,
    val isCreatedByApp: Boolean,
    val isPasswordProtected: Boolean,
    val isCorrupted: Boolean = false,
    val thumbnailKey: String = ""
)

data class SavedSignature(
    val id: Long = 0,
    val name: String,
    val filePath: String,
    val createdAt: Long
)

@Serializable
data class PdfTextAnnotation(
    val id: String,
    val pageIndex: Int,
    val text: String,
    val xNorm: Float,
    val yNorm: Float,
    val widthNorm: Float = 0.35f,
    val fontSizeSp: Float = 16f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val colorArgb: Long = 0xFF1A1C1E,
    val backgroundArgb: Long? = null,
    val rotationDeg: Float = 0f
)

@Serializable
data class PdfSignaturePlacement(
    val id: String,
    val pageIndex: Int,
    val imagePath: String,
    val xNorm: Float,
    val yNorm: Float,
    val widthNorm: Float = 0.28f,
    val heightNorm: Float = 0.12f
)

@Serializable
data class PdfPageStroke(
    val id: String,
    val pageIndex: Int,
    val stroke: DoodlePath
)

@Immutable
data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val colorPalette: ColorPalette = ColorPalette.IMPERIAL_NAVY,
    val motionStyle: MotionStyle = MotionStyle.FLUID,
    val glassSurfaceStyle: GlassSurfaceStyle = GlassSurfaceStyle.FROSTED,
    val cornerStyle: CornerStyle = CornerStyle.SOFT,
    val ambientGlowEnabled: Boolean = true,
    val defaultCompression: CompressionTier = CompressionTier.MEDIUM,
    val defaultPageSize: PageSizePreset = PageSizePreset.FIT_TO_IMAGE,
    val defaultMargin: PageMarginOption = PageMarginOption.NONE,
    val defaultReaderScrollMode: ReaderScrollMode = ReaderScrollMode.VERTICAL,
    val isGridView: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val performanceMode: PerformanceMode = PerformanceMode.AUTO,
    val paperWatermark: PaperWatermarkConfig = PaperWatermarkConfig()
)
