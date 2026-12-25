package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.LiquidGlassCard

private data class OpenSourceLibrary(
    val name: String,
    val description: String,
    val license: String
)

private val bundledOpenSourceLibraries = listOf(
    OpenSourceLibrary("Jetpack Compose & Material 3", "Modern declarative UI & adaptive layouts", "Apache 2.0"),
    OpenSourceLibrary("AndroidX Room & DataStore", "Local PDF metadata & user preferences", "Apache 2.0"),
    OpenSourceLibrary("CameraX", "On-device document & ID card scanning", "Apache 2.0"),
    OpenSourceLibrary("PDFBox-Android", "Local PDF parsing, merging, and encryption", "Apache 2.0"),
    OpenSourceLibrary("Coil", "Fast thumbnail & image loading", "Apache 2.0"),
    OpenSourceLibrary("Kotlinx Coroutines & Serialization", "Async tasks & type-safe navigation", "Apache 2.0")
)

@Composable
fun PrivacyPolicyTabContent(
    isWatch: Boolean,
    onOpenUrl: (label: String, url: String) -> Unit,
    onCopyUrl: (label: String, url: String) -> Unit
) {
    val repoUrl = stringResource(id = R.string.open_source_repo_url)
    val issuesUrl = stringResource(id = R.string.open_source_issues_url)
    val releasesUrl = stringResource(id = R.string.open_source_releases_url)
    val devGithubUrl = stringResource(id = R.string.developer_github_url)
    val cardPad = if (isWatch) 12.dp else 16.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isWatch) 12.dp else 16.dp)
    ) {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(cardPad),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(if (isWatch) 18.dp else 22.dp)
                    )
                    Text(
                        text = stringResource(id = R.string.privacy_policy_title),
                        style = if (isWatch) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(id = R.string.privacy_policy_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(cardPad),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(id = R.string.privacy_data_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(id = R.string.privacy_data_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = stringResource(id = R.string.privacy_permissions_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                PermissionRow(
                    icon = Icons.Filled.CameraAlt,
                    text = stringResource(id = R.string.privacy_perm_camera),
                    isWatch = isWatch
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                PermissionRow(
                    icon = Icons.Filled.Folder,
                    text = stringResource(id = R.string.privacy_perm_storage),
                    isWatch = isWatch
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                PermissionRow(
                    icon = Icons.Filled.Public,
                    text = stringResource(id = R.string.privacy_perm_internet),
                    isWatch = isWatch
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                PermissionRow(
                    icon = Icons.Filled.InstallMobile,
                    text = stringResource(id = R.string.privacy_perm_install),
                    isWatch = isWatch
                )
            }
        }

        Text(
            text = stringResource(id = R.string.privacy_links_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LinkActionRow(
                    icon = Icons.Filled.Code,
                    label = stringResource(id = R.string.privacy_link_repo),
                    subtitle = repoUrl,
                    isWatch = isWatch,
                    tag = "privacy_link_repo",
                    onOpen = { onOpenUrl("Source Repository", repoUrl) },
                    onCopy = { onCopyUrl("Source Repository", repoUrl) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                LinkActionRow(
                    icon = Icons.Filled.SystemUpdate,
                    label = stringResource(id = R.string.privacy_link_releases),
                    subtitle = releasesUrl,
                    isWatch = isWatch,
                    tag = "privacy_link_releases",
                    onOpen = { onOpenUrl("Releases", releasesUrl) },
                    onCopy = { onCopyUrl("Releases", releasesUrl) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                LinkActionRow(
                    icon = Icons.Filled.BugReport,
                    label = stringResource(id = R.string.privacy_link_issues),
                    subtitle = issuesUrl,
                    isWatch = isWatch,
                    tag = "privacy_link_issues",
                    onOpen = { onOpenUrl("Issues", issuesUrl) },
                    onCopy = { onCopyUrl("Issues", issuesUrl) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                LinkActionRow(
                    icon = Icons.Filled.Person,
                    label = stringResource(id = R.string.privacy_link_developer),
                    subtitle = devGithubUrl,
                    isWatch = isWatch,
                    tag = "privacy_link_developer",
                    onOpen = { onOpenUrl("Developer GitHub", devGithubUrl) },
                    onCopy = { onCopyUrl("Developer GitHub", devGithubUrl) }
                )
            }
        }
    }
}

@Composable
fun OpenSourceTabContent(
    isWatch: Boolean,
    onOpenUrl: (label: String, url: String) -> Unit,
    onCopyUrl: (label: String, url: String) -> Unit
) {
    val repoDisplay = stringResource(id = R.string.open_source_repo_display)
    val repoUrl = stringResource(id = R.string.open_source_repo_url)
    val issuesUrl = stringResource(id = R.string.open_source_issues_url)
    val releasesUrl = stringResource(id = R.string.open_source_releases_url)
    val cardPad = if (isWatch) 12.dp else 16.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isWatch) 12.dp else 16.dp)
    ) {
        LiquidGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_open_source_card"),
            onClick = { onOpenUrl(repoDisplay, repoUrl) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = cardPad, end = if (isWatch) 4.dp else 6.dp, top = cardPad, bottom = cardPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (isWatch) 18.dp else 22.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = repoDisplay,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(id = R.string.open_source_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!isWatch) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open source repository on GitHub",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = { onCopyUrl(repoDisplay, repoUrl) },
                    modifier = Modifier.testTag("settings_copy_repo_url")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy repository URL",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = stringResource(id = R.string.open_source_links_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LinkActionRow(
                    icon = Icons.Filled.Code,
                    label = stringResource(id = R.string.open_source_link_browse),
                    subtitle = repoUrl,
                    isWatch = isWatch,
                    tag = "open_source_link_browse",
                    onOpen = { onOpenUrl(repoDisplay, repoUrl) },
                    onCopy = { onCopyUrl(repoDisplay, repoUrl) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                LinkActionRow(
                    icon = Icons.Filled.BugReport,
                    label = stringResource(id = R.string.open_source_link_issues),
                    subtitle = issuesUrl,
                    isWatch = isWatch,
                    tag = "open_source_link_issues",
                    onOpen = { onOpenUrl("Issues", issuesUrl) },
                    onCopy = { onCopyUrl("Issues", issuesUrl) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                LinkActionRow(
                    icon = Icons.Filled.SystemUpdate,
                    label = stringResource(id = R.string.open_source_link_releases),
                    subtitle = releasesUrl,
                    isWatch = isWatch,
                    tag = "open_source_link_releases",
                    onOpen = { onOpenUrl("Releases", releasesUrl) },
                    onCopy = { onCopyUrl("Releases", releasesUrl) }
                )
            }
        }

        Text(
            text = stringResource(id = R.string.open_source_libraries_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                bundledOpenSourceLibraries.forEachIndexed { idx, lib ->
                    if (idx > 0) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = cardPad))
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = cardPad, vertical = if (isWatch) 10.dp else 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lib.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = lib.license,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (!isWatch) {
                            Text(
                                text = lib.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    text: String,
    isWatch: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isWatch) 12.dp else 16.dp, vertical = if (isWatch) 10.dp else 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LinkActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    isWatch: Boolean,
    tag: String,
    onOpen: () -> Unit,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusable()
            .clickable(onClick = onOpen)
            .padding(
                start = if (isWatch) 12.dp else 16.dp,
                end = 4.dp,
                top = if (isWatch) 8.dp else 10.dp,
                bottom = if (isWatch) 8.dp else 10.dp
            )
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!isWatch) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!isWatch) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "Open $label",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = "Copy $label link",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
