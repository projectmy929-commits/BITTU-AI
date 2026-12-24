package com.bittu.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class BittuAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val expiresAtEpochSeconds: Long
)

data class BittuAuthResult(
    val session: BittuAuthSession?,
    val message: String
)

/**
 * Supabase Auth REST client for the Android app.
 * The embedded key is a Supabase publishable key, not a service-role secret.
 * User data access is protected by Auth JWTs and database RLS.
 */
class SupabaseAuthRepository(context: Context) {
    companion object {
        private const val SUPABASE_URL = "https://pwxnrkaqgqpktyflmvxq.supabase.co"
        private const val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_s0cWWKgXsXUBzcNKjLnxoA_9Z__-qlN"
    }

    private val appContext = context.applicationContext
    private val tokenStore = SecureTokenStore(appContext)

    @Synchronized
    fun signUp(email: String, password: String): BittuAuthResult {
        val cleanEmail = email.trim().lowercase()
        validateCredentials(cleanEmail, password)
        val response = authRequest(
            "POST",
            "/auth/v1/signup",
            JSONObject().put("email", cleanEmail).put("password", password),
            null
        )
        val session = sessionFrom(response, cleanEmail)
        return if (session != null) {
            saveSession(session)
            BittuAuthResult(session, "Account created. BITTU is ready.")
        } else {
            BittuAuthResult(
                null,
                "Account created. Apna email verify karke phir Sign In karein."
            )
        }
    }

    @Synchronized
    fun requestPasswordReset(email: String): String {
        val cleanEmail = email.trim().lowercase()
        validateEmail(cleanEmail)
        // Supabase deliberately returns a generic success response to avoid
        // revealing whether an email address has an account.
        authRequest(
            "POST",
            "/auth/v1/recover?redirect_to=com.bittu.ai%3A%2F%2Fauth%2Fcallback",
            JSONObject().put("email", cleanEmail),
            null
        )
        return "Password reset email requested. Inbox aur Spam folder check karein."
    }

    @Synchronized
    fun updatePassword(accessToken: String, newPassword: String) {
        if (newPassword.length < 6) {
            throw IllegalArgumentException("Password kam se kam 6 characters ka hona chahiye.")
        }
        if (newPassword.length > 128) {
            throw IllegalArgumentException("Password bahut lamba hai.")
        }
        if (accessToken.isBlank()) {
            throw IOException("Reset session missing hai. Email reset link dobara request karein.")
        }
        authRequest(
            "PUT",
            "/auth/v1/user",
            JSONObject().put("password", newPassword),
            accessToken
        )
        clearSession()
    }

    @Synchronized
    fun signIn(email: String, password: String): BittuAuthResult {
        val cleanEmail = email.trim().lowercase()
        validateCredentials(cleanEmail, password)
        val response = authRequest(
            "POST",
            "/auth/v1/token?grant_type=password",
            JSONObject().put("email", cleanEmail).put("password", password),
            null
        )
        val session = sessionFrom(response, cleanEmail)
            ?: throw IOException("Supabase did not return a complete sign-in session.")
        saveSession(session)
        return BittuAuthResult(session, "Sign in successful.")
    }

    /**
     * Validate the stored access token on app launch and refresh it when needed.
     * If the network is unavailable, an IOException is returned and the caller
     * can still offer local/offline phone commands without pretending to be signed in.
     */
    @Synchronized
    fun restoreSession(): BittuAuthSession? {
        var access = tokenStore.get("access_token")
        val refresh = tokenStore.get("refresh_token")
        if (access.isNullOrBlank() && refresh.isNullOrBlank()) return null

        val expiry = tokenStore.getLong("expires_at")
        if (access.isNullOrBlank() || expiry <= (System.currentTimeMillis() / 1000L) + 90L) {
            if (refresh.isNullOrBlank()) {
                clearSession()
                return null
            }
            refreshSession(refresh)
            access = tokenStore.get("access_token")
        }

        val token = access ?: return null
        val user = authRequest("GET", "/auth/v1/user", null, token)
        val userId = user.optString("id")
        val email = user.optString("email", tokenStore.get("email").orEmpty())
        if (userId.isBlank()) {
            clearSession()
            return null
        }
        tokenStore.put("user_id", userId)
        tokenStore.put("email", email)
        return BittuAuthSession(
            token,
            tokenStore.get("refresh_token").orEmpty(),
            userId,
            email,
            tokenStore.getLong("expires_at")
        )
    }

    @Synchronized
    fun validAccessToken(): String {
        val refresh = tokenStore.get("refresh_token")
            ?: throw IOException("Sign in is required.")
        val access = tokenStore.get("access_token")
        val expiry = tokenStore.getLong("expires_at")
        if (access.isNullOrBlank() || expiry <= (System.currentTimeMillis() / 1000L) + 90L) {
            refreshSession(refresh)
        }
        return tokenStore.get("access_token") ?: throw IOException("Sign in again to continue.")
    }

    fun currentUserId(): String? = tokenStore.get("user_id")
    fun currentEmail(): String? = tokenStore.get("email")
    fun hasStoredSession(): Boolean = !tokenStore.get("refresh_token").isNullOrBlank()

    /**
     * Permanently delete the signed-in Supabase account through the protected
     * Edge Function. The admin secret remains server-side and is never shipped
     * inside this Android application.
     */
    @Synchronized
    fun deleteAccount() {
        val accessToken = validAccessToken()
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$SUPABASE_URL/functions/v1/delete-bittu-account")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                useCaches = false
                setRequestProperty("apikey", SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "close")
            }
            connection.outputStream.use {
                it.write("{}".toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching {
                    JSONObject(body).optString("error")
                }.getOrDefault("")
                throw IOException(
                    if (detail.isNotBlank()) "Account deletion failed: $detail"
                    else "Account deletion failed (HTTP $code). Try again."
                )
            }
            if (!runCatching { JSONObject(body).optBoolean("success", false) }.getOrDefault(false)) {
                throw IOException("Server did not confirm account deletion. Please retry.")
            }
            clearSession()
        } finally {
            connection?.disconnect()
        }
    }

    @Synchronized
    fun signOut() {
        val token = tokenStore.get("access_token")
        try {
            if (!token.isNullOrBlank()) {
                authRequest("POST", "/auth/v1/logout", JSONObject(), token)
            }
        } finally {
            clearSession()
        }
    }

    @Synchronized
    fun clearSession() {
        tokenStore.clear()
    }

    private fun refreshSession(refreshToken: String) {
        val response = authRequest(
            "POST",
            "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", refreshToken),
            null
        )
        val session = sessionFrom(response, tokenStore.get("email").orEmpty())
            ?: throw IOException("Could not refresh the BITTU sign-in session.")
        saveSession(session)
    }

    private fun saveSession(session: BittuAuthSession) {
        tokenStore.put("access_token", session.accessToken)
        tokenStore.put("refresh_token", session.refreshToken)
        tokenStore.put("user_id", session.userId)
        tokenStore.put("email", session.email)
        tokenStore.putLong("expires_at", session.expiresAtEpochSeconds)
    }

    private fun sessionFrom(json: JSONObject, fallbackEmail: String): BittuAuthSession? {
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        val userId = json.optJSONObject("user")?.optString("id").orEmpty()
        if (access.isBlank() || refresh.isBlank() || userId.isBlank()) return null
        val email = json.optJSONObject("user")?.optString("email")
            ?.takeIf { it.isNotBlank() } ?: fallbackEmail
        val now = System.currentTimeMillis() / 1000L
        val expiresAt = json.optLong("expires_at", now + json.optLong("expires_in", 3600L))
        return BittuAuthSession(access, refresh, userId, email, expiresAt)
    }

    private fun validateEmail(email: String) {
        if (email.isBlank() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            throw IllegalArgumentException("Valid email address enter karein.")
        }
    }

    private fun validateCredentials(email: String, password: String) {
        validateEmail(email)
        if (password.length < 6) {
            throw IllegalArgumentException("Password kam se kam 6 characters ka hona chahiye.")
        }
        if (password.length > 128) {
            throw IllegalArgumentException("Password bahut lamba hai.")
        }
    }

    private fun authRequest(
        method: String,
        path: String,
        body: JSONObject?,
        bearer: String?
    ): JSONObject {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(SUPABASE_URL + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 12000
                readTimeout = 15000
                useCaches = false
                doInput = true
                setRequestProperty("apikey", SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (!bearer.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearer")
                }
                if (body != null) doOutput = true
            }
            if (body != null) {
                connection.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try {
                    val error = JSONObject(text)
                    val code = error.optString("code")
                        .ifBlank { error.optString("error_code") }
                        .lowercase()
                    val rawDetail = error.optString("msg")
                        .ifBlank { error.optString("message") }
                        .ifBlank { error.optString("error_description") }
                        .ifBlank { error.optString("error") }
                    when {
                        code == "invalid_credentials" ||
                            rawDetail.contains("invalid login credentials", ignoreCase = true) ->
                            "Email ya password galat hai. Password reset karein ya account create karein."
                        code == "email_not_confirmed" ||
                            rawDetail.contains("email not confirmed", ignoreCase = true) ->
                            "Email verify nahi hua. Inbox/Spam mein verification link check karein."
                        code == "user_already_exists" ||
                            rawDetail.contains("already registered", ignoreCase = true) ->
                            "Is email par account pehle se hai. Sign In ya Forgot Password use karein."
                        code.contains("weak_password") ||
                            rawDetail.contains("password should be", ignoreCase = true) ->
                            "Password Supabase ki security requirements ko meet nahi karta."
                        else -> rawDetail
                    }
                } catch (_: Exception) {
                    ""
                }
                throw IOException(
                    when (code) {
                        400, 401 -> detail.ifBlank { "Email/password check karein ya email verify karein." }
                        429 -> "Bahut requests hui hain. Thodi der baad try karein."
                        else -> detail.ifBlank { "Supabase Auth error (HTTP $code)." }
                    }
                )
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection?.disconnect()
        }
    }
}

/** AES-GCM token storage backed by Android Keystore. */
private class SecureTokenStore(context: Context) {
    companion object {
        private const val PREFS = "bittu_secure_auth_v1"
        private const val KEY_ALIAS = "com.bittu.ai.auth.aes"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun put(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + encrypted
        prefs.edit().putString(name, Base64.encodeToString(combined, Base64.NO_WRAP)).apply()
    }

    @Synchronized
    fun get(name: String): String? {
        val encoded = prefs.getString(name, null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            require(combined.size > 12) { "Invalid encrypted token." }
            val iv = combined.copyOfRange(0, 12)
            val encrypted = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            prefs.edit().remove(name).apply()
            null
        }
    }

    fun putLong(name: String, value: Long) {
        prefs.edit().putLong(name, value).apply()
    }

    fun getLong(name: String): Long = prefs.getLong(name, 0L)

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
