package cn.vectory.plainsip

import androidx.core.content.edit
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import org.json.JSONArray
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Launcher : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("phone", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val alias = "cn.vectory.plainsip.sip"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return ks.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }

    private fun password(): String {
        val encrypted = prefs.getString("secret",null) ?: return ""
        val bytes = Base64.decode(encrypted,Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        return cipher.doFinal(bytes,12,bytes.size-12).decodeToString()
    }

    var unreadable = false
        private set
    fun read(): Settings {
        fun value(k: String, default: String = "") = prefs.getString(k, default)!!
        return Settings(value("host"), value("port","5060"), value("user"),
            value("local"), value("externalLine"), value("nickname"),
            runCatching { password() }.getOrElse { unreadable = true; "" },
            value("cityPrefix","99"),value("backup").takeIf { it.isNotBlank() }?.let(Endpoint::parse),
            prefs.getBoolean("persistent", false))
    }

    fun save(s: Settings) {
        val secret = if (s.password.isEmpty()) null else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key())
            Base64.encodeToString(cipher.iv + cipher.doFinal(s.password.encodeToByteArray()),Base64.NO_WRAP)
        }
        prefs.edit {
            putString("host",s.host).putString("port",s.port).putString("user",s.user)
            putString("backup",s.backup?.input)
            putBoolean("persistent", s.persistent)
            putString("nickname",s.nickname).putString("secret",secret)
            putString("cityPrefix",s.cityPrefix).putString("local",s.local).putString("externalLine",s.externalLine)
        }
        unreadable = false
    }

    fun setPersistent(enabled: Boolean) = prefs.edit { putBoolean("persistent", enabled) }

    fun savePrefixes(local: String, externalLine: String, cityPrefix: String) {
        prefs.edit {
            putString("local", local).putString("externalLine", externalLine).putString("cityPrefix", cityPrefix)
        }
    }

    fun contacts(): MutableList<Contact> {
        val rows = JSONArray(prefs.getString("contacts","[]"))
        val contacts = MutableList(rows.length()) {
            val row = rows.getJSONArray(it)
            // Older rows used booleans at 1 (external) and 3 (direct).
            val category = Category.entries.find { it.name == row.optString(1) } ?: when {
                row.optBoolean(3) -> Category.DIRECT
                row.optBoolean(1) -> Category.EXTERNAL
                else -> Category.INTERNAL
            }
            Contact(row.getString(0),category,row.getString(2),row.optBoolean(4),
                row.optString(5).ifEmpty { java.util.UUID.randomUUID().toString() })
        }
        val pickup = prefs.getString("pickup",null)
        if (!pickup.isNullOrBlank()) {
            val contact = Contact(context.getString(R.string.pickup),Category.DIRECT,pickup,pinned=true)
            contacts.add(contact)
            PickupWidget.ids(context).forEach { bind(it,contact.id) }
        }
        if (pickup != null || (0 until rows.length()).any { rows.getJSONArray(it).length() < 6 })
            saveContacts(contacts)
        return contacts
    }

    fun hasWidget(contactId: String): Boolean = PickupWidget.ids(context).any {
        prefs.getString("widget_$it",null) == contactId
    }

    fun bind(widget: Int, id: String?) = prefs.edit { putString("widget_$widget",id) }
    fun selected(widget: Int): Contact? {
        val rows = contacts()
        return rows.find { it.id == prefs.getString("widget_$widget",null) }
    }

    fun saveContacts(rows: List<Contact>) {
        val data = JSONArray()
        rows.forEach { data.put(JSONArray().put(it.name).put(it.category.name).put(it.number)
            .put(it.category == Category.DIRECT).put(it.pinned).put(it.id)) }
        prefs.edit { putString("contacts",data.toString()).remove("pickup") }
        PickupWidget.refresh(context)
    }
}
