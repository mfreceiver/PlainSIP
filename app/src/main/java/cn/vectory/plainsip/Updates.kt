package cn.vectory.plainsip

import androidx.core.net.toUri
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread

internal class Updates(private val activity: Activity, private val available: () -> Boolean) {
    private val pm = activity.packageManager
    private val installed = pm.getPackageInfo(activity.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
    private var busy = false

    private fun toast(id: Int) = Toast.makeText(activity,id,Toast.LENGTH_LONG).show()

    private fun <T> task(message: Int, work: () -> T, done: (T) -> Unit) {
        if (busy) return
        busy = true
        toast(message)
        thread {
            val result = runCatching(work)
            activity.runOnUiThread {
                busy = false
                if (!activity.isDestroyed && !activity.isFinishing && available())
                    result.fold(done) { toast(R.string.update_failed) }
            }
        }
    }

    private fun fetch(url: String, out: OutputStream, limit: Int) {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 10000
            connection.readTimeout = 20000
            connection.setRequestProperty("User-Agent","PlainSIP")
            check(connection.responseCode == 200 && connection.url.protocol == "https")
            connection.inputStream.buffered().use { input ->
                val buffer = ByteArray(16384)
                var total = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    check(total <= limit)
                    out.write(buffer,0,n)
                }
            }
        } finally { connection.disconnect() }
    }

    private fun read(url: String) = ByteArrayOutputStream().apply {
        fetch(url,this,1024*1024)
    }.toString("UTF-8")

    fun check() {
        task(R.string.checking,{
            val info = JSONObject(read("https://api.github.com/repos/mfreceiver/PlainSIP/releases/latest"))
            require(!info.getBoolean("draft") && !info.getBoolean("prerelease"))
            val tag = info.getString("tag_name")
            val newer = Release.newer(tag,checkNotNull(installed.versionName))
            Triple(tag,newer,info.optString("body"))
        }) { (tag,newer,notes) ->
            val versions = activity.getString(R.string.latest_version,tag,installed.versionName)
            val compatible = "arm64-v8a" in Build.SUPPORTED_ABIS
            val message = when {
                !newer -> activity.getString(R.string.current_version)
                !compatible -> activity.getString(R.string.unsupported_abi)
                else -> notes
            }
            val dialog = AlertDialog.Builder(activity).setTitle(R.string.check_updates)
                .setMessage("$versions\n\n$message")
            if (newer && compatible) {
                dialog.setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(R.string.download) { _,_ -> download(tag) }
            } else dialog.setPositiveButton(android.R.string.ok,null)
            dialog.show()
        }
    }

    private fun download(tag: String) {
        task(R.string.downloading,{
            val base = "https://github.com/mfreceiver/PlainSIP/releases/download/$tag/"
            val name = Release.asset(tag,Build.SUPPORTED_ABIS.toList())
            val expected = Release.checksum(read(base+"SHA256SUMS"),name)
            val dir = File(activity.cacheDir,"updates").apply { mkdirs() }
            dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
            val file = File.createTempFile("update-",".apk",dir)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                java.security.DigestOutputStream(file.outputStream(),digest).use { fetch(base+name,it,64*1024*1024) }
                require(digest.digest().joinToString("") { "%02x".format(it) } == expected)
                val apk = checkNotNull(pm.getPackageArchiveInfo(file.path,PackageManager.GET_SIGNING_CERTIFICATES))
                require(apk.packageName == installed.packageName && apk.versionName == tag.drop(1))
                require(apk.longVersionCode > installed.longVersionCode)
                val signers = checkNotNull(installed.signingInfo).apkContentsSigners
                require(signers.isNotEmpty() && signers.contentEquals(checkNotNull(apk.signingInfo).apkContentsSigners))
                file
            } catch (e: Exception) { file.delete(); throw e }
        }) { file ->
            val dialog = AlertDialog.Builder(activity).setTitle("PlainSIP $tag").setMessage(R.string.verified)
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.install,null).show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                runCatching {
                    if (!pm.canRequestPackageInstalls()) {
                        toast(R.string.allow_install)
                        activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            "package:${activity.packageName}".toUri()))
                    } else {
                        val uri = FileProvider.getUriForFile(activity,activity.packageName+".updates",file)
                        activity.startActivity(Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        dialog.dismiss()
                    }
                }.onFailure { toast(R.string.update_failed) }
            }
        }
    }
}
