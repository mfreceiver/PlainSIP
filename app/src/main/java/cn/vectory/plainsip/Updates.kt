package cn.vectory.plainsip

import androidx.core.net.toUri
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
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
    private val lock = Any()
    private var active: Operation? = null
    private var confirmation: AlertDialog? = null
    private var confirmedFile: File? = null

    private class Operation(val dialog: AlertDialog, val progress: ProgressBar, val message: TextView) {
        @Volatile var cancelled = false
        var worker: Thread? = null
        var connection: HttpsURLConnection? = null
        var partial: File? = null
    }

    private class Cancelled(val operation: Operation?, val connection: HttpsURLConnection?,
                            val dialog: AlertDialog?, val file: File?)
    private class UpdateFailure(val messageId: Int, cause: Throwable) : Exception(cause)
    private fun toast(id: Int) = Toast.makeText(activity,id,Toast.LENGTH_LONG).show()
    private fun ensureActive(op: Operation) { if (op.cancelled) throw InterruptedException() }

    fun cancel() {
        val cancelled = synchronized(lock) {
            val current = active
            active = null
            current?.cancelled = true
            current?.worker?.interrupt()
            current?.partial?.delete()
            val prompt = confirmation
            val apk = confirmedFile
            confirmation = null
            confirmedFile = null
            Cancelled(current,current?.connection,prompt,apk)
        }
        cancelled.connection?.disconnect()
        cancelled.file?.delete()
        activity.runOnUiThread {
            cancelled.operation?.dialog?.dismiss()
            cancelled.dialog?.dismiss()
        }
    }

    private fun <T> task(message: Int, download: Boolean = false, work: (Operation) -> T, done: (T) -> Unit) {
        val padding = (24 * activity.resources.displayMetrics.density).toInt()
        val progress = ProgressBar(activity, null, if (download) android.R.attr.progressBarStyleHorizontal else android.R.attr.progressBarStyle).apply {
            isIndeterminate = true
            max = 100
        }
        val label = TextView(activity).apply { setText(message) }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding,padding,padding,padding)
            addView(label)
            addView(progress)
        }
        val dialog = AlertDialog.Builder(activity).setView(content)
            .setNegativeButton(R.string.cancel) { _,_ -> cancel() }.create()
        val op = Operation(dialog,progress,label)
        synchronized(lock) {
            if (active != null || confirmation != null) return
            active = op
        }
        dialog.setOnCancelListener { cancel() }
        GlassDialogs.show(dialog, DialogMotion.STANDARD)
        val worker = thread(start = false) {
            val result = runCatching { work(op) }
            synchronized(lock) {
                if (op.cancelled) op.partial?.delete()
            }
            activity.runOnUiThread {
                val deliver = synchronized(lock) {
                    if (active !== op || op.cancelled) false else { active = null; true }
                }
                op.dialog.dismiss()
                if (deliver && !activity.isDestroyed && !activity.isFinishing && available()) {
                    result.fold(done) { toast((it as? UpdateFailure)?.messageId ?: R.string.update_download_error) }
                } else if (result.isSuccess && result.getOrNull() is File) {
                    (result.getOrNull() as File).delete()
                }
            }
        }
        synchronized(lock) { op.worker = worker; if (op.cancelled) worker.interrupt() }
        worker.start()
    }

    private fun fetch(op: Operation, url: String, out: OutputStream, limit: Int, progress: Boolean = false) {
        ensureActive(op)
        val connection = URL(url).openConnection() as HttpsURLConnection
        synchronized(lock) {
            ensureActive(op)
            op.connection = connection
        }
        try {
            connection.connectTimeout = 10000
            connection.readTimeout = 20000
            connection.setRequestProperty("User-Agent","PlainSIP")
            check(connection.responseCode == 200 && connection.url.protocol == "https")
            val length = connection.contentLengthLong
            check(length <= limit)
            connection.inputStream.buffered().use { input ->
                val buffer = ByteArray(16384)
                var total = 0
                var lastPercent = -1
                while (true) {
                    ensureActive(op)
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    check(total <= limit)
                    out.write(buffer,0,n)
                    val percent = if (length > 0) (total * 100L / length).toInt().coerceAtMost(100) else -1
                    if (progress && length > 0 && percent != lastPercent) {
                        lastPercent = percent
                        val count = total
                        activity.runOnUiThread {
                            if (!op.cancelled && active === op) {
                                op.progress.isIndeterminate = false
                                op.progress.progress = percent
                                op.message.text = activity.getString(R.string.download_progress,
                                    count / 1048576.0, length / 1048576.0)
                            }
                        }
                    }
                }
                ensureActive(op)
            }
        } finally {
            synchronized(lock) { if (op.connection === connection) op.connection = null }
            connection.disconnect()
        }
    }

    private fun read(op: Operation, url: String) = ByteArrayOutputStream().apply {
        fetch(op,url,this,1024*1024)
    }.toString("UTF-8")

    private inline fun <T> classify(id: Int, work: () -> T): T = try { work() }
        catch (e: Exception) { throw UpdateFailure(id,e) }

    fun check() {
        task(R.string.checking,work = { op ->
            val body = classify(R.string.update_network_error) {
                read(op,"https://api.github.com/repos/mfreceiver/PlainSIP/releases/latest")
            }
            classify(R.string.update_metadata_error) {
                val info = JSONObject(body)
                require(!info.getBoolean("draft") && !info.getBoolean("prerelease"))
                val tag = info.getString("tag_name")
                val newer = Release.newer(tag,checkNotNull(installed.versionName))
                Triple(tag,newer,info.optString("body"))
            }
        }) { (tag,newer,notes) ->
            val versions = activity.getString(R.string.latest_version,tag,installed.versionName)
            val compatible = "arm64-v8a" in Build.SUPPORTED_ABIS
            val message = when {
                !newer -> activity.getString(R.string.current_version)
                !compatible -> activity.getString(R.string.unsupported_abi)
                else -> notes
            }
            val dialog = AlertDialog.Builder(activity).setTitle(R.string.check_updates)
                .setMessage(listOf(versions,message).filter { it.isNotBlank() }.joinToString("\n\n"))
            if (newer && compatible) {
                dialog.setNegativeButton(R.string.cancel,null)
                    .setPositiveButton(R.string.download) { _,_ -> download(tag) }
            } else dialog.setPositiveButton(R.string.close,null)
            GlassDialogs.show(dialog.create(), if (newer && compatible) DialogMotion.STANDARD else DialogMotion.COMPACT)
        }
    }

    private fun download(tag: String) {
        task(R.string.downloading,download = true,work = { op ->
            val base = "https://github.com/mfreceiver/PlainSIP/releases/download/$tag/"
            val name = Release.asset(tag,Build.SUPPORTED_ABIS.toList())
            val sums = classify(R.string.update_download_error) { read(op,base+"SHA256SUMS") }
            val expected = classify(R.string.update_integrity_error) { Release.checksum(sums,name) }
            val dir = File(activity.cacheDir,"updates").apply { mkdirs() }
            dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
            val file = File.createTempFile("update-",".apk",dir)
            try {
                synchronized(lock) { op.partial = file; ensureActive(op) }
                val digest = MessageDigest.getInstance("SHA-256")
                classify(R.string.update_download_error) {
                    java.security.DigestOutputStream(file.outputStream(),digest).use { fetch(op,base+name,it,64*1024*1024,true) }
                }
                classify(R.string.update_integrity_error) {
                    require(digest.digest().joinToString("") { "%02x".format(it) } == expected)
                    val apk = checkNotNull(pm.getPackageArchiveInfo(file.path,PackageManager.GET_SIGNING_CERTIFICATES))
                    require(apk.packageName == installed.packageName && apk.versionName == tag.drop(1))
                    require(apk.longVersionCode > installed.longVersionCode)
                    val signers = checkNotNull(installed.signingInfo).apkContentsSigners
                    require(signers.isNotEmpty() && signers.contentEquals(checkNotNull(apk.signingInfo).apkContentsSigners))
                }
                ensureActive(op)
                file
            } catch (e: Exception) { file.delete(); throw e }
        }) { file ->
            val dialog = AlertDialog.Builder(activity).setTitle("PlainSIP $tag").setMessage(R.string.verified)
                .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.install,null).create()
            GlassDialogs.show(dialog, DialogMotion.STANDARD)
            synchronized(lock) { confirmation = dialog; confirmedFile = file }
            dialog.setOnDismissListener {
                val cleanup = synchronized(lock) {
                    if (confirmation === dialog) {
                        confirmation = null
                        confirmedFile.also { confirmedFile = null }
                    } else null
                }
                cleanup?.delete()
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (activity.isDestroyed || activity.isFinishing || !available() || !file.isFile) {
                    cancel()
                    return@setOnClickListener
                }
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
                        synchronized(lock) { if (confirmation === dialog) confirmedFile = null }
                        dialog.dismiss()
                    }
                }.onFailure { toast(R.string.update_installer_error) }
            }
        }
    }
}
