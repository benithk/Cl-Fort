package com.example.ui.generator

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.crypto.StrengthLevel
import com.example.crypto.VaultCrypto
import com.example.ui.theme.CleFortTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

private enum class GeneratorMode(val label: String) {
    PASSWORD("Mot de passe"),
    PASSPHRASE("Phrase secrète"),
}

@Composable
fun GeneratorScreen(
    onCopyPassword: (String) -> Unit,
    onUseInNewEntry: (String) -> Unit,
) {
    var mode by remember { mutableStateOf(GeneratorMode.PASSWORD) }

    // Password options
    var length by remember { mutableFloatStateOf(20f) }
    var useUpper by remember { mutableStateOf(true) }
    var useLower by remember { mutableStateOf(true) }
    var useDigits by remember { mutableStateOf(true) }
    var useSymbols by remember { mutableStateOf(true) }
    var avoidAmbiguous by remember { mutableStateOf(true) }

    // Passphrase options
    var wordCount by remember { mutableFloatStateOf(4f) }
    var separator by remember { mutableStateOf("-") }
    var capitalizeWords by remember { mutableStateOf(true) }
    var appendDigit by remember { mutableStateOf(true) }

    var generatedValue by remember { mutableStateOf("") }

    fun regenerate() {
        generatedValue = when (mode) {
            GeneratorMode.PASSWORD -> VaultCrypto.generatePassword(
                length = length.roundToInt(),
                includeUppercase = useUpper,
                includeLowercase = useLower,
                includeDigits = useDigits,
                includeSymbols = useSymbols,
                avoidAmbiguous = avoidAmbiguous,
            )

            GeneratorMode.PASSPHRASE -> VaultCrypto.generatePassphrase(
                wordCount = wordCount.roundToInt(),
                separator = separator,
                capitalize = capitalizeWords,
                appendDigit = appendDigit,
            )
        }
    }

    LaunchedEffect(
        mode,
        length,
        useUpper,
        useLower,
        useDigits,
        useSymbols,
        avoidAmbiguous,
        wordCount,
        separator,
        capitalizeWords,
        appendDigit,
    ) {
        regenerate()
    }

    val strength = remember(generatedValue) { VaultCrypto.evaluateStrength(generatedValue) }
    val strengthColor = when (strength.level) {
        StrengthLevel.STRONG -> CleFortTheme.vaultColors.strong
        StrengthLevel.GOOD -> CleFortTheme.vaultColors.good
        StrengthLevel.FAIR -> CleFortTheme.vaultColors.fair
        StrengthLevel.WEAK -> CleFortTheme.vaultColors.weak
    }

    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val digitColor = MaterialTheme.colorScheme.primary
    val symbolColor = CleFortTheme.vaultColors.favorite

    val coloredText = remember(generatedValue, onSurfaceColor, digitColor, symbolColor) {
        buildAnnotatedString {
            generatedValue.forEach { ch ->
                val color = when {
                    ch.isDigit() -> digitColor
                    !ch.isLetter() && !ch.isWhitespace() -> symbolColor
                    else -> onSurfaceColor
                }
                pushStyle(SpanStyle(color = color))
                append(ch)
                pop()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text(
                text = "Générateur",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Aléatoire cryptographique (CSPRNG) local",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            GeneratorMode.entries.forEachIndexed { index, item ->
                SegmentedButton(
                    selected = mode == item,
                    onClick = { mode = item },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = GeneratorMode.entries.size,
                    ),
                ) {
                    Text(item.label, maxLines = 1)
                }
            }
        }

        // Output card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, strengthColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = coloredText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (generatedValue.length > 26) 16.sp else 20.sp,
                        lineHeight = 28.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("generated_password_text"),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Robustesse : ${strength.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = strengthColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "~${strength.entropyBits.roundToInt()} bits d'entropie",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { strength.score / 100f },
                        color = strengthColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { regenerate() },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("regenerate_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Régénérer", maxLines = 1)
                    }
                    Button(
                        onClick = { onCopyPassword(generatedValue) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_generated_button"),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copier", maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = { onUseInNewEntry(generatedValue) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_generated_to_vault_button"),
                ) {
                    Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Enregistrer dans le coffre")
                }
            }
        }

        // Options card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, CleFortTheme.vaultColors.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (mode == GeneratorMode.PASSWORD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Longueur",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "${length.roundToInt()} caractères",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Slider(
                        value = length,
                        onValueChange = { length = it },
                        valueRange = 8f..48f,
                        modifier = Modifier.testTag("password_length_slider"),
                    )

                    OptionSwitchRow(
                        label = "Majuscules (A-Z)",
                        checked = useUpper,
                        onCheckedChange = {
                            if (it || useLower || useDigits || useSymbols) useUpper = it
                        },
                    )
                    OptionSwitchRow(
                        label = "Minuscules (a-z)",
                        checked = useLower,
                        onCheckedChange = {
                            if (it || useUpper || useDigits || useSymbols) useLower = it
                        },
                    )
                    OptionSwitchRow(
                        label = "Chiffres (0-9)",
                        checked = useDigits,
                        onCheckedChange = {
                            if (it || useUpper || useLower || useSymbols) useDigits = it
                        },
                    )
                    OptionSwitchRow(
                        label = "Symboles (!@#\$%&*)",
                        checked = useSymbols,
                        onCheckedChange = {
                            if (it || useUpper || useLower || useDigits) useSymbols = it
                        },
                    )
                    OptionSwitchRow(
                        label = "Éviter ambigus (0, O, 1, l, I)",
                        checked = avoidAmbiguous,
                        onCheckedChange = { avoidAmbiguous = it },
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Nombre de mots",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "${wordCount.roundToInt()} mots",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Slider(
                        value = wordCount,
                        onValueChange = { wordCount = it },
                        valueRange = 3f..7f,
                        steps = 3,
                    )

                    Text(
                        text = "Séparateur",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("-" to "Tiret (-)", "_" to "Underscore (_)", "." to "Point (.)", " " to "Espace").forEach { (sep, label) ->
                            FilterChip(
                                selected = separator == sep,
                                onClick = { separator = sep },
                                label = { Text(label) },
                                shape = RoundedCornerShape(10.dp),
                            )
                        }
                    }

                    OptionSwitchRow(
                        label = "Majuscule sur chaque mot",
                        checked = capitalizeWords,
                        onCheckedChange = { capitalizeWords = it },
                    )
                    OptionSwitchRow(
                        label = "Inclure un nombre aléatoire",
                        checked = appendDigit,
                        onCheckedChange = { appendDigit = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
