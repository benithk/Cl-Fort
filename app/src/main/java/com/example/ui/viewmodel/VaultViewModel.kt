package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.VaultCrypto
import com.example.data.model.UiState
import com.example.data.model.VaultCategory
import com.example.data.model.VaultConfig
import com.example.data.model.VaultEntry
import com.example.data.repository.EntryReencryptionUpdate
import com.example.data.repository.VaultRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKey

data class ReusedGroup(
    val tag: String,
    val entries: List<VaultEntry>,
)

data class VaultAuditReport(
    val totalCount: Int = 0,
    val securityScore: Int = 100,
    val strongEntries: List<VaultEntry> = emptyList(),
    val fairEntries: List<VaultEntry> = emptyList(),
    val weakEntries: List<VaultEntry> = emptyList(),
    val reusedGroups: List<ReusedGroup> = emptyList(),
    val oldEntries: List<VaultEntry> = emptyList(),
)

data class LockActionState(
    val isProcessing: Boolean = false,
    val errorMessage: String? = null,
)

class VaultViewModel(
    private val repository: VaultRepository,
    val currentUserId: String,
    val currentUserEmail: String?,
) : ViewModel() {

    val vaultConfigState: StateFlow<UiState<VaultConfig?>> = repository.observeVaultConfig(currentUserId)
        .map<VaultConfig?, UiState<VaultConfig?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing vault config", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Impossible de charger le coffre."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val entriesState: StateFlow<UiState<List<VaultEntry>>> = repository.observeEntries(currentUserId)
        .map<List<VaultEntry>, UiState<List<VaultEntry>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing entries", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Impossible de lire les identifiants."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    private val _masterKey = MutableStateFlow<SecretKey?>(null)
    val isUnlocked: StateFlow<Boolean> = _masterKey
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _lockActionState = MutableStateFlow(LockActionState())
    val lockActionState: StateFlow<LockActionState> = _lockActionState.asStateFlow()

    private val _mutationBusy = MutableStateFlow(false)
    val mutationBusy: StateFlow<Boolean> = _mutationBusy.asStateFlow()

    private val _pendingGeneratedPassword = MutableStateFlow<String?>(null)
    val pendingGeneratedPassword: StateFlow<String?> = _pendingGeneratedPassword.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var lastPausedAtMillis: Long? = null

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun clearLockError() {
        _lockActionState.value = _lockActionState.value.copy(errorMessage = null)
    }

    fun sendGeneratedPasswordToNewEntry(password: String) {
        _pendingGeneratedPassword.value = password
    }

    fun consumePendingGeneratedPassword(): String? {
        val value = _pendingGeneratedPassword.value
        _pendingGeneratedPassword.value = null
        return value
    }

    fun onAppPaused() {
        if (_masterKey.value != null) {
            lastPausedAtMillis = System.currentTimeMillis()
        }
    }

    fun onAppResumed(autoLockMinutes: Int) {
        val pausedAt = lastPausedAtMillis ?: return
        lastPausedAtMillis = null
        if (autoLockMinutes <= 0) return
        val elapsedMs = System.currentTimeMillis() - pausedAt
        if (elapsedMs >= TimeUnit.MINUTES.toMillis(autoLockMinutes.toLong())) {
            lockVault()
        }
    }

    fun lockVault() {
        _masterKey.value = null
        lastPausedAtMillis = null
        _lockActionState.value = LockActionState()
    }

    fun setupMasterPassword(password: String, confirmPassword: String) {
        if (password.length < 8) {
            _lockActionState.value = LockActionState(
                errorMessage = "Le mot de passe maître doit contenir au moins 8 caractères."
            )
            return
        }
        if (password != confirmPassword) {
            _lockActionState.value = LockActionState(
                errorMessage = "Les deux mots de passe ne correspondent pas."
            )
            return
        }
        _lockActionState.value = LockActionState(isProcessing = true)
        viewModelScope.launch {
            try {
                val (salt, key, verifier) = withContext(Dispatchers.Default) {
                    val generatedSalt = VaultCrypto.generateSaltBase64()
                    val derivedKey = VaultCrypto.deriveKey(
                        password.toCharArray(),
                        generatedSalt,
                        VaultCrypto.DEFAULT_ITERATIONS,
                    )
                    val verifierPayload = VaultCrypto.createVerifier(derivedKey)
                    Triple(generatedSalt, derivedKey, verifierPayload)
                }
                val result = repository.createVaultConfig(
                    userId = currentUserId,
                    saltBase64 = salt,
                    verifierPayload = verifier,
                    iterations = VaultCrypto.DEFAULT_ITERATIONS,
                )
                result.fold(
                    onSuccess = {
                        _masterKey.value = key
                        _lockActionState.value = LockActionState()
                        _snackbarMessage.value = "Coffre-fort créé et chiffré en AES-256."
                    },
                    onFailure = { err ->
                        _lockActionState.value = LockActionState(
                            errorMessage = err.localizedMessage ?: "Échec de l'initialisation du coffre."
                        )
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _lockActionState.value = LockActionState(
                    errorMessage = e.localizedMessage ?: "Erreur cryptographique."
                )
            }
        }
    }

    fun unlockVault(password: String, config: VaultConfig) {
        if (password.isEmpty()) {
            _lockActionState.value = LockActionState(
                errorMessage = "Veuillez saisir votre mot de passe maître."
            )
            return
        }
        _lockActionState.value = LockActionState(isProcessing = true)
        viewModelScope.launch {
            try {
                val verifiedKey = withContext(Dispatchers.Default) {
                    val derived = VaultCrypto.deriveKey(
                        password.toCharArray(),
                        config.saltBase64,
                        config.iterations.toInt().coerceIn(10_000, 1_000_000),
                    )
                    val ok = VaultCrypto.verifyKey(
                        config.verifierCiphertext,
                        config.verifierIv,
                        derived,
                    )
                    if (ok) derived else null
                }
                if (verifiedKey != null) {
                    _masterKey.value = verifiedKey
                    _lockActionState.value = LockActionState()
                } else {
                    _lockActionState.value = LockActionState(
                        errorMessage = "Mot de passe maître incorrect. Réessayez."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _lockActionState.value = LockActionState(
                    errorMessage = e.localizedMessage ?: "Impossible de déverrouiller le coffre."
                )
            }
        }
    }

    fun changeMasterPassword(
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String,
        onResult: (Boolean, String) -> Unit,
    ) {
        val config = (vaultConfigState.value as? UiState.Success)?.data
        val activeKey = _masterKey.value
        val entries = (entriesState.value as? UiState.Success)?.data.orEmpty()
        if (config == null || activeKey == null) {
            onResult(false, "Coffre verrouillé ou introuvable.")
            return
        }
        if (newPassword.length < 8) {
            onResult(false, "Le nouveau mot de passe doit contenir au moins 8 caractères.")
            return
        }
        if (newPassword != confirmNewPassword) {
            onResult(false, "La confirmation ne correspond pas.")
            return
        }
        _mutationBusy.value = true
        viewModelScope.launch {
            try {
                val rotationData = withContext(Dispatchers.Default) {
                    val oldCheck = VaultCrypto.deriveKey(
                        currentPassword.toCharArray(),
                        config.saltBase64,
                        config.iterations.toInt().coerceIn(10_000, 1_000_000),
                    )
                    if (!VaultCrypto.verifyKey(config.verifierCiphertext, config.verifierIv, oldCheck)) {
                        return@withContext null
                    }
                    val newSalt = VaultCrypto.generateSaltBase64()
                    val newKey = VaultCrypto.deriveKey(
                        newPassword.toCharArray(),
                        newSalt,
                        VaultCrypto.DEFAULT_ITERATIONS,
                    )
                    val newVerifier = VaultCrypto.createVerifier(newKey)
                    val updates = entries.map { entry ->
                        val plainPassword = VaultCrypto.decrypt(entry.encryptedPassword, entry.passwordIv, activeKey)
                        val newPassPayload = VaultCrypto.encrypt(plainPassword, newKey)
                        val newNotesPayload = if (entry.hasNotes) {
                            val plainNotes = VaultCrypto.decrypt(
                                entry.encryptedNotes.orEmpty(),
                                entry.notesIv.orEmpty(),
                                activeKey,
                            )
                            VaultCrypto.encrypt(plainNotes, newKey)
                        } else {
                            null
                        }
                        val newTag = VaultCrypto.computePasswordTag(plainPassword, newKey)
                        EntryReencryptionUpdate(
                            entryId = entry.id,
                            passwordPayload = newPassPayload,
                            notesPayload = newNotesPayload,
                            passwordHashTag = newTag,
                        )
                    }
                    RotationBundle(newSalt, newKey, newVerifier, updates)
                }

                if (rotationData == null) {
                    _mutationBusy.value = false
                    onResult(false, "Mot de passe maître actuel incorrect.")
                    return@launch
                }

                val res = repository.rotateMasterPassword(
                    userId = currentUserId,
                    newSaltBase64 = rotationData.newSalt,
                    newVerifierPayload = rotationData.newVerifier,
                    newIterations = VaultCrypto.DEFAULT_ITERATIONS,
                    entryUpdates = rotationData.updates,
                )
                _mutationBusy.value = false
                res.fold(
                    onSuccess = {
                        _masterKey.value = rotationData.newKey
                        onResult(true, "Mot de passe maître mis à jour (${rotationData.updates.size} entrées rechiffrées).")
                    },
                    onFailure = { err ->
                        onResult(false, err.localizedMessage ?: "Échec de la mise à jour.")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mutationBusy.value = false
                onResult(false, e.localizedMessage ?: "Erreur lors du rechiffrement.")
            }
        }
    }

    private data class RotationBundle(
        val newSalt: String,
        val newKey: SecretKey,
        val newVerifier: com.example.crypto.EncryptedPayload,
        val updates: List<EntryReencryptionUpdate>,
    )

    fun decryptPassword(entry: VaultEntry): String? {
        val key = _masterKey.value ?: return null
        return try {
            VaultCrypto.decrypt(entry.encryptedPassword, entry.passwordIv, key)
        } catch (_: Exception) {
            null
        }
    }

    fun decryptNotes(entry: VaultEntry): String {
        val key = _masterKey.value ?: return ""
        if (!entry.hasNotes) return ""
        return try {
            VaultCrypto.decrypt(entry.encryptedNotes.orEmpty(), entry.notesIv.orEmpty(), key)
        } catch (_: Exception) {
            ""
        }
    }

    fun addEntry(
        title: String,
        username: String,
        password: String,
        websiteUrl: String,
        category: VaultCategory,
        notes: String,
        favorite: Boolean,
        onDone: (Boolean) -> Unit,
    ) {
        val key = _masterKey.value
        if (key == null) {
            _snackbarMessage.value = "Coffre verrouillé."
            onDone(false)
            return
        }
        if (title.isBlank() || password.isBlank()) {
            _snackbarMessage.value = "Le nom du service et le mot de passe sont obligatoires."
            onDone(false)
            return
        }
        _mutationBusy.value = true
        viewModelScope.launch {
            try {
                val (passPayload, notesPayload, score, tag) = withContext(Dispatchers.Default) {
                    val encPass = VaultCrypto.encrypt(password, key)
                    val encNotes = notes.trim().takeIf { it.isNotEmpty() }?.let { VaultCrypto.encrypt(it, key) }
                    val strength = VaultCrypto.evaluateStrength(password).score
                    val hashTag = VaultCrypto.computePasswordTag(password, key)
                    Quad(encPass, encNotes, strength, hashTag)
                }
                val result = repository.addEntry(
                    userId = currentUserId,
                    title = title,
                    username = username,
                    websiteUrl = websiteUrl,
                    category = category,
                    passwordPayload = passPayload,
                    notesPayload = notesPayload,
                    favorite = favorite,
                    strengthScore = score,
                    passwordHashTag = tag,
                )
                _mutationBusy.value = false
                result.fold(
                    onSuccess = {
                        _snackbarMessage.value = "Identifiant chiffré et enregistré."
                        onDone(true)
                    },
                    onFailure = { err ->
                        _snackbarMessage.value = err.localizedMessage ?: "Échec de l'enregistrement."
                        onDone(false)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mutationBusy.value = false
                _snackbarMessage.value = e.localizedMessage ?: "Erreur lors du chiffrement."
                onDone(false)
            }
        }
    }

    fun updateEntry(
        existing: VaultEntry,
        title: String,
        username: String,
        password: String,
        websiteUrl: String,
        category: VaultCategory,
        notes: String,
        favorite: Boolean,
        onDone: (Boolean) -> Unit,
    ) {
        val key = _masterKey.value
        if (key == null) {
            _snackbarMessage.value = "Coffre verrouillé."
            onDone(false)
            return
        }
        if (title.isBlank() || password.isBlank()) {
            _snackbarMessage.value = "Le nom du service et le mot de passe sont obligatoires."
            onDone(false)
            return
        }
        _mutationBusy.value = true
        viewModelScope.launch {
            try {
                val oldPassword = decryptPassword(existing)
                val passwordChanged = oldPassword != password
                val (passPayload, notesPayload, score, tag) = withContext(Dispatchers.Default) {
                    val encPass = VaultCrypto.encrypt(password, key)
                    val encNotes = notes.trim().takeIf { it.isNotEmpty() }?.let { VaultCrypto.encrypt(it, key) }
                    val strength = VaultCrypto.evaluateStrength(password).score
                    val hashTag = VaultCrypto.computePasswordTag(password, key)
                    Quad(encPass, encNotes, strength, hashTag)
                }
                val result = repository.updateEntry(
                    userId = currentUserId,
                    entryId = existing.id,
                    title = title,
                    username = username,
                    websiteUrl = websiteUrl,
                    category = category,
                    passwordPayload = passPayload,
                    notesPayload = notesPayload,
                    favorite = favorite,
                    strengthScore = score,
                    passwordHashTag = tag,
                    passwordChanged = passwordChanged,
                )
                _mutationBusy.value = false
                result.fold(
                    onSuccess = {
                        _snackbarMessage.value = "Identifiant mis à jour."
                        onDone(true)
                    },
                    onFailure = { err ->
                        _snackbarMessage.value = err.localizedMessage ?: "Échec de la mise à jour."
                        onDone(false)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mutationBusy.value = false
                _snackbarMessage.value = e.localizedMessage ?: "Erreur lors du chiffrement."
                onDone(false)
            }
        }
    }

    fun toggleFavorite(entry: VaultEntry) {
        viewModelScope.launch {
            val res = repository.toggleFavorite(currentUserId, entry.id, !entry.favorite)
            res.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Impossible de modifier le favori."
            }
        }
    }

    fun deleteEntry(entry: VaultEntry, onDone: (Boolean) -> Unit = {}) {
        _mutationBusy.value = true
        viewModelScope.launch {
            val res = repository.deleteEntry(currentUserId, entry.id)
            _mutationBusy.value = false
            res.fold(
                onSuccess = {
                    _snackbarMessage.value = "Identifiant supprimé."
                    onDone(true)
                },
                onFailure = { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Échec de la suppression."
                    onDone(false)
                },
            )
        }
    }

    fun computeAuditReport(entries: List<VaultEntry>): VaultAuditReport {
        if (entries.isEmpty()) return VaultAuditReport()
        val nowMs = System.currentTimeMillis()
        val oldThresholdMs = TimeUnit.DAYS.toMillis(180)

        val weak = entries.filter { it.strengthScore < 50 }
        val fair = entries.filter { it.strengthScore in 50..69 }
        val strong = entries.filter { it.strengthScore >= 70 }

        val reused = entries
            .filter { !it.passwordHashTag.isNullOrBlank() }
            .groupBy { it.passwordHashTag.orEmpty() }
            .filterValues { it.size >= 2 }
            .map { (tag, list) -> ReusedGroup(tag = tag, entries = list) }

        val reusedIds = reused.flatMap { g -> g.entries.map { it.id } }.toSet()
        val old = entries.filter { entry ->
            val ts = (entry.passwordUpdatedAt ?: entry.updatedAt ?: entry.createdAt ?: Timestamp.now())
            (nowMs - ts.toDate().time) > oldThresholdMs
        }

        val avgStrength = entries.map { it.strengthScore.toDouble() }.average()
        val reusePenalty = (reusedIds.size.toDouble() / entries.size) * 28.0
        val weakPenalty = (weak.size.toDouble() / entries.size) * 22.0
        val oldPenalty = (old.size.toDouble() / entries.size) * 10.0
        val finalScore = (avgStrength - reusePenalty - weakPenalty - oldPenalty).toInt().coerceIn(5, 100)

        return VaultAuditReport(
            totalCount = entries.size,
            securityScore = finalScore,
            strongEntries = strong,
            fairEntries = fair,
            weakEntries = weak,
            reusedGroups = reused,
            oldEntries = old,
        )
    }

    private data class Quad(
        val passPayload: com.example.crypto.EncryptedPayload,
        val notesPayload: com.example.crypto.EncryptedPayload?,
        val score: Int,
        val tag: String,
    )

    companion object {
        private const val TAG = "VaultVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
