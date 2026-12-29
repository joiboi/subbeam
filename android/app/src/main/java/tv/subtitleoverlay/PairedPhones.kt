package tv.subtitleoverlay

import android.content.Context
import org.json.JSONArray
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/** Phones that entered the code once. Only a hash of each phone's key is kept on the TV. */
internal class PairedPhones(context: Context) {
    private val prefs = context.getSharedPreferences("paired_phones", Context.MODE_PRIVATE)

    private fun hash(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(Locale.ROOT, it) }

    private fun saved(): List<String> = try {
        JSONArray(prefs.getString("phones", "[]")).let { array -> (0 until array.length()).map { array.getString(it) } }
    } catch (_: Exception) { emptyList() }

    @Synchronized
    fun add(): String {
        val key = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(Locale.ROOT, it) }
        prefs.edit().putString("phones", JSONArray((listOf(hash(key)) + saved()).take(8)).toString()).apply()
        return key
    }

    fun knows(key: String): Boolean = key.length == 48 && hash(key) in saved()
    fun count(): Int = saved().size
    fun forgetAll() = prefs.edit().clear().apply()
}
