package fr.soaresden.diallo

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.telephony.TelephonyManager

/**
 * Appel « orphelin » : Android a tué Di-Allô en plein appel (manque de mémoire, mise à jour…) et a confié
 * l'appel au dialer du système. La notification de Di-Allô, elle, survit avec son chrono : ses boutons doivent
 * continuer d'agir sur le vrai appel, et elle doit disparaître quand il se termine.
 */
internal object OrphanCall {
    /** Di-Allô ne gère (plus) aucun appel. */
    val none get() = HyperInCallService.calls.isEmpty()

    private fun telecom(ctx: Context) = ctx.getSystemService(TelecomManager::class.java)
    private fun inCall(ctx: Context) = try { telecom(ctx)?.isInCall == true } catch (_: SecurityException) { false }

    /** Raccroche l'appel que gère le système ; sans l'autorisation, montre son écran d'appel. */
    fun hangup(ctx: Context) {
        if (!inCall(ctx)) return CallNotifier.cancel(ctx)
        val ended = ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED &&
            try { @Suppress("DEPRECATION") telecom(ctx)?.endCall() == true } catch (_: SecurityException) { false }
        if (ended) CallNotifier.cancel(ctx) else show(ctx)
    }

    /** Ouvre l'écran d'appel du système, ou efface la notification si l'appel est déjà fini. */
    fun show(ctx: Context) {
        if (!inCall(ctx)) return CallNotifier.cancel(ctx)
        try { telecom(ctx)?.showInCallScreen(false) } catch (_: SecurityException) { }
    }
}

/** Plus aucun appel sur le téléphone : la notification d'un appel orphelin n'a plus lieu d'être. */
class CallEndedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (i.getStringExtra(TelephonyManager.EXTRA_STATE) != TelephonyManager.EXTRA_STATE_IDLE) return
        if (OrphanCall.none) CallNotifier.cancel(ctx) else HyperInCallService.recheck()   // appels fantômes restés en mémoire
    }
}
