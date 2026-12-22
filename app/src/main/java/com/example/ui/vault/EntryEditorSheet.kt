package com.example.ui.vault

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.crypto.StrengthLevel
import com.example.crypto.VaultCrypto
import com.example.data.model.VaultCategory
import com.example.data.model.VaultEntry
import com.example.ui.theme.CleFortTheme
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorSheet(
    editingEntry: VaultEntry?,
    initialPassword: String,
    initialNotes: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        username: String,
        password: String,
        websiteUrl: String,
        category: VaultCategory,
        notes: String,
        favorite: Boolean,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(editingEntry) { mutableStateOf(editingEntry?.title.orEmpty()) }
    var username by remember(editingEntry) { mutableStateOf(editingEntry?.username.orEmpty()) }
    var password by remember(editingEntry, initialPassword) { mutableStateOf(initialPassword) }
    var websiteUrl by remember(editingEntry) { mutableStateOf(editingEntry?.websiteUrl.orEmpty()) }
    var category by remember(editingEntry) { mutableStateOf(editingEntry?.categoryEnum ?: VaultCategory.OTHER) }
    var notes by remember(editingEntry, initialNotes) { mutableStateOf(initialNotes) }
    var favorite by remember(editingEntry) { mutableStateOf(editingEntry?.favorite ?: false) }
    var showPassword by remember { mutableStateOf(editingEntry == null && initialPassword.isNotEmpty()) }

    val strength = remember(password) { VaultCrypto.evaluateStrength(password) }
    val strengthColor = when (strength.level) {
        StrengthLevel.STRONG -> CleFortTheme.vaultColors.strong
        StrengthLevel.GOOD -> CleFortTheme.vaultColors.good
        StrengthLevel.FAIR -> CleFortTheme.vaultColors.fair
        StrengthLevel.WEAK -> CleFortTheme.vaultColors.weak
    }

    val canSave = title.trim().isNotEmpty() && password.isNotEmpty() && !isBusy

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (editingEntry == null) "Nouvel identifiant" else "Modifier l'identifiant",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = { favorite = !favorite }) {
                    Icon(
                        imageVector = if (favorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "Favori",
                        tint = if (favorite) CleFortTheme.vaultColors.favorite else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 100) title = it },
                label = { Text("Nom du service *") },
                placeholder = { Text("Ex. GitHub, Boursorama, Gmail…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_title_input"),
            )

            OutlinedTextField(
                value = username,
                onValueChange = { if (it.length <= 200) username = it },
                label = { Text("E-mail ou nom d'utilisateur") },
                placeholder = { Text("nom@domaine.fr") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_username_input"),
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Mot de passe *") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                password = VaultCrypto.generatePassword(
                                    length = 18,
                                    includeUppercase = true,
                                    includeLowercase = true,
                                    includeDigits = true,
                                    includeSymbols = true,
                                    avoidAmbiguous = true,
                                )
                                showPassword = true
                            },
                            modifier = Modifier.testTag("entry_generate_password_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = "Générer un mot de passe fort",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Masquer" else "Afficher",
                            )
                        }
                    }
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = if (showPassword) JetBrainsMonoFontFamily else FontFamily.Default
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_password_input"),
            )

            if (password.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Force : ${strength.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = strengthColor,
                        )
                        Text(
                            text = "${strength.score}/100",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = strengthColor,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { strength.score / 100f },
                        color = strengthColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                }
            }

            OutlinedTextField(
                value = websiteUrl,
                onValueChange = { if (it.length <= 500) websiteUrl = it },
                label = { Text("Site web (optionnel)") },
                placeholder = { Text("https://exemple.fr") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_url_input"),
            )

            Text(
                text = "Catégorie",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VaultCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.labelFr) },
                        leadingIcon = {
                            Icon(
                                imageVector = cat.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (category == cat) MaterialTheme.colorScheme.onPrimaryContainer else cat.accent,
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { if (it.length <= 2000) notes = it },
                label = { Text("Notes chiffrées (optionnel)") },
                placeholder = { Text("Codes de récupération, PIN, réponses secrètes…") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("entry_notes_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Épingler en favori",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(
                    checked = favorite,
                    onCheckedChange = { favorite = it },
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text("Annuler")
                }
                Button(
                    onClick = {
                        onSave(title, username, password, websiteUrl, category, notes, favorite)
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(50.dp)
                        .testTag("entry_save_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (editingEntry == null) "Chiffrer & enregistrer" else "Mettre à jour")
                }
            }
        }
    }
}
