package com.example.crypto

import android.os.Build
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val ciphertextBase64: String,
    val ivBase64: String,
)

enum class StrengthLevel {
    WEAK,
    FAIR,
    GOOD,
    STRONG,
}

data class PasswordStrengthResult(
    val score: Int,
    val label: String,
    val level: StrengthLevel,
    val entropyBits: Double,
    val suggestions: List<String>,
)

object VaultCrypto {
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val SALT_LENGTH_BYTES = 16
    private const val KEY_LENGTH_BITS = 256
    private const val VERIFIER_MAGIC = "CLEFORT_VAULT_OK_V1"
    const val DEFAULT_ITERATIONS = 120_000

    private val secureRandom = SecureRandom()

    fun generateSaltBase64(): String {
        val salt = ByteArray(SALT_LENGTH_BYTES)
        secureRandom.nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun deriveKey(
        masterPassword: CharArray,
        saltBase64: String,
        iterations: Int = DEFAULT_ITERATIONS,
    ): SecretKey {
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val algorithm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA256"
        } else {
            "PBKDF2WithHmacSHA1"
        }
        val factory = SecretKeyFactory.getInstance(algorithm)
        val spec = PBEKeySpec(masterPassword, salt, iterations, KEY_LENGTH_BITS)
        return try {
            val encoded = factory.generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(plaintext: String, key: SecretKey): EncryptedPayload {
        val iv = ByteArray(GCM_IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ciphertextBase64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
        )
    }

    fun decrypt(ciphertextBase64: String, ivBase64: String, key: SecretKey): String {
        val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, Charsets.UTF_8)
    }

    fun createVerifier(key: SecretKey): EncryptedPayload = encrypt(VERIFIER_MAGIC, key)

    fun verifyKey(verifierCiphertext: String, verifierIv: String, key: SecretKey): Boolean {
        return try {
            decrypt(verifierCiphertext, verifierIv, key) == VERIFIER_MAGIC
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Zero-knowledge keyed HMAC tag allowing duplicate password detection
     * without revealing password equality across users or exposing plaintext.
     */
    fun computePasswordTag(password: String, key: SecretKey): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(key.encoded)
        digest.update("CLEFORT_REUSE_TAG_V1".toByteArray(Charsets.UTF_8))
        val subkey = digest.digest()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(subkey, "HmacSHA256"))
        val result = mac.doFinal(password.toByteArray(Charsets.UTF_8))
        return result.joinToString("") { "%02x".format(it) }.take(40)
    }

    fun keyFingerprint(saltBase64: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(saltBase64.toByteArray(Charsets.UTF_8))
        return hash.take(8).joinToString(":") { "%02X".format(it) }
    }

    fun evaluateStrength(password: String): PasswordStrengthResult {
        if (password.isEmpty()) {
            return PasswordStrengthResult(
                score = 0,
                label = "Vide",
                level = StrengthLevel.WEAK,
                entropyBits = 0.0,
                suggestions = listOf("Saisissez ou générez un mot de passe."),
            )
        }

        val hasLower = password.any { it.isLowerCase() }
        val hasUpper = password.any { it.isUpperCase() }
        val hasDigit = password.any { it.isDigit() }
        val hasSymbol = password.any { !it.isLetterOrDigit() }

        var charsetSize = 0
        if (hasLower) charsetSize += 26
        if (hasUpper) charsetSize += 26
        if (hasDigit) charsetSize += 10
        if (hasSymbol) charsetSize += 32

        val rawEntropy = password.length * kotlin.math.log2(charsetSize.coerceAtLeast(1).toDouble())
        val uniqueRatio = password.toSet().size.toDouble() / password.length.toDouble()
        var effectiveEntropy = rawEntropy * (0.55 + 0.45 * uniqueRatio)

        val lower = password.lowercase()
        val commonPatterns = listOf("1234", "password", "motdepasse", "azerty", "qwerty", "admin", "0000", "1111")
        if (commonPatterns.any { lower.contains(it) }) {
            effectiveEntropy *= 0.5
        }
        if (password.length < 8) {
            effectiveEntropy *= 0.65
        }

        val score = ((effectiveEntropy / 85.0) * 100.0).toInt().coerceIn(5, 100)
        val suggestions = buildList {
            if (password.length < 12) add("Utilisez au moins 12 caractères.")
            if (!hasUpper) add("Ajoutez des majuscules.")
            if (!hasDigit) add("Ajoutez des chiffres.")
            if (!hasSymbol) add("Ajoutez un symbole spécial (!@#\$%).")
            if (commonPatterns.any { lower.contains(it) }) add("Évitez les suites prévisibles.")
        }

        val (level, label) = when {
            score >= 80 -> StrengthLevel.STRONG to "Excellent"
            score >= 60 -> StrengthLevel.GOOD to "Robuste"
            score >= 38 -> StrengthLevel.FAIR to "Moyen"
            else -> StrengthLevel.WEAK to "Faible"
        }

        return PasswordStrengthResult(
            score = score,
            label = label,
            level = level,
            entropyBits = effectiveEntropy,
            suggestions = suggestions,
        )
    }

    fun generatePassword(
        length: Int,
        includeUppercase: Boolean,
        includeLowercase: Boolean,
        includeDigits: Boolean,
        includeSymbols: Boolean,
        avoidAmbiguous: Boolean,
    ): String {
        val upper = if (avoidAmbiguous) "ABCDEFGHJKLMNPQRSTUVWXYZ" else "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val lower = if (avoidAmbiguous) "abcdefghijkmnopqrstuvwxyz" else "abcdefghijklmnopqrstuvwxyz"
        val digits = if (avoidAmbiguous) "23456789" else "0123456789"
        val symbols = "!@#\$%&*?-_=+"

        val pools = buildList {
            if (includeUppercase) add(upper)
            if (includeLowercase) add(lower)
            if (includeDigits) add(digits)
            if (includeSymbols) add(symbols)
        }.ifEmpty { listOf(lower) }

        val combined = pools.joinToString("")
        val safeLength = length.coerceIn(6, 64)
        val chars = CharArray(safeLength)

        // Guarantee at least one character from each enabled pool
        pools.take(safeLength).forEachIndexed { index, pool ->
            chars[index] = pool[secureRandom.nextInt(pool.length)]
        }
        for (i in pools.size.coerceAtMost(safeLength) until safeLength) {
            chars[i] = combined[secureRandom.nextInt(combined.length)]
        }

        // Fisher-Yates shuffle using SecureRandom
        for (i in chars.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    private val frenchWords = listOf(
        "abricot", "atelier", "balcon", "boussole", "brume", "cactus", "caravelle", "cerise",
        "citron", "colline", "corail", "cristal", "dune", "eclipse", "emeraude", "etoile",
        "falaise", "flamme", "foret", "galet", "glacier", "horizon", "ivoire", "jardin",
        "lanterne", "lavande", "legende", "lueur", "marbre", "marine", "melodie", "meteor",
        "mirage", "montagne", "navire", "nuage", "oasis", "ocean", "olive", "opale",
        "orage", "orchidee", "palais", "papillon", "parfum", "phare", "pierre", "planete",
        "plume", "prairie", "quartz", "rayon", "refuge", "riviere", "rocher", "saphir",
        "saison", "sentier", "silence", "sommet", "source", "tempete", "terre", "tresor",
        "tulipe", "vallee", "velours", "verger", "volcan", "voyage", "zephyr", "zenith",
    )

    fun generatePassphrase(
        wordCount: Int = 4,
        separator: String = "-",
        capitalize: Boolean = true,
        appendDigit: Boolean = true,
    ): String {
        val count = wordCount.coerceIn(3, 8)
        val selected = MutableList(count) {
            val word = frenchWords[secureRandom.nextInt(frenchWords.size)]
            if (capitalize) word.replaceFirstChar { it.uppercase() } else word
        }
        if (appendDigit) {
            val idx = secureRandom.nextInt(selected.size)
            selected[idx] = "${selected[idx]}${secureRandom.nextInt(90) + 10}"
        }
        return selected.joinToString(separator)
    }
}
