herepackage com.boosterpack.titan

import android.content.Context
import android.net.Uri
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import org.json.JSONObject
import java.io.File

/** Plain, human-readable JSON persistence. No encryption, signatures, or anti-tamper checks. */
class SaveManager(private val context: Context) {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    val saveFile: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "BoosterPackTitan_Save.json")

    private fun encode(state: GameState): String =
        gson.toJson(JsonParser.parseString(state.toJson().toString()))

    private fun decode(raw: String): GameState {
        JsonParser.parseString(raw).asJsonObject
        return GameState.fromJson(JSONObject(raw))
    }

    fun save(state: GameState): Boolean {
        return try {
            val destination = saveFile
            destination.parentFile?.mkdirs()
            val temporary = File(destination.parentFile ?: context.filesDir, "${destination.name}.tmp")
            temporary.writeText(encode(state), Charsets.UTF_8)
            if (destination.exists() && !destination.delete()) {
                temporary.delete()
                false
            } else {
                if (!temporary.renameTo(destination)) {
                    destination.writeText(temporary.readText(Charsets.UTF_8), Charsets.UTF_8)
                    temporary.delete()
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun load(): GameState {
        return try {
            if (saveFile.exists()) decode(saveFile.readText(Charsets.UTF_8)) else GameState()
        } catch (_: Exception) {
            GameState()
        }
    }

    fun exportToUri(uri: Uri, state: GameState): Boolean {
        return try {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
            if (stream == null) false else {
                stream.bufferedWriter(Charsets.UTF_8).use { it.write(encode(state)) }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun importFromUri(uri: Uri): GameState? {
        return try {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream == null) null else {
                val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                decode(raw)
            }
        } catch (_: Exception) {
            null
        }
    }
}
