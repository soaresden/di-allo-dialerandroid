package fr.soaresden.diallo.wear

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Le téléphone a envoyé des contacts / récents à jour. */
class DataListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != Store.DATA) return@forEach
            val a = DataMapItem.fromDataItem(e.dataItem).dataMap.getAsset("data") ?: return@forEach
            Store.readAsset(this, a)?.let { Store.save(this, it) }
        }
    }
}

/** Complication du cadran : nombre d'appels manqués pas encore vus ; un appui ouvre les récents. */
class MissedComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        Store.ensureLoaded(this)
        return data(Store.unseenMissed(this))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.SHORT_TEXT) data(2) else null

    private fun data(n: Int): ComplicationData {
        val open = PendingIntent.getActivity(this, 0, Intent(this, WearActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val label = getString(R.string.missed_calls)
        return ShortTextComplicationData.Builder(PlainComplicationText.Builder(n.toString()).build(), PlainComplicationText.Builder(label).build())
            .setMonochromaticImage(MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_call_missed)).build())
            .setTapAction(open)
            .build()
    }
}
