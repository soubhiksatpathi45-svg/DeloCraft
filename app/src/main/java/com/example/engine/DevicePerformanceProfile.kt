package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import com.example.domain.model.PerformanceMode
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import java.io.File

/**
 * Hardware-aware resource profile that keeps DeloCraft fast, crisp, and crash-free
 * across budget Android phones (2–4 GB RAM, older GPUs/CPUs, API 24+) as well as flagships.
 */
data class DevicePerformanceProfile(
    val mode: PerformanceMode,
    val isLowRamDevice: Boolean,
    val memoryClassMb: Int,
    val cpuCores: Int,
    val isBudgetTier: Boolean,
    val thumbnailCacheMaxKb: Int,
    val coilMemoryCachePercent: Double,
    val coilDiskCacheBytes: Long,
    val thumbnailWidthPx: Int,
    val maxReaderPageWidthPx: Int,
    val maxExportLongEdgeCapPx: Int,
    val thumbnailBitmapConfig: Bitmap.Config,
    val readerBitmapConfig: Bitmap.Config,
    val useTempFileOnlyForPdfBox: Boolean,
    val pdfBoxMaxHeapBytes: Long,
    val maxParallelWorkers: Int,
    val reducedGlassEffects: Boolean,
    val splashDurationMs: Long,
    val navTransitionDurationMs: Int
) {
    val tierLabel: String
        get() = when {
            mode == PerformanceMode.LITE -> "Lite (Budget Mode)"
            mode == PerformanceMode.BALANCED -> "Balanced"
            isBudgetTier -> "Auto • Budget-Optimized"
            else -> "Auto • High Performance"
        }

    fun createPdfBoxMemorySetting(tempDir: File? = null): MemoryUsageSetting {
        val setting = if (useTempFileOnlyForPdfBox) {
            MemoryUsageSetting.setupTempFileOnly()
        } else {
            MemoryUsageSetting.setupMixed(pdfBoxMaxHeapBytes)
        }
        if (tempDir != null) {
            runCatching {
                if (tempDir.exists() || tempDir.mkdirs()) {
                    setting.setTempDir(tempDir)
                }
            }
        }
        return setting
    }

    companion object {
        fun detect(
            context: Context,
            mode: PerformanceMode = PerformanceMode.AUTO
        ): DevicePerformanceProfile {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isLowRam = runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)
            val memClassMb = runCatching { am?.memoryClass ?: 128 }.getOrDefault(128).coerceAtLeast(64)
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            val autoBudget = isLowRam || memClassMb <= 192 || cores <= 4

            return fromMetrics(
                mode = mode,
                isLowRamDevice = isLowRam,
                memoryClassMb = memClassMb,
                cpuCores = cores,
                autoBudget = autoBudget
            )
        }

        fun fromMetrics(
            mode: PerformanceMode,
            isLowRamDevice: Boolean,
            memoryClassMb: Int,
            cpuCores: Int,
            autoBudget: Boolean = isLowRamDevice || memoryClassMb <= 192 || cpuCores <= 4
        ): DevicePerformanceProfile {
            val effectiveBudget = when (mode) {
                PerformanceMode.LITE -> true
                PerformanceMode.BALANCED -> false
                PerformanceMode.AUTO -> autoBudget
            }

            return if (effectiveBudget) {
                val thumbCacheKb = (memoryClassMb * 1024 / 10).coerceIn(6 * 1024, 24 * 1024)
                DevicePerformanceProfile(
                    mode = mode,
                    isLowRamDevice = isLowRamDevice,
                    memoryClassMb = memoryClassMb,
                    cpuCores = cpuCores,
                    isBudgetTier = true,
                    thumbnailCacheMaxKb = thumbCacheKb,
                    coilMemoryCachePercent = 0.12,
                    coilDiskCacheBytes = 32L * 1024L * 1024L,
                    thumbnailWidthPx = 180,
                    maxReaderPageWidthPx = 1080,
                    maxExportLongEdgeCapPx = 2200,
                    // RGB_565 uses exactly 50% RAM of ARGB_8888 for opaque white PDF pages
                    thumbnailBitmapConfig = Bitmap.Config.RGB_565,
                    readerBitmapConfig = Bitmap.Config.RGB_565,
                    useTempFileOnlyForPdfBox = true,
                    pdfBoxMaxHeapBytes = 8L * 1024L * 1024L,
                    maxParallelWorkers = 1,
                    reducedGlassEffects = true,
                    splashDurationMs = 620L,
                    navTransitionDurationMs = 170
                )
            } else {
                val thumbCacheKb = (memoryClassMb * 1024 / 6).coerceIn(16 * 1024, 64 * 1024)
                DevicePerformanceProfile(
                    mode = mode,
                    isLowRamDevice = isLowRamDevice,
                    memoryClassMb = memoryClassMb,
                    cpuCores = cpuCores,
                    isBudgetTier = false,
                    thumbnailCacheMaxKb = thumbCacheKb,
                    coilMemoryCachePercent = 0.20,
                    coilDiskCacheBytes = 64L * 1024L * 1024L,
                    thumbnailWidthPx = 240,
                    maxReaderPageWidthPx = 1600,
                    maxExportLongEdgeCapPx = Int.MAX_VALUE,
                    thumbnailBitmapConfig = Bitmap.Config.RGB_565,
                    readerBitmapConfig = Bitmap.Config.ARGB_8888,
                    useTempFileOnlyForPdfBox = false,
                    pdfBoxMaxHeapBytes = 24L * 1024L * 1024L,
                    maxParallelWorkers = cpuCores.coerceIn(2, 4),
                    reducedGlassEffects = false,
                    splashDurationMs = 980L,
                    navTransitionDurationMs = 210
                )
            }
        }
    }
}
