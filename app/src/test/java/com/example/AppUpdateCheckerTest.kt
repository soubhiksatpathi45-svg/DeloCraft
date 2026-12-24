package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.AppUpdateChecker
import com.example.engine.UpdateCheckResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateCheckerTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("delocraft_updates", Context.MODE_PRIVATE).edit().clear().commit()
        AppUpdateChecker.resetSessionAutoCheckForTests()
    }

    @Test
    fun compareSemanticVersions_handlesMajorMinorPatchAndPrefixes() {
        assertTrue(AppUpdateChecker.compareSemanticVersions("v2.1.8", "2.1.7")!! > 0)
        assertTrue(AppUpdateChecker.compareSemanticVersions("2.10.0", "2.9.9")!! > 0)
        assertTrue(AppUpdateChecker.compareSemanticVersions("v3.0.0", "2.1.7")!! > 0)
        assertEquals(0, AppUpdateChecker.compareSemanticVersions("v2.1.7", "2.1.7"))
        assertTrue(AppUpdateChecker.compareSemanticVersions("2.1.6", "2.1.7")!! < 0)
        assertNull(AppUpdateChecker.compareSemanticVersions("debug-apk-build-12-1", "2.1.7"))
    }

    @Test
    fun parseActionBuildNumber_extractsRunNumber() {
        assertEquals(12, AppUpdateChecker.parseActionBuildNumber("debug-apk-build-12-1"))
        assertEquals(105, AppUpdateChecker.parseActionBuildNumber("debug-apk-build-105-3"))
        assertNull(AppUpdateChecker.parseActionBuildNumber("v2.1.8"))
    }

    @Test
    fun parseReleaseJson_selectsTrustedApkAssetAndBlocksUntrustedUrls() {
        val validJson = """
            {
              "tag_name": "debug-apk-build-14-1",
              "name": "Debug APK Build #14",
              "body": "Smoother bouncy animations",
              "html_url": "https://github.com/soubhiksatpathi45-svg/DeloCraft/releases/tag/debug-apk-build-14-1",
              "published_at": "2026-12-24T12:00:00Z",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/soubhiksatpathi45-svg/DeloCraft/releases/download/debug-apk-build-14-1/app-debug.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateChecker.parseReleaseJson(validJson)
        assertNotNull(parsed)
        assertEquals("debug-apk-build-14-1", parsed!!.tagName)
        assertEquals(14, parsed.actionBuildNumber)
        assertEquals("2026-12-24", parsed.publishedAt)
        assertTrue(AppUpdateChecker.isAllowedGitHubUrl(parsed.apkDownloadUrl))

        val untrustedJson = """
            {
              "tag_name": "v2.2.0",
              "name": "Evil Release",
              "html_url": "https://evil.example.com/fake",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://evil.example.com/malware.apk"
                }
              ]
            }
        """.trimIndent()
        val safeParsed = AppUpdateChecker.parseReleaseJson(untrustedJson)
        assertNotNull(safeParsed)
        assertTrue(AppUpdateChecker.isAllowedGitHubUrl(safeParsed!!.releaseUrl))
        assertTrue(AppUpdateChecker.isAllowedGitHubUrl(safeParsed.apkDownloadUrl))
        assertFalse(safeParsed.apkDownloadUrl.contains("evil.example.com"))
    }

    @Test
    fun evaluateRelease_handlesSemverAndBuildTrackingAndDismissal() {
        val semverNewer = AppUpdateChecker.parseReleaseJson(
            """{"tag_name":"v2.2.0","name":"v2.2.0","body":"Big update"}"""
        )!!
        assertTrue(AppUpdateChecker.evaluateRelease(semverNewer, "2.1.7", 0) is UpdateCheckResult.UpdateAvailable)

        val build5 = AppUpdateChecker.parseReleaseJson(
            """{"tag_name":"debug-apk-build-5-1","name":"Debug APK Build #5"}"""
        )!!
        assertTrue(AppUpdateChecker.evaluateRelease(build5, "2.1.7", 0) is UpdateCheckResult.LatestBuildPrompt)
        assertTrue(AppUpdateChecker.evaluateRelease(build5, "2.1.7", 4) is UpdateCheckResult.UpdateAvailable)
        assertTrue(AppUpdateChecker.evaluateRelease(build5, "2.1.7", 5) is UpdateCheckResult.UpToDate)

        AppUpdateChecker.acknowledgeBuild(context, 5)
        assertEquals(5, AppUpdateChecker.getAcknowledgedBuildNumber(context))

        AppUpdateChecker.dismissTag(context, "v2.2.0")
        assertEquals("v2.2.0", AppUpdateChecker.getDismissedTag(context))

        assertTrue(AppUpdateChecker.shouldRunAutoCheckThisSession())
        assertFalse(AppUpdateChecker.shouldRunAutoCheckThisSession())
    }

    @Test
    fun evaluateRelease_comparesInstallTimeAgainstPublishTimestamp() {
        val publishedMs = AppUpdateChecker.parseIso8601UtcMillis("2026-12-24T12:00:00Z")
        assertNotNull(publishedMs)

        val build14 = AppUpdateChecker.parseReleaseJson(
            """
            {
              "tag_name": "debug-apk-build-14-1",
              "name": "Debug APK Build #14",
              "published_at": "2026-12-24T12:00:00Z"
            }
            """.trimIndent()
        )!!
        assertEquals(publishedMs, build14.publishedAtMillis)

        // Fresh install of the latest build (installed 5 minutes after release was published) -> UpToDate
        assertTrue(
            AppUpdateChecker.evaluateRelease(
                release = build14,
                currentVersionName = "3.2.1",
                acknowledgedBuildNumber = 0,
                installedUpdateTimeMs = publishedMs!! + 300_000L
            ) is UpdateCheckResult.UpToDate
        )

        // Release published 5 minutes after this APK was installed -> UpdateAvailable
        assertTrue(
            AppUpdateChecker.evaluateRelease(
                release = build14,
                currentVersionName = "3.2.1",
                acknowledgedBuildNumber = 0,
                installedUpdateTimeMs = publishedMs - 300_000L
            ) is UpdateCheckResult.UpdateAvailable
        )

        // Equal or older semantic version always reports UpToDate regardless of timestamps
        val sameSemver = AppUpdateChecker.parseReleaseJson(
            """{"tag_name":"v3.2.1","name":"v3.2.1","published_at":"2026-12-25T12:00:00Z"}"""
        )!!
        assertTrue(
            AppUpdateChecker.evaluateRelease(
                release = sameSemver,
                currentVersionName = "3.2.1",
                acknowledgedBuildNumber = 0,
                installedUpdateTimeMs = publishedMs - 300_000L
            ) is UpdateCheckResult.UpToDate
        )
    }
}
