package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.CatBankColor
import com.example.ui.theme.CatEmailColor
import com.example.ui.theme.CatOtherColor
import com.example.ui.theme.CatShoppingColor
import com.example.ui.theme.CatSocialColor
import com.example.ui.theme.CatWorkColor
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class VaultCategory(
    val labelFr: String,
    val icon: ImageVector,
    val accent: Color,
) {
    BANK("Banque", Icons.Rounded.AccountBalance, CatBankColor),
    SOCIAL("Réseaux", Icons.Rounded.Public, CatSocialColor),
    WORK("Travail", Icons.Rounded.Work, CatWorkColor),
    EMAIL("E-mail", Icons.Rounded.AlternateEmail, CatEmailColor),
    SHOPPING("Achats", Icons.Rounded.ShoppingBag, CatShoppingColor),
    OTHER("Autres", Icons.Rounded.Key, CatOtherColor);

    companion object {
        fun fromRaw(raw: String): VaultCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

@Keep
@IgnoreExtraProperties
data class VaultConfig(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val saltBase64: String = "",
    val verifierCiphertext: String = "",
    val verifierIv: String = "",
    val iterations: Long = 120_000L,
    val version: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VaultEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val username: String = "",
    val websiteUrl: String? = null,
    val category: String = VaultCategory.OTHER.name,
    val encryptedPassword: String = "",
    val passwordIv: String = "",
    val encryptedNotes: String? = null,
    val notesIv: String? = null,
    val favorite: Boolean = false,
    val strengthScore: Long = 0L,
    val passwordHashTag: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val passwordUpdatedAt: Timestamp? = null,
) {
    val categoryEnum: VaultCategory
        get() = VaultCategory.fromRaw(category)

    val hasNotes: Boolean
        get() = !encryptedNotes.isNullOrBlank() && !notesIv.isNullOrBlank()
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
