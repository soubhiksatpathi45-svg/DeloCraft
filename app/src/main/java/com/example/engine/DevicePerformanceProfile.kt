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
    val navTransitionDurationMs: Int,
    val totalRamBytes: Long = 0L
) {
    val tierLabel: String
        get() = when {
            mode == PerformanceMode.LITE -> "Lite"
            mode == PerformanceMode.BALANCED -> "Balanced"
            isBudgetTier -> "Auto (Lite)"
            else -> "Auto (Standard)"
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
            val totalRamBytes = runCatching {
                val info = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(info)
                info.totalMem
            }.getOrDefault(0L)
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            // Treat 2GB, 3GB, and 4GB RAM devices (reported ~3.4-4.2 GB totalMem) as budget tier
            // even when paired with 8-core CPUs and 256MB memoryClass.
            val is4GbOrLess = totalRamBytes in 1L..4_600_000_000L
            val autoBudget = isLowRam || is4GbOrLess || memClassMb <= 192 || cores <= 4

            return fromMetrics(
                mode = mode,
                isLowRamDevice = isLowRam,
                memoryClassMb = memClassMb,
                cpuCores = cores,
                autoBudget = autoBudget,
                totalRamBytes = totalRamBytes
            )
        }

        fun fromMetrics(
            mode: PerformanceMode,
            isLowRamDevice: Boolean,
            memoryClassMb: Int,
            cpuCores: Int,
            totalRamBytes: Long = 0L,
            autoBudget: Boolean = isLowRamDevice ||
                (totalRamBytes in 1L..4_600_000_000L) ||
                memoryClassMb <= 192 ||
                cpuCores <= 4
        ): DevicePerformanceProfile {
            val effectiveBudget = when (mode) {
                PerformanceMode.LITE -> true
                PerformanceMode.BALANCED -> false
                PerformanceMode.AUTO -> autoBudget
            }

            return if (effectiveBudget) {
                val heapKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(memoryClassMb * 1024)
                val targetKb = (heapKb * 0.085f).toInt()
                val thumbCacheKb = targetKb.coerceIn(6 * 1024, 16 * 1024)
                DevicePerformanceProfile(
                    mode = mode,
                    isLowRamDevice = isLowRamDevice,
                    memoryClassMb = memoryClassMb,
                    cpuCores = cpuCores,
                    isBudgetTier = true,
                    thumbnailCacheMaxKb = thumbCacheKb,
                    coilMemoryCachePercent = 0.08,
                    coilDiskCacheBytes = 24L * 1024L * 1024L,
                    thumbnailWidthPx = 160,
                    maxReaderPageWidthPx = 1080,
                    maxExportLongEdgeCapPx = 2000,
                    // RGB_565 uses exactly 50% RAM of ARGB_8888 for opaque white PDF pages
                    thumbnailBitmapConfig = Bitmap.Config.RGB_565,
                    readerBitmapConfig = Bitmap.Config.RGB_565,
                    useTempFileOnlyForPdfBox = true,
                    pdfBoxMaxHeapBytes = 6L * 1024L * 1024L,
                    maxParallelWorkers = 1,
                    reducedGlassEffects = true,
                    splashDurationMs = 760L,
                    navTransitionDurationMs = 280,
                    totalRamBytes = totalRamBytes
                )
            } else {
                val heapKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(memoryClassMb * 1024)
                val targetKb = (heapKb * 0.16f).toInt()
                val thumbCacheKb = targetKb.coerceIn(24 * 1024, 96 * 1024)
                DevicePerformanceProfile(
                    mode = mode,
                    isLowRamDevice = isLowRamDevice,
                    memoryClassMb = memoryClassMb,
                    cpuCores = cpuCores,
                    isBudgetTier = false,
                    thumbnailCacheMaxKb = thumbCacheKb,
                    coilMemoryCachePercent = 0.22,
                    coilDiskCacheBytes = 96L * 1024L * 1024L,
                    thumbnailWidthPx = 360,
                    maxReaderPageWidthPx = 2400,
                    maxExportLongEdgeCapPx = Int.MAX_VALUE,
                    thumbnailBitmapConfig = Bitmap.Config.RGB_565,
                    readerBitmapConfig = Bitmap.Config.ARGB_8888,
                    useTempFileOnlyForPdfBox = false,
                    pdfBoxMaxHeapBytes = 32L * 1024L * 1024L,
                    maxParallelWorkers = cpuCores.coerceIn(2, 4),
                    reducedGlassEffects = false,
                    splashDurationMs = 1050L,
                    navTransitionDurationMs = 380,
                    totalRamBytes = totalRamBytes
                )
            }
        }
    }
}
