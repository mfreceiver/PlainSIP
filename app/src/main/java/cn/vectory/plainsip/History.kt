package cn.vectory.plainsip

import androidx.core.content.edit
import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Entry(val id: String, val time: Long, val title: String, val number: String,
                 val pickup: Boolean, val seconds: Long = 0, val result: String = "interrupted",
                 val favorite: Boolean = false, val note: String = "")

internal val storageLimits = (0..100 step 20).toList()
internal fun storageLimitFor(saved: Int) = storageLimits.first { it >= saved.coerceIn(0,100) }

class History(context: Context) {
    private val prefs = context.getSharedPreferences("calls",Context.MODE_PRIVATE)
    private val folder = File(context.noBackupFilesDir,"audio")
    val automatic get() = prefs.getBoolean("automatic",false)
    val hours get() = prefs.getInt("hours",72)
    val maxMB get() = storageLimitFor(prefs.getInt("maxMB",0))
    @Synchronized fun configure(enabled: Boolean, hours: Int, maxMB: Int) {
        require(hours in listOf(0,24,48,72) && maxMB in storageLimits)
        prefs.edit {
            putBoolean("automatic",enabled).putInt("hours",hours)
            putInt("maxMB",maxMB)
        }
    }

    fun begin(title: String, number: String, pickup: Boolean) =
        Entry(UUID.randomUUID().toString(),System.currentTimeMillis(),title,number,pickup).also { save(it) }

    @Synchronized fun save(e: Entry) {
        val data = JSONObject().put("time",e.time).put("title",e.title).put("number",e.number)
            .put("pickup",e.pickup).put("seconds",e.seconds).put("result",e.result)
        data.put("favorite",e.favorite).put("note",e.note)
        prefs.edit { putString(e.id,data.toString()) }
    }

    fun entries() = prefs.all.mapNotNull { (key,value) ->
        if (value !is String) return@mapNotNull null
        val data = JSONObject(value)
        Entry(key,data.getLong("time"),data.getString("title"),data.getString("number"),
            data.getBoolean("pickup"),data.getLong("seconds"),when (val result = data.getString("result")) {
                "已连接","已接通" -> "connected"
                "通话中断" -> "interrupted"
                "已取消" -> "cancelled"
                "未接通" -> "unanswered"
                else -> result
            },
            data.optBoolean("favorite"),data.optString("note",""))
    }.sortedByDescending { it.time }

    private fun wav(e: Entry) = File(folder,"${e.id}.wav")
    fun file(e: Entry): File = File(folder,"${e.id}.m4a").takeIf { it.isFile } ?: wav(e)
    private fun prepare(e: Entry): File? {
        if (!folder.isDirectory && !folder.mkdirs()) return null
        return wav(e)
    }

    // Serialise cold-start migration and call completion. Never block dialing on a long recording.
    companion object {
        private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        @Volatile private var capturing: File? = null
    }
    fun capture(e: Entry): File? = prepare(e).also { capturing = it }
    fun finishCapture(source: File, done: (Boolean) -> Unit) {
        capturing = null
        if (source.length() <= 44) { source.delete(); return }
        worker.execute {
            val ok = convert(source)
            prune()
            done(ok)
        }
    }
    @Synchronized private fun prune(ageOnly: Boolean = false): Int {
        val favorites = entries().filter { it.favorite }.mapTo(mutableSetOf()) { it.id }
        return pruneRecordings(folder,capturing,hours=hours,
            maxMB=if (ageOnly) 0 else maxMB, favorites=favorites)
    }
    fun maintain(changed: () -> Unit) {
        worker.execute {
            val removed = prune(ageOnly=true)
            var migrated = false
            folder.listFiles()?.forEach { file ->
                if (file.extension == "part") file.delete()
                if (file != capturing && file.extension == "wav" && file.length() > 44) {
                    if (convert(file)) migrated = true
                }
            }
            if (prune() > 0 || removed > 0 || migrated) changed()
        }
    }
    private fun convert(source: File): Boolean {
        val target = File(folder,source.nameWithoutExtension+".m4a")
        if (!source.exists()) return true
        if (target.exists()) return runCatching { verifyAac(target); source.delete() }.getOrDefault(false)
        val temp = File(folder,source.nameWithoutExtension+".part")
        val stamp = source.lastModified()
        return try {
            encodeAac(source,temp)
            check(stamp > 0 && temp.setLastModified(stamp))
            synchronized(this) {
                // A user may have deleted this recording while it was being encoded.
                if (!source.exists()) return true
                check(temp.renameTo(target))
                source.delete()
            }
        } catch (e: Exception) {
            android.util.Log.w("PlainSIP","AAC conversion failed: ${e.javaClass.simpleName}")
            false
        } finally {
            temp.delete()
        }
    }
    @Synchronized fun deleteAudio(e: Entry): Boolean {
        val raw = wav(e)
        val encoded = File(folder,"${e.id}.m4a")
        return (!raw.exists() || raw.delete()) && (!encoded.exists() || encoded.delete())
    }
    fun delete(e: Entry): Boolean {
        if (!deleteAudio(e)) return false
        prefs.edit { remove(e.id) }
        return true
    }
}

// Zero disables that limit. Favorites count toward usage but are never eviction candidates.
internal fun pruneRecordings(folder: File, active: File?, now: Long = System.currentTimeMillis(),
                             hours: Int = 72, maxMB: Int = 0, favorites: Set<String> = emptySet()): Int {
    val files = folder.listFiles()?.filter {
        it != active && it.isFile && (it.extension == "wav" || it.extension == "m4a")
    } ?: return 0
    val cutoff = now - java.util.concurrent.TimeUnit.HOURS.toMillis(hours.toLong())
    val limit = maxMB * 1_000_000L
    var total = files.sumOf { it.length() }
    var removed = 0
    for (file in files.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })) {
        if (file.nameWithoutExtension in favorites) continue
        val expired = hours > 0 && file.lastModified() in 1L until cutoff
        if (!expired && (limit == 0L || total <= limit)) continue
        val bytes = file.length()
        if (file.delete()) {
            total -= bytes
            removed++
        }
    }
    return removed
}
