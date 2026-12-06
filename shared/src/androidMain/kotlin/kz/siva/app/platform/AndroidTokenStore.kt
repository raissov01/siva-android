package kz.siva.app.platform

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kz.siva.app.net.TokenStore

/** The sh_session token, AES-256-GCM encrypted with a non-exportable Android Keystore key, in private prefs.
    Never logged, never written in clear. A key that cannot decrypt (restore to another device) reads as signed out. */
class AndroidTokenStore(ctx: Context) : TokenStore {
    private val prefs = ctx.getSharedPreferences("siva.session", Context.MODE_PRIVATE)
    @Volatile private var cached: String? = runCatching { decrypt(prefs.getString(KEY_TOKEN, null)) }.getOrNull()
    override val signedIn = MutableStateFlow(cached != null)
    override val token = MutableStateFlow(cached)

    override fun get(): String? = cached

    @Synchronized
    override fun set(token: String?) {
        if (token == cached) return
        cached = token
        if (token.isNullOrEmpty()) prefs.edit().remove(KEY_TOKEN).apply()
        else prefs.edit().putString(KEY_TOKEN, encrypt(token)).apply()
        signedIn.value = !token.isNullOrEmpty()
        this.token.value = token?.takeIf { it.isNotEmpty() }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.doFinal(plain.toByteArray())
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String?): String? {
        if (stored.isNullOrEmpty()) return null
        val (iv, data) = stored.split(":", limit = 2).takeIf { it.size == 2 } ?: return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(c.doFinal(Base64.decode(data, Base64.NO_WRAP)))
    }

    private companion object {
        const val ALIAS = "siva_session_key"
        const val KEY_TOKEN = "t"
    }
}
