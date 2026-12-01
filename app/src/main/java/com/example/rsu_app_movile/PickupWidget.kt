package com.example.rsu_app_movile

import android.app.PendingIntent
import android.app.job.*
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews
import kotlinx.coroutines.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

fun syncTime(ms:Long):String = SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.ROOT).apply {
    timeZone=TimeZone.getTimeZone("America/Lima")
}.format(Date(ms))

/** Only the public zone timetable is cached. Changes of account, zone or server detach the previous copy. */
class PickupStore(val context:Context) {
    private val prefs=context.getSharedPreferences("pickup_schedule",Context.MODE_PRIVATE)
    val zone get()=prefs.getInt("zone",0)
    val owner get()=prefs.getString("owner","").orEmpty()
    val server get()=prefs.getString("server","").orEmpty()
    fun select(identity:String,base:String,id:Int) {
        synchronized(guard) {
            if(owner==identity && server==base && zone==id)return
            prefs.edit().clear().putString("owner",identity).putString("server",base).putInt("zone",id).commit()
        }
        PickupWidget.render(context)
    }
    fun cached():JSONObject?=prefs.getString("data",null)?.let(::JSONObject)
    fun refresh(month:String?=null):JSONObject {
        val api=MobileApi(context)
        val key=synchronized(guard){Triple(owner,server,zone)}
        require(key.third>0 && api.server==key.second){"Selecciona una zona."}
        val path="zones/"+key.third+"/timetable"+(month?.let { "?month="+it } ?: "")
        val data=api.call(path)
        if(month!=null)return data
        synchronized(guard) {
            check(key==Triple(owner,server,zone)){"La zona seleccionada cambió."}
            prefs.edit().putString("data",data.toString()).commit()
        }
        PickupWidget.render(context)
        return data
    }
    companion object { private val guard=Any() }
}

class PickupWidget:AppWidgetProvider() {
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        render(context)
        if(PickupStore(context).zone>0) {
            val job=JobInfo.Builder(7164, ComponentName(context,PickupSync::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }
    }
    companion object {
        fun render(context:Context) {
            val manager=AppWidgetManager.getInstance(context)
            val ids=manager.getAppWidgetIds(ComponentName(context,PickupWidget::class.java))
            if(ids.isEmpty())return
            manager.updateAppWidget(ids, views(context))
        }

        internal fun views(context:Context):RemoteViews {
            val data=PickupStore(context).cached()
            val next=data?.optJSONArray("items").objects().firstOrNull { it.optLong("until_ms")>System.currentTimeMillis() }
            val views=RemoteViews(context.packageName,R.layout.pickup_widget)
            views.setTextViewText(R.id.zone,data?.text("zone") ?: "Próximo recojo")
            views.setTextViewText(R.id.pickup,when {
                next!=null -> prettyDate(next.text("date"),"EEE d MMM")+" · "+next.text("shift")+"\n"+next.text("start")+" – "+next.text("end")
                data!=null -> "Sin próximos turnos en la última consulta"
                else -> "Abre la app para consultar tu zona"
            })
            views.setTextViewText(R.id.synced,if(data==null) "RSU Ciudadano" else "Actualizado "+syncTime(data.optLong("updated_ms")))
            val open=Intent(context,MainActivity::class.java).setAction("rsu.OPEN_TIMETABLE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            views.setOnClickPendingIntent(R.id.widget,PendingIntent.getActivity(context,7164,open,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return views
        }
    }
}

class PickupSync:JobService() {
    private var job:Job?=null
    override fun onStartJob(params:JobParameters):Boolean {
        job=CoroutineScope(Dispatchers.IO).launch {
            try { PickupStore(this@PickupSync).refresh() } catch (_:Exception) { PickupWidget.render(this@PickupSync) }
            if(isActive)jobFinished(params,false)
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean {job?.cancel();return true}
}
