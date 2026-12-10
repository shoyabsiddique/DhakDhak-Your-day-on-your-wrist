package site.shoyabsiddique.wristplanner.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One file holding everything the app stores: the data as JSON and the attached records beside it. */
object Backup {
    private const val DATA = "data.json"
    private const val FOLDER = "records/"

    fun records(context: Context) = File(context.filesDir, "records").apply { mkdirs() }

    fun write(context: Context, to: Uri) {
        ZipOutputStream(context.contentResolver.openOutputStream(to, "wt")!!).use { zip ->
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(Store.dump().toString().toByteArray())
            records(context).listFiles().orEmpty().forEach { file ->
                zip.putNextEntry(ZipEntry(FOLDER + file.name))
                file.inputStream().use { it.copyTo(zip) }
            }
        }
    }

    /**
     * Replaces everything with the backup. The whole file is read and checked first, so a wrong or
     * damaged file changes nothing.
     */
    fun restore(context: Context, from: Uri) {
        val staging = File(context.cacheDir, "restore").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            var data: JSONObject? = null
            ZipInputStream(context.contentResolver.openInputStream(from)!!).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == DATA) {
                        data = JSONObject(zip.readBytes().decodeToString())
                    } else if (entry.name.startsWith(FOLDER)) {
                        // Only the last part of the name is used, so an entry cannot point elsewhere.
                        val name = File(entry.name).name
                        if (name.isNotEmpty() && name != "..") File(staging, name).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            Store.load(requireNotNull(data) { "Not a DhakDhak backup" })
            val target = records(context)
            target.listFiles().orEmpty().forEach { it.delete() }
            staging.listFiles().orEmpty().forEach { it.copyTo(File(target, it.name), overwrite = true) }
        } finally {
            staging.deleteRecursively()
        }
    }
}
