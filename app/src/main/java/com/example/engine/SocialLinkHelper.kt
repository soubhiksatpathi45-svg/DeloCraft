package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * Opens Email, Instagram, or any other social media profile directly in its native Android app
 * whenever installed, and seamlessly falls back to browser URLs or choosers on devices without
 * the native client (e.g. Chromebooks, Android TV, or clean profiles).
 */
object SocialLinkHelper {
    private const val TAG = "SocialLinkHelper"

    enum class SocialPlatform {
        EMAIL,
        INSTAGRAM,
        TWITTER_X,
        LINKEDIN,
        GITHUB,
        YOUTUBE,
        FACEBOOK,
        TELEGRAM,
        WHATSAPP,
        GENERIC_WEB
    }

    fun openEmail(
        context: Context,
        emailAddress: String,
        subject: String = "DeloCraft PDF Maker Feedback"
    ): Boolean {
        val cleanEmail = emailAddress.trim()
        if (cleanEmail.isEmpty()) return false

        val mailtoUri = Uri.parse(
            "mailto:${Uri.encode(cleanEmail)}?subject=${Uri.encode(subject)}"
        )

        // 1. Standard ACTION_SENDTO with mailto URI opens the default Email app directly
        val sendToIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, sendToIntent)) return true

        // 2. Direct Gmail package fallback (handles devices where mailto default isn't resolved)
        val gmailIntent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            setPackage("com.google.android.gm")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, gmailIntent)) return true

        // 3. Generic email chooser fallback
        val genericEmailIntent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        val chooser = Intent.createChooser(genericEmailIntent, "Send Email").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartActivity(context, chooser)
    }

    fun openInstagram(context: Context, handleOrUrl: String): Boolean {
        val username = extractUsername(handleOrUrl, listOf("instagram.com"))
        if (username.isEmpty()) return false

        // 1. Native Instagram app profile deep link (recommended _u/ route)
        val appProfileIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.instagram.com/_u/$username")
        ).apply {
            setPackage("com.instagram.android")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, appProfileIntent)) return true

        // 2. Native Instagram scheme with official package
        val schemeAppIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("instagram://user?username=$username")
        ).apply {
            setPackage("com.instagram.android")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, schemeAppIntent)) return true

        // 3. Instagram Lite package fallback
        val liteAppIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.instagram.com/_u/$username")
        ).apply {
            setPackage("com.instagram.lite")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, liteAppIntent)) return true

        // 4. Generic instagram:// URI (third-party clients / app resolver)
        val genericSchemeIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("instagram://user?username=$username")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, genericSchemeIntent)) return true

        // 5. Web browser fallback to exact profile URL
        return openInBrowser(context, "https://www.instagram.com/$username/")
    }

    fun openSocialLink(
        context: Context,
        value: String,
        platformHint: SocialPlatform? = null
    ): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        val platform = platformHint ?: detectPlatform(trimmed)

        return when (platform) {
            SocialPlatform.EMAIL -> openEmail(context, trimmed.removePrefix("mailto:"))
            SocialPlatform.INSTAGRAM -> openInstagram(context, trimmed)
            SocialPlatform.TWITTER_X -> {
                val user = extractUsername(trimmed, listOf("x.com", "twitter.com"))
                tryAppThenWeb(
                    context = context,
                    appUris = listOf("twitter://user?screen_name=$user"),
                    packages = listOf("com.twitter.android"),
                    webUrl = normalizeWebUrl(trimmed, "https://x.com/$user")
                )
            }
            SocialPlatform.LINKEDIN -> {
                val user = extractUsername(trimmed, listOf("linkedin.com/in", "linkedin.com"))
                tryAppThenWeb(
                    context = context,
                    appUris = listOf("linkedin://in/$user"),
                    packages = listOf("com.linkedin.android"),
                    webUrl = normalizeWebUrl(trimmed, "https://www.linkedin.com/in/$user/")
                )
            }
            SocialPlatform.GITHUB -> {
                val user = extractUsername(trimmed, listOf("github.com"))
                val web = normalizeWebUrl(trimmed, "https://github.com/$user")
                tryAppThenWeb(
                    context = context,
                    appUris = listOf(web),
                    packages = listOf("com.github.android"),
                    webUrl = web
                )
            }
            SocialPlatform.YOUTUBE -> {
                val web = normalizeWebUrl(trimmed, "https://www.youtube.com/$trimmed")
                tryAppThenWeb(
                    context = context,
                    appUris = listOf(web),
                    packages = listOf("com.google.android.youtube"),
                    webUrl = web
                )
            }
            SocialPlatform.FACEBOOK -> {
                val web = normalizeWebUrl(trimmed, "https://www.facebook.com/$trimmed")
                tryAppThenWeb(
                    context = context,
                    appUris = listOf("fb://facewebmodal/f?href=$web"),
                    packages = listOf("com.facebook.katana", "com.facebook.lite"),
                    webUrl = web
                )
            }
            SocialPlatform.TELEGRAM -> {
                val user = extractUsername(trimmed, listOf("t.me", "telegram.me"))
                tryAppThenWeb(
                    context = context,
                    appUris = listOf("tg://resolve?domain=$user"),
                    packages = listOf("org.telegram.messenger", "org.thunderdog.challegram"),
                    webUrl = normalizeWebUrl(trimmed, "https://t.me/$user")
                )
            }
            SocialPlatform.WHATSAPP -> {
                val clean = trimmed.removePrefix("https://").removePrefix("http://")
                val web = if (clean.contains("wa.me") || clean.contains("whatsapp.com")) {
                    "https://$clean"
                } else {
                    "https://wa.me/${clean.filter { it.isDigit() }}"
                }
                tryAppThenWeb(
                    context = context,
                    appUris = listOf(web),
                    packages = listOf("com.whatsapp", "com.whatsapp.w4b"),
                    webUrl = web
                )
            }
            SocialPlatform.GENERIC_WEB -> openInBrowser(
                context,
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
            )
        }
    }

    private fun tryAppThenWeb(
        context: Context,
        appUris: List<String>,
        packages: List<String>,
        webUrl: String
    ): Boolean {
        for (pkg in packages) {
            for (uriStr in appUris) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (tryStartActivity(context, intent)) return true
            }
        }
        for (uriStr in appUris) {
            if (!uriStr.startsWith("http")) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (tryStartActivity(context, intent)) return true
            }
        }
        return openInBrowser(context, webUrl)
    }

    private fun openInBrowser(context: Context, url: String): Boolean {
        val uri = Uri.parse(url)
        val browsableIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (tryStartActivity(context, browsableIntent)) return true

        val plainViewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return tryStartActivity(context, plainViewIntent)
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (t: Throwable) {
            Log.d(TAG, "Unable to handle intent ${intent.action} (${intent.data}): ${t.message}")
            false
        }
    }

    internal fun detectPlatform(value: String): SocialPlatform {
        val lower = value.lowercase()
        return when {
            lower.startsWith("mailto:") || (value.contains("@") && !value.startsWith("@") && value.contains(".") && !value.contains("/")) -> SocialPlatform.EMAIL
            lower.contains("instagram.com") -> SocialPlatform.INSTAGRAM
            lower.contains("x.com") || lower.contains("twitter.com") -> SocialPlatform.TWITTER_X
            lower.contains("linkedin.com") -> SocialPlatform.LINKEDIN
            lower.contains("github.com") -> SocialPlatform.GITHUB
            lower.contains("youtube.com") || lower.contains("youtu.be") -> SocialPlatform.YOUTUBE
            lower.contains("facebook.com") || lower.contains("fb.com") -> SocialPlatform.FACEBOOK
            lower.contains("t.me/") || lower.contains("telegram.me") -> SocialPlatform.TELEGRAM
            lower.contains("wa.me") || lower.contains("whatsapp.com") -> SocialPlatform.WHATSAPP
            else -> SocialPlatform.GENERIC_WEB
        }
    }

    internal fun extractUsername(raw: String, hostMarkers: List<String>): String {
        val trimmed = raw.trim()
        if (!trimmed.contains("/") && !trimmed.contains(".")) {
            return trimmed.removePrefix("@")
        }
        val cleanPath = runCatching {
            val uri = Uri.parse(
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
            )
            uri.pathSegments.filter { it.isNotBlank() && it != "_u" }
        }.getOrNull()

        if (!cleanPath.isNullOrEmpty()) {
            return cleanPath.first().removePrefix("@")
        }
        var stripped = trimmed
        for (marker in hostMarkers) {
            val idx = stripped.lowercase().indexOf(marker)
            if (idx >= 0) {
                stripped = stripped.substring(idx + marker.length)
                break
            }
        }
        return stripped.trim('/').substringBefore('/').substringBefore('?').removePrefix("@")
    }

    private fun normalizeWebUrl(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else fallback
    }
}
