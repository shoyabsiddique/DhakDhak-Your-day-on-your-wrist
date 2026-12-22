package site.shoyabsiddique.wristplanner.assistant

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException

/**
 * A model that can answer. [file] is null for the online one. [url] points at one fixed version
 * of the file, so [bytes] tells whether it arrived whole.
 */
class Model(val id: String, val name: String, val detail: String, val file: String? = null, val url: String? = null, val bytes: Long = 0)

private const val HUB = "https://huggingface.co/litert-community"

val MODELS = listOf(
    Model(
        "gemma", "Gemma 4 E2B", "On this phone · 2.5 GB · best answers", "gemma-4-E2B-it.litertlm",
        "$HUB/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm",
        2_481_831_936,
    ),
    Model(
        "qwen", "Qwen3 0.6B", "On this phone · 0.6 GB · faster, simpler answers", "Qwen3-0.6B.litertlm",
        "$HUB/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B.litertlm",
        613_722_264,
    ),
    Model("imported", "Imported model", "On this phone · a .litertlm file of your own", "imported.litertlm"),
    Model("gemini", "Gemini online", "Needs internet and your own API key"),
)

sealed interface ModelState {
    data object Missing : ModelState
    data object Ready : ModelState

    /** [percent] is null while the download waits for Wi-Fi or a connection. */
    data class Downloading(val percent: Int?) : ModelState
}

/** The model files, in the app's own folder. They go when the app is uninstalled. */
object Models {
    private fun prefs(context: Context) = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    private fun folder(context: Context) = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }

    fun file(context: Context, model: Model) = File(folder(context), model.file!!)

    /** Downloads land here and are renamed when whole, so half a file is never loaded. */
    private fun partial(context: Context, model: Model) = File(folder(context), "${model.file}.part")

    private fun downloads(context: Context) = context.getSystemService(DownloadManager::class.java)

    fun state(context: Context, model: Model): ModelState {
        if (model.file == null) return ModelState.Missing
        if (file(context, model).exists()) return ModelState.Ready
        val id = prefs(context).getLong("download.${model.id}", -1)
        if (id < 0) return ModelState.Missing
        downloads(context).query(DownloadManager.Query().setFilterById(id))?.use { row ->
            if (row.moveToFirst()) {
                fun long(name: String) = row.getLong(row.getColumnIndexOrThrow(name))
                when (long(DownloadManager.COLUMN_STATUS).toInt()) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        val part = partial(context, model)
                        val whole = part.length() == model.bytes && part.renameTo(file(context, model))
                        forget(context, model)
                        return if (whole) ModelState.Ready else ModelState.Missing
                    }
                    DownloadManager.STATUS_RUNNING ->
                        return ModelState.Downloading((long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / model.bytes).toInt())
                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> return ModelState.Downloading(null)
                }
            }
        }
        forget(context, model)
        return ModelState.Missing
    }

    private fun forget(context: Context, model: Model) {
        prefs(context).edit().remove("download.${model.id}").apply()
    }

    /** Over Wi-Fi only; Android keeps going if the app is closed. */
    fun download(context: Context, model: Model) {
        partial(context, model).delete()
        val request = DownloadManager.Request(Uri.parse(model.url))
            .setTitle("DhakDhak: ${model.name}")
            .setDestinationUri(Uri.fromFile(partial(context, model)))
            .setAllowedOverMetered(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        prefs(context).edit().putLong("download.${model.id}", downloads(context).enqueue(request)).apply()
    }

    /** Stops a download or deletes the file. */
    fun remove(context: Context, model: Model) {
        val id = prefs(context).getLong("download.${model.id}", -1)
        if (id >= 0) downloads(context).remove(id)
        forget(context, model)
        partial(context, model).delete()
        file(context, model).delete()
    }

    /** Copies a file the user picked. Takes a while for a large one, so not for the main thread. */
    fun import(context: Context, from: Uri) {
        val model = MODELS.first { it.id == "imported" }
        val part = partial(context, model)
        try {
            val input = context.contentResolver.openInputStream(from) ?: throw IOException("The file cannot be read")
            input.use { source ->
                part.outputStream().use { source.copyTo(it, 1 shl 20) }
            }
            // Every LiteRT-LM model file starts with its name.
            val start = ByteArray(8)
            part.inputStream().use { it.read(start) }
            if (String(start) != "LITERTLM") throw IOException("That is not a .litertlm model")
            file(context, model).delete()
            if (!part.renameTo(file(context, model))) throw IOException("The file could not be saved")
        } finally {
            part.delete()
        }
    }
}
