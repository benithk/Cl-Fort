package com.example.data.repository

import com.example.crypto.EncryptedPayload
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.model.VaultCategory
import com.example.data.model.VaultConfig
import com.example.data.model.VaultEntry
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class EntryReencryptionUpdate(
    val entryId: String,
    val passwordPayload: EncryptedPayload,
    val notesPayload: EncryptedPayload?,
    val passwordHashTag: String,
)

class VaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireAuthorizedUid(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Veuillez vous connecter avec Google.")
        check(uid == expectedUserId) { "Session modifiée : écriture annulée." }
        return uid
    }

    private fun configDoc(userId: String) =
        db.collection("users").document(userId).collection("vault").document("config")

    private fun entriesCol(userId: String) =
        db.collection("users").document(userId).collection("entries")

    fun observeVaultConfig(userId: String): Flow<VaultConfig?> = flow {
        val docRef = configDoc(userId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        null
                    } else {
                        snapshot.toObject(
                            VaultConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun createVaultConfig(
        userId: String,
        saltBase64: String,
        verifierPayload: EncryptedPayload,
        iterations: Int,
    ): Result<Unit> {
        val path = "users/$userId/vault/config"
        return try {
            requireAuthorizedUid(userId)
            val payload = mapOf(
                "userId" to userId,
                "saltBase64" to saltBase64,
                "verifierCiphertext" to verifierPayload.ciphertextBase64,
                "verifierIv" to verifierPayload.ivBase64,
                "iterations" to iterations,
                "version" to 1,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            configDoc(userId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically updates the vault config and re-encrypts all existing entries with
     * the newly derived master key so changing the master password never leaves
     * the vault in a partially encrypted state.
     */
    suspend fun rotateMasterPassword(
        userId: String,
        newSaltBase64: String,
        newVerifierPayload: EncryptedPayload,
        newIterations: Int,
        entryUpdates: List<EntryReencryptionUpdate>,
    ): Result<Unit> {
        val path = "users/$userId/vault/config"
        return try {
            requireAuthorizedUid(userId)
            val batch = db.batch()
            batch.update(
                configDoc(userId),
                mapOf(
                    "saltBase64" to newSaltBase64,
                    "verifierCiphertext" to newVerifierPayload.ciphertextBase64,
                    "verifierIv" to newVerifierPayload.ivBase64,
                    "iterations" to newIterations,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            entryUpdates.forEach { update ->
                val map = mutableMapOf<String, Any>(
                    "encryptedPassword" to update.passwordPayload.ciphertextBase64,
                    "passwordIv" to update.passwordPayload.ivBase64,
                    "passwordHashTag" to update.passwordHashTag,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (update.notesPayload != null) {
                    map["encryptedNotes"] = update.notesPayload.ciphertextBase64
                    map["notesIv"] = update.notesPayload.ivBase64
                }
                batch.update(entriesCol(userId).document(update.entryId), map)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeEntries(userId: String): Flow<List<VaultEntry>> = flow {
        val colRef = entriesCol(userId)
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VaultEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedWith(
                        compareByDescending<VaultEntry> { it.favorite }
                            .thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun addEntry(
        userId: String,
        title: String,
        username: String,
        websiteUrl: String,
        category: VaultCategory,
        passwordPayload: EncryptedPayload,
        notesPayload: EncryptedPayload?,
        favorite: Boolean,
        strengthScore: Int,
        passwordHashTag: String,
    ): Result<String> {
        var docPath = "users/$userId/entries"
        return try {
            requireAuthorizedUid(userId)
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Le titre est requis." }
            val cleanUsername = username.trim().take(200)
            val cleanUrl = websiteUrl.trim().take(500)

            val docRef = entriesCol(userId).document()
            docPath = docRef.path
            val payload = buildMap<String, Any> {
                put("userId", userId)
                put("title", cleanTitle)
                put("username", cleanUsername)
                if (cleanUrl.isNotEmpty()) put("websiteUrl", cleanUrl)
                put("category", category.name)
                put("encryptedPassword", passwordPayload.ciphertextBase64)
                put("passwordIv", passwordPayload.ivBase64)
                if (notesPayload != null) {
                    put("encryptedNotes", notesPayload.ciphertextBase64)
                    put("notesIv", notesPayload.ivBase64)
                }
                put("favorite", favorite)
                put("strengthScore", strengthScore.coerceIn(0, 100))
                put("passwordHashTag", passwordHashTag)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
                put("passwordUpdatedAt", FieldValue.serverTimestamp())
            }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateEntry(
        userId: String,
        entryId: String,
        title: String,
        username: String,
        websiteUrl: String,
        category: VaultCategory,
        passwordPayload: EncryptedPayload,
        notesPayload: EncryptedPayload?,
        favorite: Boolean,
        strengthScore: Int,
        passwordHashTag: String,
        passwordChanged: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/entries/$entryId"
        return try {
            requireAuthorizedUid(userId)
            require(entryId.isNotBlank()) { "Identifiant d'entrée invalide." }
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Le titre est requis." }
            val cleanUsername = username.trim().take(200)
            val cleanUrl = websiteUrl.trim().take(500)

            val updates = mutableMapOf<String, Any>(
                "title" to cleanTitle,
                "username" to cleanUsername,
                "websiteUrl" to if (cleanUrl.isNotEmpty()) cleanUrl else FieldValue.delete(),
                "category" to category.name,
                "encryptedPassword" to passwordPayload.ciphertextBase64,
                "passwordIv" to passwordPayload.ivBase64,
                "favorite" to favorite,
                "strengthScore" to strengthScore.coerceIn(0, 100),
                "passwordHashTag" to passwordHashTag,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (notesPayload != null) {
                updates["encryptedNotes"] = notesPayload.ciphertextBase64
                updates["notesIv"] = notesPayload.ivBase64
            } else {
                updates["encryptedNotes"] = FieldValue.delete()
                updates["notesIv"] = FieldValue.delete()
            }
            if (passwordChanged) {
                updates["passwordUpdatedAt"] = FieldValue.serverTimestamp()
            }

            entriesCol(userId).document(entryId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(userId: String, entryId: String, favorite: Boolean): Result<Unit> {
        val docPath = "users/$userId/entries/$entryId"
        return try {
            requireAuthorizedUid(userId)
            require(entryId.isNotBlank()) { "Identifiant d'entrée invalide." }
            entriesCol(userId).document(entryId).update(
                mapOf(
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEntry(userId: String, entryId: String): Result<Unit> {
        val docPath = "users/$userId/entries/$entryId"
        return try {
            requireAuthorizedUid(userId)
            require(entryId.isNotBlank()) { "Identifiant d'entrée invalide." }
            entriesCol(userId).document(entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
