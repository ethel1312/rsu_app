package com.example.rsu_app_movile

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private suspend fun zoneChoices(api:MobileApi):List<JSONObject> = withContext(Dispatchers.IO) {
    val key="zoneList:"+api.server
    try {
        val values=api.call("zones").getJSONArray("items").objects().map { body("id" to it.getInt("id"),"name" to it.getString("name")) }
        api.prefs.edit().putString(key,JSONArray(values).toString()).apply()
        values
    } catch(e:IOException) {
        if(e is ApiFailure)throw e
        val saved=api.prefs.getString(key,null) ?: throw e
        JSONArray(saved).objects()
    }
}

@Composable
fun CitizenTimetable(api:MobileApi, guest:Boolean, onOpen:((Int,String)->Unit)?=null) {
    val context=LocalContext.current
    val store=remember {PickupStore(context)}
    val owner=if(guest)"guest" else api.prefs.getString("identity","").orEmpty()
    var zone by remember(owner) { mutableIntStateOf(if(store.owner==owner && store.server==api.server)store.zone else 0) }
    var zones by remember {mutableStateOf(emptyList<JSONObject>())}
    var timetableMonth by rememberSaveable(owner) { mutableStateOf(month(0)) }
    var data by remember(owner,zone){mutableStateOf<JSONObject?>(null)}
    var resolvedScheduleIds by remember(owner,zone,timetableMonth){mutableStateOf(emptyMap<String,Int>())}
    var message by remember {mutableStateOf("")}
    var refresh by remember {mutableIntStateOf(0)}
    var loading by remember {mutableStateOf(false)}
    LaunchedEffect(refresh,owner) {
        try {
            if(guest)zones=zoneChoices(api)
            else {
                val profile=withContext(Dispatchers.IO){api.call("profile")}
                val id=profile.getInt("zone_id")
                store.select(owner,api.server,id);zone=id
            }
        } catch(e:CancellationException){throw e}
        catch(e:Exception){message=e.localizedMessage.orEmpty()}
    }
    LaunchedEffect(zone,refresh,timetableMonth) {
        if(zone==0)return@LaunchedEffect
        store.select(owner,api.server,zone)
        data=null;loading=true;message=""
        try {
            data=withContext(Dispatchers.IO){store.refresh(timetableMonth)}
            if(timetableMonth==month(0)) withContext(Dispatchers.IO){store.refresh()}
            if(!guest) {
                resolvedScheduleIds=try {
                    withContext(Dispatchers.IO) {
                        val indexed=api.call("schedules?upcoming_month=$timetableMonth").optJSONArray("items").objects().toMutableList()
                        if(timetableMonth==month(0)) indexed.addAll(api.call("schedules").optJSONArray("items").objects())
                        val upcoming=data?.optJSONArray("items").objects()
                        upcoming.mapNotNull { occurrence ->
                            val match=indexed.firstOrNull { candidate ->
                                candidate.text("date")==occurrence.text("date") &&
                                    candidate.text("shift")==occurrence.text("shift") &&
                                    candidate.text("start")==occurrence.text("start") &&
                                    candidate.text("end")==occurrence.text("end")
                            }
                            match?.let { (occurrence.text("date")+"|"+occurrence.text("shift")+"|"+occurrence.text("start")+"|"+occurrence.text("end")) to it.optInt("id") }
                        }.toMap()
                    }
                } catch(_:Exception) { emptyMap() }
            }
        }
        catch(e:CancellationException){throw e}
        catch(e:Exception){message=e.localizedMessage ?: "No se pudo consultar el horario."}
        finally{loading=false}
    }
    if(guest) Panel("Consultar una zona") { Choice("Zona",zones,zone){zone=it} }
    if(message.isNotEmpty()) Text(message)
    if(loading) LinearProgressIndicator()
    if(zone>0) {
        val zoneName=data?.text("zone") ?: zones.find { it.optInt("id")==zone }?.text("name") ?: "Programaciones de mi zona"
        FeaturePanel(zoneName,"Programaciones de mi zona")
        Panel {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                OutlinedButton(onClick={timetableMonth=month(-1,timetableMonth);data=null},enabled=timetableMonth>month(0)){Text("‹",fontSize=22.sp)}
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(prettyDate(timetableMonth+"-01","MMMM yyyy"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Text("Selecciona el mes",style=MaterialTheme.typography.labelSmall,color=RsuColors.onSurfaceVariant)
                }
                OutlinedButton(onClick={timetableMonth=month(1,timetableMonth);data=null}){Text("›",fontSize=22.sp)}
            }
        }
    }
    data?.let { saved ->
        Text("Actualizado "+syncTime(saved.optLong("updated_ms"))+" · hora local",style=MaterialTheme.typography.labelSmall,color=RsuColors.onSurfaceVariant)
        if(android.os.Build.VERSION.SDK_INT>=26) {
            val manager=android.appwidget.AppWidgetManager.getInstance(context)
            if(manager.isRequestPinAppWidgetSupported) TextButton(onClick={
                manager.requestPinAppWidget(android.content.ComponentName(context,PickupWidget::class.java),null,null)
            }){Text("＋ Añadir widget de próximo recojo",fontWeight=FontWeight.SemiBold)}
        }
        val rows=saved.optJSONArray("items").objects()
        Text("Programaciones",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
        if(rows.isEmpty()) Panel {
            Text("Sin programaciones próximas en este mes",fontWeight=FontWeight.SemiBold)
            Text("Prueba con otro mes o actualiza el horario.",color=RsuColors.onSurfaceVariant)
        }
        rows.forEach { item ->
            val key=item.text("date")+"|"+item.text("shift")+"|"+item.text("start")+"|"+item.text("end")
            val id=item.optInt("id").takeIf { it>0 } ?: resolvedScheduleIds[key] ?: 0
            CitizenAgendaCard(item,id,onOpen)
            if(!guest && id<=0) Text("No se pudo cargar el detalle. Actualiza el horario.",style=MaterialTheme.typography.labelSmall,color=RsuColors.onSurfaceVariant)
        }
    }
    OutlinedButton(onClick={refresh++},enabled=!loading,modifier=Modifier.fillMaxWidth()) {
        Text(if(loading) "Actualizando…" else "Actualizar horario")
    }
}

@Composable
private fun CitizenAgendaCard(item:JSONObject,scheduleId:Int,onOpen:((Int,String)->Unit)?) {
    val date=item.text("date")
    if(onOpen!=null && scheduleId>0) {
        OutlinedCard(onClick={onOpen(scheduleId,date)},shape=RoundedCornerShape(18.dp),
            border=BorderStroke(1.dp,RsuColors.outlineVariant),colors=CardDefaults.outlinedCardColors(containerColor=Color.White),
            modifier=Modifier.fillMaxWidth()) { CitizenAgendaContent(item,true) }
    } else {
        OutlinedCard(shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,RsuColors.outlineVariant),
            colors=CardDefaults.outlinedCardColors(containerColor=Color.White),modifier=Modifier.fillMaxWidth()) { CitizenAgendaContent(item,false) }
    }
}

@Composable
private fun CitizenAgendaContent(item:JSONObject,showArrow:Boolean) {
    val date=item.text("date")
    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Column(Modifier.width(54.dp).heightIn(min=76.dp).clip(RoundedCornerShape(14.dp)).background(RsuColors.primary)
            .padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Text(prettyDate(date,"d"),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=Color.White)
            Text(prettyDate(date,"MMM").uppercase(java.util.Locale.forLanguageTag("es-PE")),style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold,color=Color.White)
            Text(prettyDate(date,"yyyy"),style=MaterialTheme.typography.labelSmall,color=Color.White)
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Text(prettyDate(date,"EEEE d 'de' MMMM"),modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
                Spacer(Modifier.width(6.dp)); StatusPill(item.text("state").ifBlank { "Programado" })
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                Text("◷",color=RsuColors.primary,fontSize=18.sp)
                Text(item.text("shift")+" · "+item.text("start")+"–"+item.text("end"),style=MaterialTheme.typography.bodyMedium,color=RsuColors.onSurfaceVariant)
            }
        }
        if(showArrow) Text("›",fontSize=26.sp,color=RsuColors.primary)
    }
}

@Composable
fun EditCitizenProfile(api:MobileApi,onSaved:(JSONObject)->Unit) {
    var name by rememberSaveable {mutableStateOf("")}
    var surname by rememberSaveable {mutableStateOf("")}
    var id by rememberSaveable {mutableIntStateOf(0)}
    var zones by remember {mutableStateOf(emptyList<JSONObject>())}
    var info by remember {mutableStateOf<JSONObject?>(null)}
    var error by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    var reload by remember {mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(reload){
        try {
            zones=zoneChoices(api)
            val result=withContext(Dispatchers.IO){api.call("profile")}
            if(id==0){name=result.text("first_name");surname=result.text("last_name");id=result.getInt("zone_id")}
            info=result;error=""
        } catch(e:CancellationException){throw e}
        catch(e:Exception){error=e.localizedMessage.orEmpty()}
    }
    if(error.isNotBlank()) { Text(error,color=MaterialTheme.colorScheme.error); TextButton(onClick={reload++}){Text("Reintentar")} }
    info?.let {
        Panel("Datos del ciudadano") {
            Text(it.text("email")+" · DNI "+it.text("dni"))
            Field("Nombres",name,{name=it});Field("Apellidos",surname,{surname=it})
            Choice("Zona de residencia",zones,id){id=it}
        }
        Action("Guardar cambios",!busy && id>0 && name.isNotBlank() && surname.isNotBlank()){
            busy=true;scope.launch {
                try {
                    val result=withContext(Dispatchers.IO){api.call("profile",body("first_name" to name.trim(),"last_name" to surname.trim(),"zone_id" to id))}
                    onSaved(result)
                } catch(e:CancellationException){throw e}
                catch(e:Exception){error=e.localizedMessage.orEmpty()} finally{busy=false}
            }
        }
    }
}

@Composable
fun RecoverCitizen(api:MobileApi) {
    var email by rememberSaveable {mutableStateOf("")}
    var message by rememberSaveable {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    Panel("Recuperar contraseña") {
        Field("Correo de tu cuenta ciudadana",email,{email=it})
        Action("Enviar enlace",!busy && android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()){
            busy=true;scope.launch {
                try { message=withContext(Dispatchers.IO){api.call("password/forgot",body("email" to email.trim())).getString("message")} }
                catch(e:CancellationException){throw e}
                catch(e:Exception){message=e.localizedMessage.orEmpty()} finally{busy=false}
            }
        }
        if(message.isNotBlank())Text(message)
    }
}
