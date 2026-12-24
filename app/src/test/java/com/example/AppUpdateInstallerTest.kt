package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ApkDownloadState
import com.example.engine.AppUpdateInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateInstallerTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        AppUpdateInstaller.clearCachedUpdates(context)
    }

    @Test
    fun isAllowedRedirectUrl_allowsOnlyHttpsGitHubReleaseHosts() {
        assertTrue(AppUpdateInstaller.isAllowedRedirectUrl("https://github.com/soubhiksatpathi45-svg/DeloCraft/releases/download/v3.2.1/app-debug.apk"))
        assertTrue(AppUpdateInstaller.isAllowedRedirectUrl("https://objects.githubusercontent.com/github-production-release-asset/12345"))
        assertTrue(AppUpdateInstaller.isAllowedRedirectUrl("https://release-assets.githubusercontent.com/github-production-release-asset/12345"))

        assertFalse(AppUpdateInstaller.isAllowedRedirectUrl("http://github.com/soubhiksatpathi45-svg/DeloCraft/app-debug.apk"))
        assertFalse(AppUpdateInstaller.isAllowedRedirectUrl("https://evil.example.com/malware.apk"))
        assertFalse(AppUpdateInstaller.isAllowedRedirectUrl("https://github.com.evil.example.com/app.apk"))
        assertFalse(AppUpdateInstaller.isAllowedRedirectUrl("javascript:alert(1)"))
    }

    @Test
    fun isValidApkFile_requiresZipMagicBytesAndMinimumSize() {
        val dir = AppUpdateInstaller.updatesDir(context)
        val validApk = File(dir, "valid.apk")
        validApk.outputStream().use { out ->
            out.write(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
            out.write(ByteArray(120_000))
        }
        assertTrue(AppUpdateInstaller.isValidApkFile(validApk))

        val fakeHtml = File(dir, "fake.apk")
        fakeHtml.writeText("<html>error</html>".repeat(10_000))
        assertFalse(AppUpdateInstaller.isValidApkFile(fakeHtml))

        val tinyZip = File(dir, "tiny.apk")
        tinyZip.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00))
        assertFalse(AppUpdateInstaller.isValidApkFile(tinyZip))

        val missing = File(dir, "missing.apk")
        assertFalse(AppUpdateInstaller.isValidApkFile(missing))
    }

    @Test
    fun clearCachedUpdates_removesStaleApksAndProgressClampsSafely() {
        val dir = AppUpdateInstaller.updatesDir(context)
        val stale = File(dir, "old.apk")
        stale.writeText("stale")
        assertTrue(stale.exists())

        AppUpdateInstaller.clearCachedUpdates(context)
        assertFalse(stale.exists())

        assertNull(ApkDownloadState.Downloading(512L, -1L).progress)
        assertEquals(0.5f, ApkDownloadState.Downloading(500L, 1000L).progress!!, 0.001f)
        assertEquals(1.0f, ApkDownloadState.Downloading(1500L, 1000L).progress!!, 0.001f)
        assertEquals("512 KB", AppUpdateInstaller.formatBytes(512L * 1024L))
        assertEquals("2.5 MB", AppUpdateInstaller.formatBytes((2.5 * 1024 * 1024).toLong()))
    }
}
