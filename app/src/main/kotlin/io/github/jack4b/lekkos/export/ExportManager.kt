package io.github.jack4b.lekkos.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExportFile(val name: String, val mime: String, val content: String) {
    companion object {
        /** Dla .sh i .bat: przy `text/plain` Pobrane dopisałyby rozszerzenie .txt. */
        const val MIME_SCRIPT = "application/octet-stream"
    }
}

/** Wszystkie drogi wyjścia danych z aplikacji. Każdą uruchamia użytkownik, żadna nie używa sieci. */
class ExportManager(private val context: Context) {

    /** Zapis w `Pobrane/LekkOS`. Pliki zostają po odinstalowaniu aplikacji. */
    suspend fun saveToDownloads(files: List<ExportFile>): Unit = withContext(Dispatchers.IO) {
        files.forEach(::save)
    }

    private fun save(file: ExportFile) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, file.mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LekkOS")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Nie można utworzyć pliku w Pobranych")
        try {
            resolver.openOutputStream(uri)?.use { it.write(file.content.toByteArray()) }
                ?: throw IOException("Nie można zapisać pliku")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    suspend fun shareIntent(files: List<ExportFile>): Intent = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "exports").apply {
            deleteRecursively()
            mkdirs()
        }
        val uris = files.map { file ->
            val target = File(directory, file.name).apply { writeText(file.content) }
            FileProvider.getUriForFile(context, "${context.packageName}.files", target)
        }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        send.type = files.map { it.mime }.distinct().singleOrNull() ?: "*/*"
        send.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(send, null)
    }

    fun copyToClipboard(label: String, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Nie można otworzyć pliku")
        stream.use { input ->
            val collected = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                collected.write(buffer, 0, count)
                if (collected.size() > MAX_IMPORT) throw IOException("Plik jest zbyt duży")
            }
            collected.toByteArray().decodeToString()
        }
    }

    private companion object {
        const val MAX_IMPORT = 16 * 1024 * 1024
    }
}
