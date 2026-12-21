package lo.cafe.winston.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Winston uses "bring your own API key": every account is a Reddit API app created by the user
 * (client id + secret) plus the refresh token obtained through OAuth. Port of `RedditCredential`.
 */
@Serializable
data class AccessToken(
    val token: String,
    val expiresIn: Long,
    val lastRefreshMs: Long,
) {
    fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean {
        val elapsed = (nowMs - lastRefreshMs) / 1000
        return elapsed < (expiresIn - 100).coerceAtLeast(0)
    }
}

@Serializable
data class Credential(
    val id: String = UUID.randomUUID().toString(),
    val apiAppId: String = "",
    val apiAppSecret: String = "",
    val redirectUri: String = DEFAULT_REDIRECT_URI,
    val accessToken: AccessToken? = null,
    val refreshToken: String? = null,
    val userName: String? = null,
    val profilePicture: String? = null,
) {
    enum class Status { Authorized, Valid, MaybeValid, Invalid, Empty }

    val status: Status
        get() {
            val id = apiAppId.trim()
            val secret = apiAppSecret.trim()
            val pair = when {
                id.length == 22 && (secret.length == 30 || secret.isEmpty()) -> Status.Valid
                id.length > 10 && (secret.length > 20 || secret.isEmpty()) -> Status.MaybeValid
                id.isNotEmpty() || secret.isNotEmpty() -> Status.Invalid
                else -> Status.Empty
            }
            return if (refreshToken != null && pair != Status.Empty) Status.Authorized else pair
        }

    val isAuthorized: Boolean get() = status == Status.Authorized

    /** Changing the API app invalidates the identity bound to it, exactly like the iOS `willSet` observers. */
    fun withApp(appId: String, secret: String, redirect: String = redirectUri): Credential {
        val changed = appId != apiAppId || secret != apiAppSecret || redirect != redirectUri
        val next = copy(apiAppId = appId, apiAppSecret = secret, redirectUri = redirect)
        return if (changed) next.clearIdentity() else next
    }

    fun clearIdentity(): Credential = copy(accessToken = null, refreshToken = null, userName = null, profilePicture = null)

    companion object {
        /**
         * The iOS app registered `https://app.winston.cafe/auth-success`, a host that no longer resolves.
         * Android intercepts the redirect inside its own WebView (any URI works) and also registers the
         * `winstonapp://auth-success` scheme for browser-based sign-in.
         */
        const val DEFAULT_REDIRECT_URI = "winstonapp://auth-success"
        const val LEGACY_IOS_REDIRECT_URI = "https://app.winston.cafe/auth-success"
    }
}

@Serializable
private data class CredentialsPayload(
    val credentials: List<Credential> = emptyList(),
    val selectedId: String? = null,
)

/** AES-256-GCM file encryption with a key held in the Android Keystore (the Android analogue of the iOS Keychain). */
class SecureFileStore(context: Context, fileName: String, private val keyAlias: String) {
    private val file = File(context.noBackupFilesDir, fileName)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    @Synchronized
    fun write(plain: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain)
        val out = ByteBuffer.allocate(4 + iv.size + encrypted.size)
            .putInt(iv.size).put(iv).put(encrypted).array()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(out)
        if (!tmp.renameTo(file)) {
            file.writeBytes(out)
            tmp.delete()
        }
    }

    @Synchronized
    fun read(): ByteArray? {
        if (!file.exists()) return null
        return try {
            val buffer = ByteBuffer.wrap(file.readBytes())
            val ivSize = buffer.int
            val iv = ByteArray(ivSize).also { buffer.get(it) }
            val encrypted = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            cipher.doFinal(encrypted)
        } catch (t: Throwable) {
            Log.w("SecureFileStore", "Could not decrypt $file", t)
            null
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }
}

/** Port of `RedditCredentialsManager`: the list of accounts and which one is active. */
class CredentialsRepository(private val store: SecureFileStore, private val json: Json) {
    private val state = MutableStateFlow(load())

    private val _credentials = MutableStateFlow(state.value.credentials)
    val credentials: StateFlow<List<Credential>> = _credentials.asStateFlow()

    private val _selected = MutableStateFlow(resolveSelected(state.value))
    val selected: StateFlow<Credential?> = _selected.asStateFlow()

    private fun load(): CredentialsPayload {
        val bytes = store.read() ?: return CredentialsPayload()
        return runCatching { json.decodeFromString(CredentialsPayload.serializer(), bytes.decodeToString()) }
            .getOrElse { CredentialsPayload() }
    }

    private fun resolveSelected(payload: CredentialsPayload): Credential? =
        payload.credentials.firstOrNull { it.id == payload.selectedId } ?: payload.credentials.firstOrNull()

    private fun commit(transform: (CredentialsPayload) -> CredentialsPayload) {
        state.update(transform)
        val payload = state.value
        _credentials.value = payload.credentials
        _selected.value = resolveSelected(payload)
        runCatching { store.write(json.encodeToString(CredentialsPayload.serializer(), payload).encodeToByteArray()) }
            .onFailure { Log.e("Credentials", "Failed to persist credentials", it) }
    }

    fun get(id: String): Credential? = state.value.credentials.firstOrNull { it.id == id }

    /** Saves (inserts or replaces) a credential. Mirrors `saveCred(forceCreate:)`. */
    fun save(credential: Credential, forceCreate: Boolean = true) = commit { payload ->
        val exists = payload.credentials.any { it.id == credential.id }
        val list = when {
            exists -> payload.credentials.map { if (it.id == credential.id) credential else it }
            forceCreate -> payload.credentials + credential
            else -> payload.credentials
        }
        payload.copy(credentials = list, selectedId = payload.selectedId ?: credential.id.takeIf { forceCreate || exists })
    }

    /** Applies [transform] to the stored copy, so concurrent token refreshes never clobber edits. */
    fun update(id: String, transform: (Credential) -> Credential) = commit { payload ->
        payload.copy(credentials = payload.credentials.map { if (it.id == id) transform(it) else it })
    }

    fun delete(id: String) = commit { payload ->
        val list = payload.credentials.filterNot { it.id == id }
        payload.copy(credentials = list, selectedId = if (payload.selectedId == id) list.firstOrNull()?.id else payload.selectedId)
    }

    fun select(id: String) = commit { it.copy(selectedId = id) }

    fun wipeAll() = commit { CredentialsPayload() }
}
