package fr.soaresden.diallo.wear

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.zip.GZIPInputStream

/** Ce que le téléphone envoie : contacts (pour le T9) et derniers appels. Gardé dans un fichier pour s'ouvrir hors connexion. */
object Store {
    const val DATA = "/diallo/data"
    const val CALL = "/diallo/call"
    const val SYNC = "/diallo/sync"

    class Contact(val name: String, val number: String, val label: String, val calls: Int, val fav: Boolean) {
        val t9: String = t9Of(name)
        val digits: String = number.filter { it.isDigit() }
    }
    class Call(val name: String, val number: String, val type: Int, val date: Long) {
        val display get() = name.ifBlank { number.ifBlank { "?" } }
        val missed get() = type == 3 || type == 5
    }

    val contacts = mutableStateOf<List<Contact>>(emptyList())
    val recents = mutableStateOf<List<Call>>(emptyList())
    val loaded = mutableStateOf(false)

    private fun file(ctx: Context) = File(ctx.filesDir, "data.json.gz")

    /** Fichier gardé de la dernière synchro (ouverture instantanée). */
    fun ensureLoaded(ctx: Context) {
        if (loaded.value) return
        try { file(ctx).takeIf { it.exists() }?.readBytes()?.let { parse(it) } } catch (_: Throwable) { }
    }

    fun save(ctx: Context, gz: ByteArray) {
        try { file(ctx).writeBytes(gz) } catch (_: Throwable) { }
        parse(gz)
        try {
            ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, MissedComplication::class.java)).requestUpdateAll()
        } catch (_: Throwable) { }
    }

    private fun parse(gz: ByteArray) {
        val o = JSONObject(GZIPInputStream(gz.inputStream()).use { String(it.readBytes()) })
        val cs = o.optJSONArray("contacts")
        contacts.value = (0 until (cs?.length() ?: 0)).map { i ->
            val c = cs!!.getJSONObject(i)
            Contact(c.optString("n"), c.optString("p"), c.optString("l"), c.optInt("c"), c.optBoolean("f"))
        }
        val rs = o.optJSONArray("recents")
        recents.value = (0 until (rs?.length() ?: 0)).map { i ->
            val r = rs!!.getJSONObject(i)
            Call(r.optString("n"), r.optString("p"), r.optInt("t"), r.optLong("d"))
        }
        loaded.value = true
    }

    /** Lit la dernière donnée envoyée par le téléphone (au lancement), puis lui demande une mise à jour. */
    fun fetch(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            try {
                val items = Tasks.await(Wearable.getDataClient(app).getDataItems(Uri.parse("wear://*$DATA")))
                var best: Pair<Long, Asset>? = null
                items.forEach { item ->
                    val m = DataMapItem.fromDataItem(item).dataMap
                    val a = m.getAsset("data") ?: return@forEach
                    if (best == null || m.getLong("ts") > best!!.first) best = m.getLong("ts") to a
                }
                items.release()
                best?.let { (_, a) -> readAsset(app, a)?.let { save(app, it) } }
            } catch (_: Throwable) { }
            // la version de l'appli montre : le téléphone sait si elle est à jour
            val ver = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
            sendToPhone(app, SYNC, ver.toByteArray())
        }.start()
    }

    fun readAsset(ctx: Context, a: Asset): ByteArray? = try {
        Tasks.await(Wearable.getDataClient(ctx).getFdForAsset(a)).inputStream.use { it.readBytes() }
    } catch (_: Throwable) { null }

    /** Envoie un message au téléphone ; false si aucun téléphone n'est connecté. */
    fun sendToPhone(ctx: Context, path: String, data: ByteArray): Boolean = try {
        val nodes = Tasks.await(Wearable.getNodeClient(ctx).connectedNodes)
        nodes.forEach { n -> Tasks.await(Wearable.getMessageClient(ctx).sendMessage(n.id, path, data)) }
        nodes.isNotEmpty()
    } catch (_: Throwable) { false }

    /* ---------- appels manqués pas encore vus (complication) ---------- */
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("wear", Context.MODE_PRIVATE)
    fun markSeen(ctx: Context) {
        prefs(ctx).edit().putLong("seen", System.currentTimeMillis()).apply()
        try { ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, MissedComplication::class.java)).requestUpdateAll() } catch (_: Throwable) { }
    }
    fun unseenMissed(ctx: Context): Int {
        val seen = prefs(ctx).getLong("seen", 0)
        return recents.value.count { it.missed && it.date > seen }
    }

    /* ---------- T9, comme sur le clavier du téléphone ---------- */
    fun t9Of(name: String): String {
        val clean = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").uppercase()
        return buildString {
            for (ch in clean) append(when (ch) {
                in 'A'..'C' -> '2'; in 'D'..'F' -> '3'; in 'G'..'I' -> '4'; in 'J'..'L' -> '5'
                in 'M'..'O' -> '6'; in 'P'..'S' -> '7'; in 'T'..'V' -> '8'; in 'W'..'Z' -> '9'
                else -> ' '
            })
        }
    }

    /** Favoris puis contacts les plus appelés (clavier vide). */
    fun top(): List<Contact> = contacts.value.filter { it.fav || it.calls > 0 }
        .sortedWith(compareByDescending<Contact> { it.fav }.thenByDescending { it.calls }.thenBy { it.name.lowercase() }).take(30)

    fun match(input: String): List<Contact> {
        val typed = input.filter { it.isDigit() }
        if (typed.isEmpty()) return emptyList()
        return contacts.value.asSequence()
            .filter { it.t9.contains(typed) || it.digits.contains(typed) }
            .map { c -> c to (if (c.t9.split(' ').any { w -> w.startsWith(typed) } || c.digits.startsWith(typed)) 0 else 1) }
            .sortedWith(compareBy<Pair<Contact, Int>> { it.second }.thenByDescending { it.first.calls }.thenBy { it.first.name.lowercase() })
            .map { it.first }.take(40).toList()
    }
}
