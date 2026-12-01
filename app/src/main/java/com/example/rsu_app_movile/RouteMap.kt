package com.example.rsu_app_movile

import android.annotation.SuppressLint
import android.content.Context
import android.location.*
import android.os.Bundle
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import android.graphics.drawable.GradientDrawable
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import org.json.JSONArray
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline

fun polygonPoints(data: JSONArray?) = data.objects().map { GeoPoint(it.getDouble("lat"),it.getDouble("lng")) }

fun containsPoint(points: List<GeoPoint>, p: GeoPoint): Boolean {
    if (points.size < 3) return false
    var inside = false
    var j = points.lastIndex
    for (i in points.indices) {
        val a = points[i]; val b = points[j]
        if ((a.latitude > p.latitude) != (b.latitude > p.latitude) &&
            p.longitude < (b.longitude-a.longitude)*(p.latitude-a.latitude)/(b.latitude-a.latitude)+a.longitude) inside = !inside
        j=i
    }
    return inside
}

@SuppressLint("MissingPermission")
suspend fun currentPosition(context: Context): GeoPoint = withTimeout(30000) {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER).filter { manager.isProviderEnabled(it) }
    require(providers.isNotEmpty()) { "Activa la ubicación del teléfono." }
    suspendCancellableCoroutine { continuation ->
        val listener = object: LocationListener {
            override fun onLocationChanged(fix: Location) {
                manager.removeUpdates(this)
                if (continuation.isActive) continuation.resume(GeoPoint(fix.latitude,fix.longitude))
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            override fun onStatusChanged(provider: String?,status: Int,extras: Bundle?) {}
        }
        continuation.invokeOnCancellation { manager.removeUpdates(listener) }
        providers.forEach { manager.requestLocationUpdates(it,0L,0f,listener,Looper.getMainLooper()) }
    }
}

@Composable
fun RouteMap(polygon: JSONArray?, trace: JSONArray? = null, position: GeoPoint? = null, ended: Boolean = false) {
    val context = LocalContext.current
    val map = remember {
        Configuration.getInstance().apply {
            val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
            userAgentValue = "RSU-Recoleccion/" + version + " (+https://github.com/ethel1312/rsu_project)"
            osmdroidBasePath = java.io.File(context.cacheDir,"maps")
            osmdroidTileCache = java.io.File(osmdroidBasePath,"standard-osm")
        }
        MapView(context).apply { setTileSource(TileSourceFactory.MAPNIK); setMultiTouchControls(true) }
    }
    DisposableEffect(map) { map.onResume(); onDispose { map.onPause(); map.onDetach() } }
    var centered by remember { mutableStateOf(false) }
    LaunchedEffect(polygon.toString(),trace.toString(),position,ended,centered) {
        val border=polygonPoints(polygon)
        val path=(0 until (trace?.length() ?: 0)).map { val pt=trace!!.getJSONArray(it); GeoPoint(pt.getDouble(0),pt.getDouble(1)) }
        map.overlays.clear()
        if (border.size>=3) map.overlays.add(Polygon(map).apply { points=border; outlinePaint.color=0xff197bb0.toInt(); fillPaint.color=0x19197bb0 })
        fun marker(p: GeoPoint, name: String, color: Int) {
            map.overlays.add(Marker(map).apply {
                this.position=p
                title=name
                icon=GradientDrawable().apply {
                    shape=GradientDrawable.OVAL
                    setColor(color)
                    setStroke(3,android.graphics.Color.WHITE)
                    setSize(32,32)
                }
                setAnchor(0.5f,0.5f)
            })
        }
        if (path.isNotEmpty()) {
            map.overlays.add(Polyline(map).apply { setPoints(path); outlinePaint.color=0xff006ab4.toInt(); outlinePaint.strokeWidth=7f })
            marker(path.first(),"Inicio",0xff168350.toInt())
            marker(path.last(),if (ended) "Fin" else "Camión",if (ended) 0xffb92a45.toInt() else 0xff075298.toInt())
        }
        if (position!=null) marker(position,"Mi ubicación",0xff872caf.toInt())
        val points=border+path+listOfNotNull(position)
        if (!centered && points.isNotEmpty()) {
            map.post {
                if (points.distinctBy { it.latitude to it.longitude }.size>1) map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points),false,48,18.0,null)
                else { map.controller.setZoom(17.0); map.controller.setCenter(points.first()) }
            }
            centered=true
        }
        map.invalidate()
    }
    if (ended) {
        Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(16.dp)).clipToBounds()) {
            AndroidView(factory={map},modifier=Modifier.fillMaxSize())
            OutlinedButton(onClick={centered=false},modifier=Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(10.dp)) { Text("◎ Centrar") }
        }
    } else {
        AndroidView(factory={map},modifier=Modifier.fillMaxWidth().height(265.dp).clip(RoundedCornerShape(16.dp)).clipToBounds())
    }
    if (!ended && trace != null && trace.length()>0) Text("Verde · Inicio     Azul · Camión",style=MaterialTheme.typography.labelMedium)
    if (position!=null) Text("Violeta · Mi ubicación",style=MaterialTheme.typography.labelMedium)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text("© OpenStreetMap contributors",modifier=Modifier.clickable { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.openstreetmap.org/copyright"))) },style=MaterialTheme.typography.labelSmall)
        if(!ended) TextButton(onClick={centered=false}) { Text("Centrar mapa") }
    }
    if(ended && (trace?.length() ?: 0)<2) Text("No se registraron suficientes ubicaciones GPS para dibujar la ruta.",style=MaterialTheme.typography.bodySmall,color=RsuColors.onSurfaceVariant)
}
