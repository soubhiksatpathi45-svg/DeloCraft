package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.StrictMode
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.DeloCraftDatabase
import com.example.data.local.DevicePdfScanner
import com.example.data.local.PreferencesRepository
import com.example.data.local.StorageHelper
import com.example.data.repository.PdfRepository
import com.example.domain.model.PerformanceMode
import com.example.engine.DevicePerformanceProfile
import com.example.engine.ImageProcessingEngine
import com.example.engine.OfficeConversionEngine
import com.example.engine.PaperWatermarkEngine
import com.example.engine.PdfEditorEngine
import com.example.engine.PdfGeneratorEngine
import com.example.engine.PdfRenderCache
import com.example.engine.ShareAndPrintHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(private val application: Application) {
    @Volatile
    var performanceProfile: DevicePerformanceProfile = DevicePerformanceProfile.detect(application)
        private set

    val storageHelper = StorageHelper(application)
    val preferencesRepository = PreferencesRepository(application)
    val database = DeloCraftDatabase.getInstance(application)
    val devicePdfScanner = DevicePdfScanner(application, storageHelper)
    val pdfRepository = PdfRepository(
        context = application,
        pdfDao = database.pdfDocumentDao(),
        signatureDao = database.signatureDao(),
        draftDao = database.draftSessionDao(),
        scanner = devicePdfScanner,
        storageHelper = storageHelper
    )
    val imageEngine = ImageProcessingEngine(application)
    val paperWatermarkEngine = PaperWatermarkEngine(application, storageHelper)
    val pdfGeneratorEngine = PdfGeneratorEngine(imageEngine, storageHelper, paperWatermarkEngine) { performanceProfile }
    val pdfEditorEngine = PdfEditorEngine(application, storageHelper, imageEngine) { performanceProfile }
    val officeConversionEngine = OfficeConversionEngine(
        application,
        storageHelper,
        pdfEditorEngine,
        imageEngine,
        paperWatermarkEngine
    ) { performanceProfile }
    val pdfRenderCache = PdfRenderCache(application, performanceProfile)
    val ocrEngine = com.example.engine.PdfOcrEngine(application, storageHelper, pdfEditorEngine) { performanceProfile }
    val translationEngine = com.example.engine.OfflineTranslationEngine(application, storageHelper) { performanceProfile }
    val digitalInkEngine = com.example.engine.DigitalInkEngine(application, storageHelper) { performanceProfile }
    val shareAndPrintHelper = ShareAndPrintHelper(application, storageHelper)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun persistPaperWatermark(config: com.example.domain.model.PaperWatermarkConfig) {
        val clean = config.sanitized()
        appScope.launch {
            runCatching { preferencesRepository.updatePaperWatermark(clean) }
        }
    }

    fun applyPerformanceMode(mode: PerformanceMode) {
        if (performanceProfile.mode == mode) return
        val updated = DevicePerformanceProfile.detect(application, mode)
        performanceProfile = updated
        pdfRenderCache.updateProfile(updated)
    }

    fun trimAllMemoryCaches(level: Int = ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
        pdfRenderCache.trimMemory(level)
        Coil.imageLoader(application).memoryCache?.trimMemory(level)
    }
}

class DeloCraftApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
        }
        container = AppContainer(this)

        // Warm PDFBox, immediately wipe leftover decrypted PDFs, and prune stale scratch files off the main thread
        appScope.launch {
            runCatching { PDFBoxResourceLoader.init(applicationContext) }
            runCatching { container.storageHelper.pruneUnlockedTempFiles() }
            runCatching { container.storageHelper.pruneStaleTempFiles(maxAgeMs = 12L * 60L * 60L * 1000L) }
        }

        // Keep runtime resource profile synced whenever user changes Performance Mode
        appScope.launch {
            container.preferencesRepository.preferences
                .map { it.performanceMode }
                .distinctUntilChanged()
                .collect { mode ->
                    container.applyPerformanceMode(mode)
                }
        }
    }

    override fun newImageLoader(): ImageLoader {
        val profile = if (::container.isInitialized) {
            container.performanceProfile
        } else {
            DevicePerformanceProfile.detect(this)
        }
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(profile.coilMemoryCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_thumb_cache"))
                    .maxSizeBytes(profile.coilDiskCacheBytes)
                    .build()
            }
            .allowRgb565(true)
            .crossfade(!profile.isBudgetTier)
            .respectCacheHeaders(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) {
            container.trimAllMemoryCaches(level)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::container.isInitialized) {
            container.pdfRenderCache.clearAll()
            Coil.imageLoader(this).memoryCache?.clear()
        }
    }
}
