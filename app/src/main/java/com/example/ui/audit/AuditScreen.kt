package com.example.ui.audit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.VaultEntry
import com.example.ui.components.CategoryBadge
import com.example.ui.components.StrengthPill
import com.example.ui.theme.CleFortTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.viewmodel.VaultAuditReport

@Composable
fun AuditScreen(
    report: VaultAuditReport,
    onEntryClick: (VaultEntry) -> Unit,
) {
    val scoreColor = when {
        report.securityScore >= 80 -> CleFortTheme.vaultColors.strong
        report.securityScore >= 60 -> CleFortTheme.vaultColors.good
        report.securityScore >= 40 -> CleFortTheme.vaultColors.fair
        else -> CleFortTheme.vaultColors.weak
    }
    val verdict = when {
        report.totalCount == 0 -> "Coffre vide"
        report.securityScore >= 85 -> "Sécurité exemplaire"
        report.securityScore >= 70 -> "Bonne protection"
        report.securityScore >= 45 -> "Améliorations conseillées"
        else -> "Risque élevé détecté"
    }
    val reusedCount = report.reusedGroups.sumOf { it.entries.size }
    val animatedSweep by animateFloatAsState(
        targetValue = (report.securityScore / 100f) * 260f,
        animationSpec = tween(durationMillis = 700),
        label = "auditGaugeSweep",
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            Column {
                Text(
                    text = "Audit de sécurité",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Analyse locale zéro-connaissance de votre coffre",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Circular Gauge Hero Card
        item(key = "gauge") {
            val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 16.dp.toPx()
                            drawArc(
                                color = trackColor,
                                startAngle = 140f,
                                sweepAngle = 260f,
                                useCenter = false,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                            )
                            drawArc(
                                color = scoreColor,
                                startAngle = 140f,
                                sweepAngle = animatedSweep,
                                useCenter = false,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${report.securityScore}",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.displayLarge,
                                color = scoreColor,
                            )
                            Text(
                                text = "sur 100",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Text(
                        text = verdict,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            report.totalCount == 0 -> "Ajoutez vos identifiants pour obtenir une évaluation complète."
                            reusedCount == 0 && report.weakEntries.isEmpty() -> "Tous vos mots de passe sont uniques et solides."
                            else -> "Corrigez les points signalés ci-dessous pour renforcer votre sécurité."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Metric Summary Grid
        item(key = "metrics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AuditStatTile(
                    label = "Forts",
                    count = report.strongEntries.size,
                    color = CleFortTheme.vaultColors.strong,
                    icon = Icons.Rounded.Shield,
                    modifier = Modifier.weight(1f),
                )
                AuditStatTile(
                    label = "Doublons",
                    count = reusedCount,
                    color = CleFortTheme.vaultColors.fair,
                    icon = Icons.Rounded.ContentCopy,
                    modifier = Modifier.weight(1f),
                )
                AuditStatTile(
                    label = "Faibles",
                    count = report.weakEntries.size,
                    color = CleFortTheme.vaultColors.weak,
                    icon = Icons.Rounded.Warning,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Weak passwords section
        if (report.weakEntries.isNotEmpty()) {
            item(key = "weak_header") {
                AuditSectionHeader(
                    title = "Mots de passe faibles (${report.weakEntries.size})",
                    subtitle = "Faciles à deviner — remplacez-les par une clé générée.",
                    tint = CleFortTheme.vaultColors.weak,
                    icon = Icons.Rounded.Warning,
                )
            }
            items(report.weakEntries, key = { "weak_${it.id}" }) { entry ->
                AuditEntryRow(entry = entry, badgeText = null, onClick = { onEntryClick(entry) })
            }
        }

        // Reused passwords section
        if (report.reusedGroups.isNotEmpty()) {
            item(key = "reused_header") {
                AuditSectionHeader(
                    title = "Mots de passe réutilisés (${report.reusedGroups.size} groupe(s))",
                    subtitle = "Un seul piratage compromettrait plusieurs comptes simultanément.",
                    tint = CleFortTheme.vaultColors.fair,
                    icon = Icons.Rounded.ContentCopy,
                )
            }
            report.reusedGroups.forEachIndexed { idx, group ->
                items(group.entries, key = { "reused_${idx}_${it.id}" }) { entry ->
                    AuditEntryRow(
                        entry = entry,
                        badgeText = "Doublon ×${group.entries.size}",
                        onClick = { onEntryClick(entry) },
                    )
                }
            }
        }

        // Old passwords section
        if (report.oldEntries.isNotEmpty()) {
            item(key = "old_header") {
                AuditSectionHeader(
                    title = "Anciens mots de passe (${report.oldEntries.size})",
                    subtitle = "Non modifiés depuis plus de 6 mois.",
                    tint = CleFortTheme.vaultColors.good,
                    icon = Icons.Rounded.History,
                )
            }
            items(report.oldEntries, key = { "old_${it.id}" }) { entry ->
                AuditEntryRow(entry = entry, badgeText = "> 180 j", onClick = { onEntryClick(entry) })
            }
        }

        // Healthy empty issues card
        if (report.totalCount > 0 && report.weakEntries.isEmpty() && report.reusedGroups.isEmpty() && report.oldEntries.isEmpty()) {
            item(key = "all_good") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "Aucune alerte de sécurité",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Chaque identifiant possède un mot de passe fort et unique.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditStatTile(
    label: String,
    count: Int,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, CleFortTheme.vaultColors.cardBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "$count",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AuditSectionHeader(
    title: String,
    subtitle: String,
    tint: Color,
    icon: ImageVector,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AuditEntryRow(
    entry: VaultEntry,
    badgeText: String?,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, CleFortTheme.vaultColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryBadge(category = entry.categoryEnum, title = entry.title, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.username.ifBlank { entry.categoryEnum.labelFr },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badgeText != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = CleFortTheme.vaultColors.fair.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = CleFortTheme.vaultColors.fair,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                StrengthPill(score = entry.strengthScore)
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Voir",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
