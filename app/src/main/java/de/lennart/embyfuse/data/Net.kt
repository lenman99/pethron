package de.lennart.embyfuse.data

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object Net {
    /** Adds a default scheme (https) and refuses cleartext http to anything but local/private hosts. */
    fun normalizeServer(input: String): String {
        var s = input.trim().trimEnd('/')
        if (!s.contains("://")) s = "https://$s"
        val url = s.toHttpUrlOrNull() ?: throw IOException("Ungültige Server-Adresse")
        if (url.scheme != "https" && !isPrivateHost(url.host)) {
            throw IOException("Unverschlüsseltes http:// ist nur im lokalen Netzwerk erlaubt – bitte https:// verwenden")
        }
        return s
    }

    private fun String.toHttpUrlOrNull(): HttpUrl? = runCatching { toHttpUrl() }.getOrNull()

    /** Loopback, link-local, RFC1918/ULA addresses, plain hostnames and *.local / *.lan names. */
    fun isPrivateHost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return true
        if (!h.contains('.') && !h.contains(':')) return true
        val literal = h.removeSurrounding("[", "]")
        val isIp = literal.contains(':') || literal.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))
        if (!isIp) return false
        val a = runCatching { InetAddress.getByName(literal) }.getOrNull() ?: return false
        return a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress ||
            (a.address.size == 16 && (a.address[0].toInt() and 0xFE) == 0xFC)
    }

    fun origin(url: HttpUrl) = "${url.scheme}://${url.host}:${url.port}"

    fun origin(base: String): String? = runCatching { origin(base.toHttpUrl()) }.getOrNull()

    /** Only digits/letters, so server-provided values cannot escape the target directory. */
    fun safeFileName(name: String, fallback: String): String =
        name.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) } ?: fallback

    fun safeExtension(ext: String?): String =
        ext?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,5}")) } ?: "mkv"

    fun requireInside(dir: File, file: File): File {
        val base = dir.canonicalFile
        val f = file.canonicalFile
        if (!f.path.startsWith(base.path + File.separator)) throw IOException("Ungültiger Dateipfad")
        return f
    }
}

class AuthRule(val origin: String?, val header: String, val value: String)

/**
 * Network interceptor that sends credentials in headers only to the origin they belong to.
 * It runs for every redirect hop, so tokens never follow a redirect to another host.
 */
class AuthInterceptor(private val rules: () -> List<AuthRule>) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val current = rules()
        val req = chain.request()
        if (current.isEmpty()) return chain.proceed(req)
        val b = req.newBuilder()
        current.forEach { b.removeHeader(it.header) }
        val o = Net.origin(req.url)
        current.firstOrNull { it.origin == o && it.value.isNotEmpty() }?.let { b.header(it.header, it.value) }
        return chain.proceed(b.build())
    }
}

/** AES-GCM encryption of small secrets with a non-exportable Android Keystore key. */
object SecretBox {
    private const val ALIAS = "pethron_secrets"
    private const val PREFIX = "enc:"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return PREFIX + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = runCatching {
        val raw = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }
        String(c.doFinal(raw, 12, raw.size - 12))
    }.getOrNull()

    // Decrypted values are kept in memory because tokens are read on every request.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun slot(sp: SharedPreferences, name: String) = "${System.identityHashCode(sp)}/$name"

    /** Reads a secret; legacy plaintext values are migrated to encrypted storage on first read. */
    fun get(sp: SharedPreferences, name: String): String = cache.getOrPut(slot(sp, name)) {
        val v = sp.getString(name, null) ?: return@getOrPut ""
        if (v.startsWith(PREFIX)) return@getOrPut decrypt(v) ?: ""
        if (v.isNotEmpty()) put(sp, name, v)
        v
    }

    fun put(sp: SharedPreferences, name: String, value: String) {
        val stored = if (value.isEmpty()) "" else runCatching { encrypt(value) }.getOrNull() ?: return
        sp.edit().putString(name, stored).apply()
        cache[slot(sp, name)] = value
    }
}
