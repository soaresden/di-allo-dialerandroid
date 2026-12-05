package fr.soaresden.diallo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.TelecomManager
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/**
 * Montre Wear OS : le téléphone lui envoie les contacts (pour le T9) et les derniers appels,
 * et passe les appels qu'elle demande. La montre ne lit rien elle-même : tout vient d'ici.
 * Sans montre (ou sans services Google), tout ceci ne fait rien.
 */
internal object WearSync {
    const val DATA = "/diallo/data"
    const val CALL = "/diallo/call"
    const val SYNC = "/diallo/sync"
    @Volatile private var last = 0L

    /** Envoie à la montre (au plus une fois par minute, sauf [force]). Ne bloque jamais. */
    fun push(ctx: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - last < 60_000) return
        last = now
        val app = ctx.applicationContext
        Thread {
            try {
                if (app.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return@Thread
                // une montre est-elle là ? (sinon on ne calcule rien)
                val nodes = com.google.android.gms.tasks.Tasks.await(Wearable.getNodeClient(app).connectedNodes)
                if (nodes.isEmpty()) return@Thread
                val d = CallRepository.load(app)
                val fs = FavNumbers.snap(app)
                val contacts = JSONArray()
                d.contacts.distinctBy { keyOf(it.number) }.forEach { c ->
                    contacts.put(JSONObject().put("n", c.display).put("p", c.number).put("l", c.label ?: "")
                        .put("c", c.calls).put("f", fs.isFav(c.number, c.starred || c.groups.contains("⭐ Favoris"))))
                }
                val recents = JSONArray()
                d.calls.take(60).forEach { e ->
                    recents.put(JSONObject().put("n", e.name ?: "").put("p", e.number).put("t", e.type).put("d", e.date).put("s", e.duration))
                }
                val json = JSONObject().put("contacts", contacts).put("recents", recents).put("lang", I18n.lang.value).toString()
                val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toByteArray()) } }.toByteArray()
                val req = PutDataMapRequest.create(DATA).apply {
                    dataMap.putAsset("data", Asset.createFromBytes(gz))
                    dataMap.putLong("ts", now)
                }.asPutDataRequest().setUrgent()
                com.google.android.gms.tasks.Tasks.await(Wearable.getDataClient(app).putDataItem(req))
            } catch (_: Throwable) { }
        }.start()
    }
}

/** Messages de la montre : « appelle ce numéro », « renvoie-moi les données ». */
class WearListener : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) {
        when (e.path) {
            WearSync.CALL -> {
                val number = String(e.data).trim()
                if (number.isEmpty() || checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return
                try { getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), null) } catch (_: Throwable) { }
            }
            WearSync.SYNC -> {
                // la montre donne sa version à chaque ouverture (Réglages › Montre : à jour ou pas)
                fr.soaresden.diallo.rec.WatchInstaller.setVersion(this, String(e.data).trim())
                WearSync.push(this, force = true)
            }
        }
    }
}

/** Utilisé par le journal : un appel vient de se terminer → la montre reçoit les récents à jour. */
internal fun wearAfterCall(ctx: Context) {
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ WearSync.push(ctx, force = true) }, 4000)
}
