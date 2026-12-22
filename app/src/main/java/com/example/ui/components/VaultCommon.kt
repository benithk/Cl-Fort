package com.example.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.VaultCategory
import com.example.ui.theme.CleFortTheme
import com.example.ui.theme.SpaceGroteskFontFamily

private val clipboardHandler = Handler(Looper.getMainLooper())
private var pendingClearRunnable: Runnable? = null

fun copySecretToClipboard(
    context: Context,
    label: String,
    text: String,
    isSensitive: Boolean,
    clearAfterSeconds: Int,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(label, text)
    if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)

    pendingClearRunnable?.let { clipboardHandler.removeCallbacks(it) }
    if (isSensitive && clearAfterSeconds > 0) {
        val runnable = Runnable {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    clipboard.clearPrimaryClip()
                } else {
                    clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            } catch (_: Exception) {
                // Ignore background clipboard restriction on newer Android versions
            }
        }
        pendingClearRunnable = runnable
        clipboardHandler.postDelayed(runnable, clearAfterSeconds * 1000L)
    }
}

@Composable
fun strengthColorForScore(score: Long): Color {
    val colors = CleFortTheme.vaultColors
    return when {
        score >= 80 -> colors.strong
        score >= 60 -> colors.good
        score >= 40 -> colors.fair
        else -> colors.weak
    }
}

fun strengthLabelForScore(score: Long): String = when {
    score >= 80 -> "Excellent"
    score >= 60 -> "Robuste"
    score >= 40 -> "Moyen"
    else -> "Faible"
}

@Composable
fun CategoryBadge(
    category: VaultCategory,
    title: String,
    size: Dp = 44.dp,
    useMonogram: Boolean = true,
) {
    val accent = category.accent
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val initial = title.trim().firstOrNull()?.uppercaseChar()
        if (useMonogram && initial != null && initial.isLetterOrDigit()) {
            Text(
                text = initial.toString(),
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
            )
        } else {
            Icon(
                imageVector = category.icon,
                contentDescription = category.labelFr,
                tint = accent,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

@Composable
fun StrengthPill(score: Long, showScore: Boolean = false) {
    val color = strengthColorForScore(score)
    val label = strengthLabelForScore(score)
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (showScore) "$label · $score%" else label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
