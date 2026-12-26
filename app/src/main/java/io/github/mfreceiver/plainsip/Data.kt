package io.github.mfreceiver.plainsip

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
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

class PickupWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val intent = Intent(context, MainActivity::class.java).setAction(PICKUP)
        val click = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        val view = RemoteViews(context.packageName, R.layout.pickup)
        view.setOnClickPendingIntent(R.id.pickup, click)
        manager.updateAppWidget(ids, view)
    }
}

const val PICKUP = "io.github.mfreceiver.plainsip.PICKUP"
data class Contact(val name: String, val externalLine: Boolean, val number: String)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("phone", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val alias = "io.github.mfreceiver.plainsip.sip"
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
            value("pickup"), value("local"), value("externalLine"), value("nickname"),
            runCatching { password() }.getOrElse { unreadable = true; "" })
    }

    fun save(s: Settings) {
        val secret = if (s.password.isEmpty()) null else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key())
            Base64.encodeToString(cipher.iv + cipher.doFinal(s.password.encodeToByteArray()),Base64.NO_WRAP)
        }
        prefs.edit().putString("host",s.host).putString("port",s.port).putString("user",s.user)
            .putString("nickname",s.nickname).putString("secret",secret).putString("pickup",s.pickup)
            .putString("local",s.local).putString("externalLine",s.externalLine).apply()
        unreadable = false
    }

    fun contacts(): MutableList<Contact> {
        val rows = JSONArray(prefs.getString("contacts","[]"))
        return MutableList(rows.length()) {
            val row = rows.getJSONArray(it)
            Contact(row.getString(0),row.getBoolean(1),row.getString(2))
        }
    }

    fun saveContacts(rows: List<Contact>) {
        val data = JSONArray()
        rows.forEach { data.put(JSONArray().put(it.name).put(it.externalLine).put(it.number)) }
        prefs.edit().putString("contacts",data.toString()).apply()
    }
}
