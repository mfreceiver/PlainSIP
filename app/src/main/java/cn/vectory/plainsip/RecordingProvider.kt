package cn.vectory.plainsip

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat

/** Read-only grants for a single recording. No directory listing or shared storage copies. */
class RecordingProvider : ContentProvider() {
    companion object {
        private const val SHARED_DIR = "shared"
        private const val MAX_SHARED_FILES = 10
        private const val MAX_SHARED_AGE_MS = 24L * 60L * 60L * 1000L
        private val SNAPSHOT_PATTERN = Regex("[0-9a-f-]{36}_[0-9]{8}-[0-9]{6}\\.(wav|m4a)")

        fun share(context: Context, id: String): Intent {
            val dir = File(context.cacheDir,SHARED_DIR).apply { mkdirs() }
            val snapshot = copyStableSnapshot(context,id,dir)
            pruneSnapshots(dir,snapshot)
            val uri = Uri.Builder().scheme("content").authority("${context.packageName}.recordings")
                .appendPath(snapshot.name).build()
            val send = Intent(Intent.ACTION_SEND).apply {
                type = context.contentResolver.getType(uri) ?: "audio/*"
                putExtra(Intent.EXTRA_STREAM,uri)
                clipData = android.content.ClipData.newUri(context.contentResolver,context.getString(R.string.recording),uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return Intent.createChooser(send,context.getString(R.string.share))
        }
        private fun copyStableSnapshot(context: Context, id: String, dir: File): File {
            repeat(2) {
                var temp: File? = null
                try {
                    val source = resolveForShare(context,id)
                    if (source.length() <= 44L) throw FileNotFoundException()
                    val ext = source.extension
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(Date(source.lastModified()))
                    val token = UUID.randomUUID().toString()
                    temp = File(dir,"$token.part")
                    val target = File(dir,"${token}_$stamp.$ext")
                    source.copyTo(temp,overwrite=true)
                    if (temp.length() <= 44L) throw FileNotFoundException()
                    if (!temp.renameTo(target)) throw FileNotFoundException()
                    target.setLastModified(System.currentTimeMillis())
                    return target
                } catch (_: FileNotFoundException) {
                    temp?.delete()
                }
            }
            throw FileNotFoundException()
        }
        private fun pruneSnapshots(dir: File, keep: File) {
            val cutoff = System.currentTimeMillis() - MAX_SHARED_AGE_MS
            dir.listFiles()?.filter { it.isFile && it.extension == "part" }?.forEach {
                if (it.lastModified() < cutoff) it.delete()
            }
            val others = dir.listFiles()?.filter { it.isFile && it != keep && SNAPSHOT_PATTERN.matches(it.name) }
                ?.sortedByDescending { it.lastModified() }.orEmpty()
            others.forEachIndexed { index, file ->
                if (index >= MAX_SHARED_FILES - 1 || file.lastModified() < cutoff) file.delete()
            }
        }
        private fun validateId(id: String) {
            if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) throw FileNotFoundException()
        }
        private fun resolveForShare(context: Context, id: String): File {
            validateId(id)
            val folder = File(context.noBackupFilesDir,"audio")
            return listOf("m4a","wav").map { File(folder,"$id.$it") }.firstOrNull { it.isFile }
                ?: throw FileNotFoundException()
        }
    }
    private fun resolve(uri: Uri): File {
        val name = uri.pathSegments.singleOrNull() ?: throw FileNotFoundException()
        if (!SNAPSHOT_PATTERN.matches(name)) throw FileNotFoundException()
        validateId(name.substringBefore('_'))
        return File(File(requireNotNull(context).cacheDir,SHARED_DIR),name)
            .takeIf { it.isFile } ?: throw FileNotFoundException()
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = runCatching {
        if (resolve(uri).extension == "m4a") "audio/mp4" else "audio/wav"
    }.getOrNull()
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor? {
        val file = runCatching { resolve(uri) }.getOrNull() ?: return null
        val fields = arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        val columns = (projection ?: fields).filter { it in fields }.toTypedArray()
        val display = "Call-${file.name.substringAfter('_')}"
        return MatrixCursor(columns).apply {
            addRow(columns.map { if (it == OpenableColumns.SIZE) file.length() else display })
        }
    }
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
