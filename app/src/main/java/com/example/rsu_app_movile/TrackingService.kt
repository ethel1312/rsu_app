package com.example.rsu_app_movile

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.location.*
import android.os.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

class Samples(context: Context) : SQLiteOpenHelper(context,"gps.db",null,1) {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE samples (route TEXT, ms INTEGER, lat REAL, lng REAL, PRIMARY KEY(route,ms))")
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    fun record(route: String, fix: Location) = writableDatabase.execSQL(
        "INSERT OR IGNORE INTO samples VALUES (?,?,?,?)",arrayOf(route,fix.time,fix.latitude,fix.longitude))
    fun batch(route: String): JSONArray {
        val out = JSONArray()
        readableDatabase.rawQuery("SELECT ms,lat,lng FROM samples WHERE route=? ORDER BY ms LIMIT 200",arrayOf(route)).use {
            while (it.moveToNext()) out.put(body("ms" to it.getLong(0),"lat" to it.getDouble(1),"lng" to it.getDouble(2)))
        }
        return out
    }
    companion object {
        private val lock = Mutex()
        suspend fun flush(context: Context, route: String) = withContext(Dispatchers.IO) {
            lock.withLock {
                val api = MobileApi(context)
                Samples(context).use { db ->
                    while (true) {
                        val batch = db.batch(route)
                        if (batch.length() == 0) break
                        val result = api.call(route + "/points",body("samples" to batch))
                        db.writableDatabase.delete("samples","route=? AND ms<=?",arrayOf(route,result.getLong("received_through").toString()))
                    }
                }
            }
        }
    }
}

class TrackingService : Service(), LocationListener {
    companion object { var closingRoute: String? = null }
    private val jobs = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val api by lazy { MobileApi(this) }
    private val gps by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }
    private val samples by lazy { Samples(this) }
    private var route = ""
    private var lastFix = 0L
    override fun onBind(intent: Intent?) = null
    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        route = api.prefs.getString("tracking","").orEmpty()
        if (route.isEmpty() || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            stopSelf(); return START_NOT_STICKY
        }
        val channel = "recorrido"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(channel,"Recorrido en curso",NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this,channel) else Notification.Builder(this)
        startForeground(218,builder.setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("RSU · Recorrido en curso")
            .setContentText("Registrando la ubicación del camión").setContentIntent(open).setOngoing(true).build())
        gps.removeUpdates(this)
        gps.requestLocationUpdates(LocationManager.GPS_PROVIDER,5000L,0f,this)
        jobs.coroutineContext.cancelChildren()
        jobs.launch {
            while (isActive) {
                try {
                    Samples.flush(this@TrackingService,route)
                    api.prefs.edit().remove("gpsError").apply()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    api.prefs.edit().putString("gpsError","Ubicaciones pendientes de sincronizar").apply()
                    if (e is ApiFailure && e.status == 409) {
                        api.prefs.edit().remove("tracking").apply()
                        stopSelf(); break
                    }
                }
                delay(5000)
            }
        }
        return START_STICKY
    }
    override fun onLocationChanged(fix: Location) {
        if (closingRoute == route || fix.time <= lastFix) return
        lastFix = fix.time
        samples.record(route,fix)
        api.prefs.edit().putString("lastFix",fix.latitude.toString() + ", " + fix.longitude).apply()
    }
    override fun onStatusChanged(provider: String?,status: Int,extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    override fun onDestroy() { gps.removeUpdates(this); jobs.cancel(); samples.close(); super.onDestroy() }
}
