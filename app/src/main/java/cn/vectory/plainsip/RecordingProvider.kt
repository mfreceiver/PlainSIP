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

/** Read-only grants for a single recording. No directory listing or shared storage copies. */
class RecordingProvider : ContentProvider() {
    companion object {
        fun share(context: Context, id: String): Intent {
            val uri = Uri.Builder().scheme("content").authority("${context.packageName}.recordings")
                .appendPath(id).build()
            val send = Intent(Intent.ACTION_SEND).apply {
                type = context.contentResolver.getType(uri) ?: "audio/*"
                putExtra(Intent.EXTRA_STREAM,uri)
                clipData = android.content.ClipData.newUri(context.contentResolver,context.getString(R.string.recording),uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return Intent.createChooser(send,context.getString(R.string.share))
        }
    }
    private fun resolve(uri: Uri): File {
        val id = uri.pathSegments.singleOrNull() ?: throw FileNotFoundException()
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) throw FileNotFoundException()
        val folder = File(requireNotNull(context).noBackupFilesDir,"audio")
        return listOf("m4a","wav").map { File(folder,"$id.$it") }.firstOrNull { it.isFile }
            ?: throw FileNotFoundException()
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
        return MatrixCursor(columns).apply {
            addRow(columns.map { if (it == OpenableColumns.SIZE) file.length() else "Call-${file.lastModified()}.${file.extension}" })
        }
    }
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
