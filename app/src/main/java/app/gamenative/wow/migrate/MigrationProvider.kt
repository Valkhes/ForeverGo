package app.gamenative.wow.migrate

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import app.gamenative.BuildConfig
import app.gamenative.wow.LoginVault
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Read-only settings export for the renamed app. The manifest permission is signature-level;
 * [requireCaller] also requires that exact package and a matching signature.
 * Login bytes stay in the returned Binder bundle and are never written or logged.
 * `complete` is false when a profile was skipped or a file could not be read, so a partial
 * export is not mistaken for the whole save. `profileNames` lists every regular file.
 */
class MigrationProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = context ?: throw SecurityException("migration denied")
        requireCaller(context)
        if (method != METHOD) throw IllegalArgumentException()
        return export(context)
    }

    override fun call(authority: String, method: String, arg: String?, extras: Bundle?): Bundle = call(method, arg, extras)

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor = throw UnsupportedOperationException()

    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    override fun getType(uri: Uri): String? = null

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = throw UnsupportedOperationException()

    @Suppress("DEPRECATION")
    private fun requireCaller(context: Context) {
        val caller = callingPackage
        if (caller != BuildConfig.NEW_PACKAGE) throw SecurityException("migration denied")
        val signaturesMatch = context.packageManager.checkSignatures(caller, context.packageName) == PackageManager.SIGNATURE_MATCH
        if (!signaturesMatch) throw SecurityException("migration denied")
    }

    private fun export(context: Context): Bundle {
        val state = ExportState()
        val prefs = prefs(context, state)
        val datastore = datastore(context, state)
        val profiles = profiles(context, state)
        // Binder's buffer is about 1 MiB. Dropping profiles keeps prefs, datastore, and login deliverable.
        if (state.payload > MAX_EXPORT_BYTES) state.complete = false
        val out = Bundle()
        out.putInt("version", 1)
        out.putBoolean("complete", state.complete)
        out.putBundle("prefs", prefs)
        out.putBundle("datastore", datastore)
        if (state.payload <= MAX_EXPORT_BYTES) out.putBundle("profiles", profiles)
        out.putStringArrayList("profileNames", state.profileNames)
        login(context)?.let { out.putBundle("login", it) }
        return out
    }

    private fun prefs(context: Context, state: ExportState): Bundle {
        val out = Bundle()
        for (name in PREFS) {
            val values = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            out.putBundle(name, typed(values))
            for ((key, value) in values) state.payload += sizeOf(key, value)
        }
        return out
    }

    private fun sizeOf(key: String, value: Any?): Long = when (value) {
        is String -> key.length.toLong() + value.length
        is Int, is Long, is Float, is Boolean -> key.length + 8L
        is Set<*> -> key.length + value.sumOf { (it as? String)?.length?.toLong() ?: 0L }
        else -> 0L
    }

    private fun typed(values: Map<String, *>): Bundle {
        val out = Bundle()
        for ((key, value) in values) out.putTyped(key, value)
        return out
    }

    // .all is only these types. Ignore anything else so one odd value can't fail the export.
    private fun Bundle.putTyped(key: String, value: Any?) {
        when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
            is Boolean -> putBoolean(key, value)
            is Set<*> -> putStringArrayList(key, ArrayList(value.filterIsInstance<String>()))
        }
    }

    private fun datastore(context: Context, state: ExportState): Bundle {
        val out = Bundle()
        val dir = File(context.filesDir, "datastore")
        for (name in DATASTORES) {
            val file = File(dir, name)
            if (!file.isFile) continue
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes == null) state.complete = false
            if (bytes == null) continue
            state.payload += bytes.size
            out.putByteArray(name, bytes)
        }
        return out
    }

    // A symlink can point outside profiles/. Skipping it, a bad name, or the cap is an incomplete export.
    private fun profiles(context: Context, state: ExportState): Bundle {
        val out = Bundle()
        val files = File(context.filesDir, "profiles").listFiles().orEmpty().sortedBy { it.name }
        var total = 0L
        for (file in files) {
            val regular = runCatching { Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrNull()
            if (regular == null) state.complete = false
            if (regular == null) continue
            if (!regular) {
                val link = runCatching { Files.isSymbolicLink(file.toPath()) }.getOrNull()
                if (link == null || link) state.complete = false
                continue
            }
            state.profileNames.add(file.name)
            if (!PROFILE_NAME.matches(file.name)) state.complete = false
            if (!PROFILE_NAME.matches(file.name)) continue
            val size = runCatching { file.length() }.getOrNull()
            if (size == null || total + size > MAX_PROFILE_BYTES) state.complete = false
            if (size == null || total + size > MAX_PROFILE_BYTES) continue
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes == null || total + bytes.size > MAX_PROFILE_BYTES) state.complete = false
            if (bytes == null || total + bytes.size > MAX_PROFILE_BYTES) continue
            total += bytes.size
            state.payload += bytes.size
            out.putByteArray(file.name, bytes)
        }
        return out
    }

    private fun login(context: Context): Bundle? {
        val (email, password) = LoginVault(context).load() ?: return null
        return Bundle().apply {
            putString("email", email)
            putString("password", password)
        }
    }

    private class ExportState {
        var complete = true
        var payload = 0L
        val profileNames = ArrayList<String>()
    }

    private companion object {
        const val METHOD = "export_v1"
        const val MAX_PROFILE_BYTES = 512L * 1024
        const val MAX_EXPORT_BYTES = 700L * 1024
        val PREFS = listOf(
            "wow_settings",
            "wow_forever",
            "wow_installs",
            "battle_net_login",
            "battle_net_browser_login",
        )
        val DATASTORES = listOf(
            "PluviaPreferences.preferences_pb",
            "WinlatorPreferences.preferences_pb",
        )
        val PROFILE_NAME = Regex("[A-Za-z0-9._-]+")
    }
}
