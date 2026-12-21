package lo.cafe.winston.ui.settings.themes

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.settings.SettingsRepository
import lo.cafe.winston.data.theme.ThemeBG
import lo.cafe.winston.data.theme.WinstonTheme
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.settings.updateSettings
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Edits a value through a transform applied to the latest stored copy (so quick edits never overwrite each other). */
typealias Edit<T> = ((T) -> T) -> Unit

/** Narrows an [Edit] to a part of the value, e.g. `editTheme.focus({ it.posts }) { t, v -> t.copy(posts = v) }`. */
fun <A, B> Edit<A>.focus(get: (A) -> B, set: (A, B) -> A): Edit<B> {
    val parent = this
    return { transform -> parent.invoke { a -> set(a, transform(get(a))) } }
}

/** The user's themes (`themesPresets`) and the selected one. */
object ThemePresets {
    fun find(id: String?): WinstonTheme? = when (id) {
        null -> null
        WinstonTheme.DEFAULT_ID -> WinstonTheme.Default
        else -> appContainer.settings.current.themes.themesPresets.firstOrNull { it.id == id }
    }

    fun add(theme: WinstonTheme) = updateSettings { s ->
        val presets = s.themes.themesPresets
        // Imported files may reuse an id (or be the default theme): give them their own.
        val safe = if (theme.isDefault || presets.any { it.id == theme.id }) theme.copy(id = UUID.randomUUID().toString()) else theme
        s.copy(themes = s.themes.copy(themesPresets = presets + safe))
    }

    fun update(id: String, transform: (WinstonTheme) -> WinstonTheme) = updateSettings { s ->
        s.copy(themes = s.themes.copy(themesPresets = s.themes.themesPresets.map { if (it.id == id) transform(it).copy(id = id) else it }))
    }

    fun delete(id: String) = updateSettings { s ->
        s.copy(
            themes = s.themes.copy(
                themesPresets = s.themes.themesPresets.filterNot { it.id == id },
                selectedThemeID = if (s.themes.selectedThemeID == id) WinstonTheme.DEFAULT_ID else s.themes.selectedThemeID,
            ),
        )
    }

    fun select(id: String) = updateSettings { s -> s.copy(themes = s.themes.copy(selectedThemeID = id)) }

    fun edit(id: String): Edit<WinstonTheme> = { transform -> update(id, transform) }
}

class ThemeImportException(message: String) : IOException(message)

/**
 * Theme files, compatible with Winston for iOS: a `.winston` file is a zip holding `theme.json` (the theme, with a
 * new id) and the background images it uses, all at the root. Plain JSON theme files are accepted too.
 */
object ThemeFiles {
    private const val THEME_JSON = "theme.json"
    private const val MAX_ENTRY_BYTES = 25L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 60L * 1024 * 1024

    /** Where imported theme images are kept (iOS keeps them in Documents). */
    fun imagesDir(context: Context): File = File(context.filesDir, "theme-images")

    fun fileName(theme: WinstonTheme, asJson: Boolean = false): String {
        val name = theme.metadata.name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifBlank { "Untitled" }
        return if (asJson) "$name-Theme.json" else "$name-Theme.winston"
    }

    /** The theme as exported (iOS exports a duplicate, so the file carries a new id). */
    private fun exportedJson(theme: WinstonTheme): String =
        SettingsRepository.json.encodeToString(WinstonTheme.serializer(), theme.duplicate())

    /** Writes [theme] to [uri] as a plain `theme.json` (no images). */
    fun exportJson(context: Context, theme: WinstonTheme, uri: Uri) {
        val output = context.contentResolver.openOutputStream(uri, "w") ?: throw IOException("Couldn't open the file")
        output.use { it.write(exportedJson(theme).encodeToByteArray()) }
    }

    private fun imageNames(theme: WinstonTheme): Set<String> =
        listOf(theme.postLinks.bg, theme.posts.bg, theme.lists.bg)
            .filterIsInstance<ThemeBG.Img>()
            .flatMap { listOf(it.img.light, it.img.dark) }
            .filter { it.isNotBlank() && it != "winstonNoBG" && !it.contains('/') }
            .toSet()

    /** Writes [theme] to [uri] as a `.winston` file. */
    fun export(context: Context, theme: WinstonTheme, uri: Uri) {
        val json = exportedJson(theme)
        val output = context.contentResolver.openOutputStream(uri, "w") ?: throw IOException("Couldn't open the file")
        output.use { stream ->
            ZipOutputStream(stream).use { zip ->
                imageNames(theme).forEach { name ->
                    val file = File(imagesDir(context), name)
                    if (file.isFile) {
                        zip.putNextEntry(ZipEntry(name))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                zip.putNextEntry(ZipEntry(THEME_JSON))
                zip.write(json.encodeToByteArray())
                zip.closeEntry()
            }
        }
    }

    /** Reads a theme file (zip or JSON) and stores its images. The theme isn't added to the presets. */
    fun read(context: Context, uri: Uri): WinstonTheme {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readLimited(MAX_TOTAL_BYTES) }
            ?: throw IOException("Couldn't open the file")
        val isZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        val files = if (isZip) unzip(bytes) else mapOf(THEME_JSON to bytes)
        val raw = files[THEME_JSON] ?: throw ThemeImportException("This file doesn't contain a Winston theme.")
        val element = runCatching { SettingsRepository.json.parseToJsonElement(raw.decodeToString()) }.getOrNull()
        if (element !is JsonObject || "metadata" !in element) throw ThemeImportException("This file isn't a Winston theme.")
        val theme = runCatching { SettingsRepository.json.decodeFromJsonElement(WinstonTheme.serializer(), element) }
            .getOrElse { throw ThemeImportException("This theme is damaged and can't be imported.") }
        val wanted = imageNames(theme)
        if (wanted.isNotEmpty()) {
            val dir = imagesDir(context).apply { mkdirs() }
            files.filterKeys { it in wanted }.forEach { (name, data) -> File(dir, name).writeBytes(data) }
        }
        return theme
    }

    /** Root-level files of a zip, by file name (folders are flattened, like iOS does when it unzips). */
    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val files = mutableMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                if (entry.isDirectory || name.isBlank() || name.startsWith(".") || entry.name.startsWith("__MACOSX")) continue
                val data = zip.readLimited(MAX_ENTRY_BYTES)
                total += data.size
                if (total > MAX_TOTAL_BYTES) throw ThemeImportException("This theme file is too big.")
                files[name] = data
            }
        }
        return files
    }

    private fun java.io.InputStream.readLimited(limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var read = 0L
        while (true) {
            val n = this.read(buffer)
            if (n < 0) break
            read += n
            if (read > limit) throw ThemeImportException("This theme file is too big.")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}

/**
 * Returns a function that asks where to save a theme and exports it there: a `.winston` file (opens in Winston for
 * iOS and Android), or with [asJson] a plain `theme.json`.
 */
@Composable
fun rememberThemeExporter(asJson: Boolean = false): (WinstonTheme) -> Unit {
    val context = LocalContext.current.applicationContext
    val appUi = LocalAppUi.current
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    val mime = if (asJson) "application/json" else "application/octet-stream"
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val theme = ThemePresets.find(pendingId)
        pendingId = null
        if (uri == null || theme == null) return@rememberLauncherForActivityResult
        appContainer.scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { if (asJson) ThemeFiles.exportJson(context, theme, uri) else ThemeFiles.export(context, theme, uri) }
            }
            appUi.message(if (result.isSuccess) "Theme exported" else "Couldn't export the theme")
        }
    }
    return remember(launcher) {
        { theme ->
            pendingId = theme.id
            launcher.launch(ThemeFiles.fileName(theme, asJson))
        }
    }
}

/** Returns a function that opens a theme file (`.winston`, zip or JSON) and adds it to the themes. */
@Composable
fun rememberThemeImporter(): () -> Unit {
    val context = LocalContext.current.applicationContext
    val appUi = LocalAppUi.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        appContainer.scope.launch {
            withContext(Dispatchers.IO) { runCatching { ThemeFiles.read(context, uri) } }
                .onSuccess { theme ->
                    ThemePresets.add(theme)
                    appUi.message("\"${theme.metadata.name}\" was imported. Turn it on in the themes list.", long = true)
                }
                .onFailure { e ->
                    appUi.message((e as? ThemeImportException)?.message ?: "Couldn't import this theme.", long = true)
                }
        }
    }
    return remember(launcher) { { launcher.launch(arrayOf("*/*")) } }
}
