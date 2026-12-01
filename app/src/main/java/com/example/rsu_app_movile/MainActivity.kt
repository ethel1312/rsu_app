package com.example.rsu_app_movile

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContent {
            MaterialTheme(colorScheme=RsuColors) { RsuMobile(this) }
        }
    }
}

fun month(delta: Int, from: String? = null): String {
    val f=SimpleDateFormat("yyyy-MM",Locale.ROOT).apply { timeZone=TimeZone.getTimeZone("America/Lima") }
    val cal=Calendar.getInstance(f.timeZone)
    if (from!=null) cal.time=f.parse(from)!!
    cal.add(Calendar.MONTH,delta)
    return f.format(cal.time)
}

@Composable
fun Field(label: String, value: String, change:(String)->Unit, secret: Boolean=false, numeric: Boolean=false) {
    OutlinedTextField(value=value,onValueChange=change,label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),
        colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=Color.White,unfocusedBorderColor=RsuColors.outlineVariant),
        visualTransformation=if(secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=when { secret->KeyboardType.Password; numeric->KeyboardType.Number; else->KeyboardType.Text }))
}

@Composable
fun Action(label:String, enabled:Boolean=true, click:()->Unit) {
    Button(onClick=click,enabled=enabled,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text(label,fontWeight=FontWeight.Bold) }
}

@Composable
private fun RsuMobile(activity: MainActivity) {
    val api=remember { MobileApi(activity) }
    val prefs=api.prefs
    val pickup=remember {PickupStore(activity)}
    var cachedHome by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var screen by rememberSaveable { mutableStateOf(when {
        activity.intent.action=="rsu.OPEN_TIMETABLE" && !prefs.contains("token") -> "guest"
        activity.intent.action=="rsu.OPEN_TIMETABLE" && prefs.getString("role","")=="citizen" -> "timetable"
        prefs.contains("token") -> "list"
        else -> "login"
    }) }
    var role by rememberSaveable { mutableStateOf(prefs.getString("role","driver") ?: "driver") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf(api.server) }
    var config by rememberSaveable { mutableStateOf(api.server.isEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by rememberSaveable { mutableStateOf("") }
    var dateMonth by rememberSaveable { mutableStateOf(month(0)) }
    var upcomingMonth by rememberSaveable { mutableStateOf(month(0)) }
    var upcomingMonthInitialized by rememberSaveable { mutableStateOf(false) }
    var historyDay by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf(false) }
    var route by rememberSaveable { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var upcomingRows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var today by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var note by rememberSaveable(route) { mutableStateOf("") }
    var stars by rememberSaveable(route) { mutableIntStateOf(0) }
    var comment by rememberSaveable(route) { mutableStateOf("") }
    var zones by remember { mutableStateOf(emptyList<JSONObject>()) }
    var zoneId by rememberSaveable { mutableIntStateOf(0) }
    var fix by remember { mutableStateOf<GeoPoint?>(null) }
    var shifts by remember { mutableStateOf(emptyList<JSONObject>()) }
    var shiftId by rememberSaveable { mutableIntStateOf(0) }
    var markKey by rememberSaveable(shiftId) { mutableStateOf(UUID.randomUUID().toString()) }
    var markPreview by remember(screen,shiftId) { mutableStateOf<JSONObject?>(null) }
    var incidentOpen by rememberSaveable(route) { mutableStateOf(false) }
    var incidentCategory by rememberSaveable(route) { mutableStateOf("Vía bloqueada") }
    var incidentNote by rememberSaveable(route) { mutableStateOf("") }
    var incidentKey by rememberSaveable(route) { mutableStateOf(UUID.randomUUID().toString()) }
    var dni by rememberSaveable { mutableStateOf("") }
    var names by rememberSaveable { mutableStateOf("") }
    var surnames by rememberSaveable { mutableStateOf("") }
    var pendingLocation by remember { mutableStateOf<(() -> Unit)?>(null) }
    var locatingZone by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(it[Manifest.permission.ACCESS_FINE_LOCATION]==true) pendingLocation?.invoke() else {
            locatingZone=false
            error="Permite la ubicación precisa para encontrar tu zona."
        }
        pendingLocation=null
    }
    fun withLocation(action:()->Unit) {
        if(ContextCompat.checkSelfPermission(activity,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED) action()
        else { pendingLocation=action; permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION)) }
    }
    fun failed(e:Throwable) {
        if(e is ApiFailure && e.status==401 && screen!="login") {
            prefs.edit().remove("token").apply(); activity.stopService(Intent(activity,TrackingService::class.java)); screen="login"
        }
        error=if(e is TimeoutCancellationException) "No se obtuvo ubicación. Comprueba el GPS y vuelve a intentar." else e.localizedMessage ?: "No se pudo completar la operación."
    }
    fun task(block:suspend ()->Unit) {
        if(busy)return
        busy=true; error=""; notice=""
        scope.launch { try { block() } catch(e:Exception) { if(e !is CancellationException || e is TimeoutCancellationException) failed(e) } finally { busy=false } }
    }
    suspend fun request(path:String, data:JSONObject?=null)=withContext(Dispatchers.IO) { api.call(path,data) }
    fun go(target:String) { error=""; notice=""; screen=target }
    fun back() {
        if(screen in listOf("register","guest","recover")) go("login") else if(screen=="editCitizen")go("profile") else if(screen !in listOf("list","login")) { refresh++; go("list") }
    }
    BackHandler(enabled=screen !in listOf("list","login") || busy) { if(!busy) back() }
    fun track() {
        prefs.edit().putString("tracking",route).remove("gpsError").apply()
        ContextCompat.startForegroundService(activity,Intent(activity,TrackingService::class.java))
    }
    LaunchedEffect(screen,shiftId,refresh) {
        if(screen=="mark" && shiftId>0) {
            markPreview=null
            try { markPreview=request("attendance/preview?shift_id="+shiftId) }
            catch(e:Exception) { if(e !is CancellationException) failed(e) }
        }
    }
    LaunchedEffect(screen,role,refresh) {
        if(screen=="list" && role=="citizen" && prefs.contains("token")) {
            val owner=prefs.getString("identity","").orEmpty()
            try {
                val account=request("profile")
                pickup.select(owner,api.server,account.getInt("zone_id"))
                withContext(Dispatchers.IO){pickup.refresh()}
            } catch(e:CancellationException){throw e}
            catch(_:java.io.IOException){ /* The last successful public timetable stays available. */ }
        }
    }
    LaunchedEffect(screen,history,dateMonth,historyDay,upcomingMonth,route,refresh) {
        try {
            when(screen) {
                "list" -> {
                    rows=emptyList();upcomingRows=emptyList();cachedHome=false
                    val endpoint = when {
                        !history -> "schedules"
                        historyDay.isEmpty() -> "schedules?history=1&month=" + dateMonth
                        else -> "schedules?history=1&month=" + dateMonth + "&date=" + historyDay
                    }
                    val data = try { request(endpoint) } catch(e:java.io.IOException) {
                        if(e is ApiFailure || role!="citizen" || history || pickup.owner!=prefs.getString("identity","") || pickup.server!=api.server || pickup.cached()==null) throw e
                        cachedHome=true
                        return@LaunchedEffect
                    }
                    today = data.getString("today")
                    val filterDate = if (history) historyDay else today
                    rows = data.optJSONArray("items").objects().filter {
                        (filterDate.isEmpty() || it.text("date") == filterDate) &&
                            (history || it.text("state") != "Finalizado")
                    }
                    if (!history && role=="driver") {
                        fun futureItems(data:JSONObject) = data.optJSONArray("items").objects().filter {
                            it.text("date") > today && it.text("state") != "Finalizado"
                        }
                        var future=futureItems(request("schedules?upcoming_month="+upcomingMonth))
                        if (!upcomingMonthInitialized && future.isEmpty()) {
                            for (offset in 1..12) {
                                val candidate=month(offset,upcomingMonth)
                                val candidateItems=futureItems(request("schedules?upcoming_month="+candidate))
                                if (candidateItems.isNotEmpty()) {
                                    upcomingMonth=candidate
                                    future=candidateItems
                                    break
                                }
                            }
                        }
                        upcomingMonthInitialized=true
                        upcomingRows=future
                    }
                }
                "detail" -> {
                    detail=null
                    do {
                        val current=request(route)
                        detail=current
                        if(current.optString("state")=="Finalizado" && prefs.getString("tracking","")==route) {
                            activity.stopService(Intent(activity,TrackingService::class.java)); prefs.edit().remove("tracking").apply()
                        }
                        val waitingForTruck = role=="citizen" && current.text("state")=="Programado" && current.text("date")==current.text("today")
                        if(current.text("state")!="En curso" && !waitingForTruck) break
                        delay(5000)
                    } while(isActive)
                }
                "register" -> zones=request("zones").optJSONArray("items").objects()
                "mark" -> shifts=request("shifts").optJSONArray("items").objects()
            }
        } catch(e:Exception) { if(e !is CancellationException) failed(e) }
    }
    val title=when(screen) {
        "login"->"Acceso"; "register"->"Registro ciudadano"; "mark"->"Marcar asistencia"; "profile"->"Mi perfil"
        "recover"->"Recuperar acceso"; "guest"->"Consulta sin registro"; "editCitizen"->"Editar perfil"; "timetable"->"Horario de mi zona"
        "detail"->if(detail?.text("state")=="En curso") "Recorrido en curso" else "Detalle del servicio"
        else->if(history)"Historial de recorridos" else "Mis programaciones"
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding()) {
        if (screen != "login") {
            AppHeader(title, if (screen in listOf("list","profile")) null else ({ if (!busy) back() }))
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        key(screen) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                if(error.isNotEmpty()) {
                    Text(error,color=MaterialTheme.colorScheme.error)
                    if(screen in listOf("list","detail","register","mark")) TextButton(onClick={error=""; refresh++}) {Text("Volver a consultar")}
                }
                if(notice.isNotEmpty()) Text(notice,color=MaterialTheme.colorScheme.secondary)
                when(screen) {
                    "login" -> {
                        FeaturePanel("Recolección urbana","",brand=true)
                        Panel("Iniciar sesión") {
                            ProfileSwitch(role=="driver") { role=if(it)"driver" else "citizen" }
                            Field("Correo electrónico",email,{email=it}); Field("Contraseña",password,{password=it},secret=true)
                            Action("Ingresar",!busy && email.isNotBlank() && password.isNotBlank()) { task {
                                api.setServer(server)
                                val result=request("login",body("role" to role,"email" to email.trim(),"password" to password))
                                val identity=role+":"+result.getString("dni")
                            pickup.select(identity,api.server,result.optInt("zone_id",0))
                                if(prefs.getString("identity",identity)!=identity) prefs.edit().remove("tracking").remove("lastFix").apply()
                                prefs.edit().putString("identity",identity).putString("role",role).putString("token",result.getString("token"))
                                    .putString("name",result.getString("name")).putString("dni",result.getString("dni")).apply()
                                password=""; history=false; dateMonth=month(0); go("list")
                            } }
                            if(role=="citizen") TextButton(onClick={task { api.setServer(server); password=""; go("register") }}) {Text("Crear cuenta de ciudadano")}
                        }
                        if(role=="citizen") TextButton(onClick={task {api.setServer(server);go("recover")}}){Text("Olvidé mi contraseña")}
                        OutlinedButton(onClick={task {api.setServer(server);go("guest")}},modifier=Modifier.fillMaxWidth()){Text("Consultar horario sin registrarme")}
                        TextButton(onClick={config=!config}) { Text("Configurar servidor") }
                        if(config) Field("Dirección del servidor",server,{server=it})
                    }
                    "guest" -> CitizenTimetable(api,true)
                    "timetable" -> CitizenTimetable(api,false) { scheduleId,date ->
                        route="schedules/$scheduleId/$date"
                        go("detail")
                    }
                    "recover" -> RecoverCitizen(api)
                    "editCitizen" -> EditCitizenProfile(api) { profile ->
                        prefs.edit().putString("name",profile.text("first_name")+" "+profile.text("last_name")).apply()
                        pickup.select(prefs.getString("identity","").orEmpty(),api.server,profile.getInt("zone_id"))
                        rows=emptyList();detail=null;go("list");refresh++;notice="Perfil actualizado."
                    }
                    "register" -> {
                        Panel("Datos personales") {
                            Field("DNI",dni,{dni=it.take(8)},numeric=true)
                            Field("Nombres",names,{names=it}); Field("Apellidos",surnames,{surnames=it})
                        }
                        Panel("Acceso a la cuenta") {
                            Field("Correo electrónico",email,{email=it}); Field("Contraseña (8 caracteres o más)",password,{password=it},secret=true)
                        }
                        Panel("Residencia") {
                            OutlinedButton(onClick={
                                error="";notice="";locatingZone=true
                                withLocation { task {
                                    try {
                                        fix=currentPosition(activity)
                                        val detected=zones.firstOrNull { containsPoint(polygonPoints(it.optJSONArray("coordinates")),fix!!) }
                                        zoneId=detected?.getInt("id") ?: 0
                                        if(detected==null) error="No encontramos una zona en tu ubicación actual. Puedes elegirla manualmente."
                                        else notice="Zona encontrada: "+detected.text("description")
                                    } finally { locatingZone=false }
                                } }
                            },enabled=!busy) { Text(if(locatingZone)"Buscando ubicación…" else "Encontrar mi zona por ubicación") }
                            Choice("Zona de residencia",zones,zoneId){zoneId=it}
                            zones.find { it.optInt("id")==zoneId }?.let {
                                Text(it.text("description")); key(zoneId) {RouteMap(it.optJSONArray("coordinates"),position=fix)}
                            }
                        }
                        Action("Registrar cuenta",!busy && zoneId>0 && dni.length==8 && password.length>=8 && names.isNotBlank() && surnames.isNotBlank() && email.isNotBlank()) {task {
                            val result=request("register",body("dni" to dni,"first_name" to names.trim(),"last_name" to surnames.trim(),"email" to email.trim(),"password" to password,"zone_id" to zoneId))
                            password=""; go("login"); notice=result.getString("message")
                        }}
                    }
                    "list" -> {
                        FeaturePanel(if(history) "Tus recorridos" else "Tus programaciones", prefs.getString("name","").orEmpty())
                        if(role=="citizen" && !history) OutlinedButton(onClick={go("timetable")}) {Text("Horario de mi zona")}
                        if(cachedHome && !history) {
                            Text("Sin conexión. Última actualización: "+syncTime(pickup.cached()?.optLong("updated_ms") ?: 0L))
                            pickup.cached()?.optJSONArray("items").objects().forEach { item ->
                                Panel(prettyDate(item.text("date"))) {Text(item.text("shift")+" · "+item.text("start")+" – "+item.text("end"))}
                            }
                        }
                        if (history) {
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                OutlinedButton(onClick={historyDay="";dateMonth=month(-1,dateMonth)}){Text("‹")}
                                TextButton(onClick={historyDay="";dateMonth=month(0);refresh++}){Text(prettyDate(dateMonth+"-01","MMMM yyyy"))}
                                OutlinedButton(onClick={historyDay="";dateMonth=month(1,dateMonth)}){Text("›")}
                            }
                            OutlinedButton(onClick={
                                val initial = historyDay.ifEmpty { if(today.startsWith(dateMonth)) today else dateMonth+"-01" }
                                val parts = initial.split("-").map { it.toInt() }
                                android.app.DatePickerDialog(activity, { _, year, selectedMonth, day ->
                                    historyDay = String.format(Locale.ROOT,"%04d-%02d-%02d",year,selectedMonth+1,day)
                                    dateMonth = historyDay.take(7)
                                },parts[0],parts[1]-1,parts[2]).show()
                            }) { Text(historyDay.ifEmpty { "Filtrar por día" }) }
                            if(historyDay.isNotEmpty()) TextButton(onClick={historyDay=""}) { Text("Ver mes completo") }
                        } else if(role=="driver") {
                            Text("Hoy",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                        }
                        val active=prefs.getString("tracking",null)
                        if(!active.isNullOrEmpty() && role=="driver") Action("Abrir recorrido activo"){route=active;go("detail")}
                        if(role=="driver" && !history && rows.isNotEmpty()) OutlinedButton(onClick={go("mark")}){Text("Marcar asistencia")}
                        if(!history && role=="driver" && rows.isEmpty()) Text("No tienes programación para hoy.",color=RsuColors.onSurfaceVariant)
                        if(rows.isEmpty() && upcomingRows.isEmpty() && !cachedHome && (history || role!="driver")) Panel { Text(when {
                            !history -> "Sin programaciones para hoy."
                            historyDay.isNotEmpty() -> "Sin recorridos finalizados en la fecha seleccionada."
                            else -> "Sin recorridos finalizados este mes."
                        }) }
                        rows.forEach { item ->
                            ScheduleCard(item,history) { route="schedules/"+item.getInt("id")+"/"+item.text("date");go("detail") }
                        }
                        if (!history && role=="driver") {
                            Text("Próximas programaciones",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                                OutlinedButton(onClick={upcomingMonth=month(-1,upcomingMonth);upcomingMonthInitialized=true;refresh++},enabled=upcomingMonth>month(0)){Text("‹")}
                                Text(prettyDate(upcomingMonth+"-01","MMMM yyyy"),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                                OutlinedButton(onClick={upcomingMonth=month(1,upcomingMonth);upcomingMonthInitialized=true;refresh++}){Text("›")}
                            }
                            if(upcomingRows.isEmpty()) Text("No tienes próximas programaciones en este mes.",color=RsuColors.onSurfaceVariant)
                            upcomingRows.forEach { item ->
                                ScheduleCard(item,false) { route="schedules/"+item.getInt("id")+"/"+item.text("date");go("detail") }
                            }
                        }
                    }
                    "mark" -> {
                        FeaturePanel(prefs.getString("name","").orEmpty(),"Asistencia del conductor")
                        Panel { Choice("Turno de la marcación",shifts,shiftId){shiftId=it} }
                        markPreview?.let { preview ->
                            val entry = preview.getString("type")=="entry"
                            val last = preview.optJSONObject("last")
                            Panel("Marcación del "+prettyDate(preview.text("date"),"d MMM")) {
                                Text(if(last==null) "Primera marcación en este turno." else
                                    "Última marcación: "+(if(last.text("type")=="entry") "Ingreso" else "Salida")+" · "+last.text("time"))
                            }
                            Action(if(entry) "Registrar ingreso" else "Registrar salida",!busy){task {
                                try {
                                    val result=request("attendance",body("shift_id" to preview.getInt("shift_id"),"request_id" to markKey,
                                        "expected_type" to preview.getString("type"),"expected_date" to preview.getString("date")))
                                    markKey=UUID.randomUUID().toString();go("list");notice=result.getString("message")
                                } catch(e:ApiFailure) {
                                    if(e.status==409) { markPreview=null;refresh++ }
                                    throw e
                                }
                            }}
                        }
                    }
                    "profile" -> {
                        FeaturePanel(prefs.getString("name","").orEmpty(),if(role=="driver")"Conductor" else "Ciudadano")
                        Panel("Documento de identidad") { Text("DNI "+prefs.getString("dni","")) }
                        if(role=="citizen") Action("Editar datos y zona"){go("editCitizen")}
                        Action("Cerrar sesión",!busy && prefs.getString("tracking","").isNullOrEmpty()){task {
                            request("logout",body());pickup.select("",api.server,0);prefs.edit().remove("token").apply();detail=null;rows=emptyList();go("login")
                        }}
                        if(!prefs.getString("tracking","").isNullOrEmpty())Text("Finaliza el recorrido antes de cerrar sesión.")
                    }
                    "detail" -> detail?.let { d ->
                        val state=d.text("state")
                        FeaturePanel(d.text("zone"),prettyDate(d.text("date")))
                        OutlinedCard(shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,RsuColors.outlineVariant),colors=CardDefaults.outlinedCardColors(containerColor=Color.White),modifier=Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                                    Text("Servicio asignado",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                                    StatusPill(state)
                                }
                                HorizontalDivider(color=RsuColors.outlineVariant)
                                DetailInfoRow("vehicle","Vehículo",d.text("vehicle"))
                                DetailInfoRow("shift","Turno",d.text("shift")+" · "+d.text("start")+"–"+d.text("end"))
                                DetailInfoRow("person","Conductor",d.text("driver"))
                                val helpers=d.optJSONArray("helpers")
                                Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.Top) {
                                    ScheduleGlyph("people")
                                    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                        Text("AYUDANTES",style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.SemiBold,color=RsuColors.onSurfaceVariant)
                                        if (helpers==null || helpers.length()==0) Text("Sin ayudantes asignados",style=MaterialTheme.typography.bodyMedium,color=RsuColors.onSurfaceVariant)
                                        else Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
                                            (0 until helpers.length()).forEach { index ->
                                                Surface(shape=RoundedCornerShape(9.dp),color=RsuColors.surfaceVariant) {
                                                    Text(helpers.getString(index),modifier=Modifier.padding(horizontal=10.dp,vertical=6.dp),style=MaterialTheme.typography.bodyMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if(role=="driver" && state=="Programado" && d.text("date")==d.text("today")) {
                            Panel("Asistencia del equipo") {
                                d.optJSONArray("crew").objects().forEach {
                                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Text(it.text("name"),modifier=Modifier.weight(1f))
                                        StatusPill(if(it.optBoolean("present"))"Presente" else "Faltante")
                                    }
                                }
                            }
                            Action("Iniciar recorrido",d.optBoolean("can_start") && !busy){withLocation { confirmation="start" }}
                        }
                        if(state!="Finalizado" && (d.text("started_at").isNotEmpty() || d.text("finished_at").isNotEmpty())) Panel("Registro del recorrido") {
                            d.text("started_at").takeIf { it.isNotEmpty() }?.let { DetailInfoRow("shift","Inicio",localTime(it)) }
                            d.text("finished_at").takeIf { it.isNotEmpty() }?.let { DetailInfoRow("shift","Fin",localTime(it)) }
                        }
                        RouteMap(d.optJSONArray("polygon"),d.optJSONArray("points"),fix,state=="Finalizado")
                        if(state=="Finalizado") {
                            RouteTimeline(d.text("started_at"),d.text("finished_at"))
                            Panel("Observación") {
                                Text(d.text("observation").ifBlank { "Sin observaciones registradas." })
                            }
                        }
                        if(role=="citizen") TextButton(onClick={withLocation {task {fix=currentPosition(activity)} }}) {Text("Ver mi ubicación")}
                        if(state!="Programado" && state!="Finalizado") SampleTime(d.optLong("last_sample_ms"),state=="En curso")
                        if(state=="En curso") ElapsedTime(d.text("started_at"))
                        if(role=="driver" && state=="En curso") {
                            Text("GPS cada 5 segundos · "+(prefs.getString("gpsError",null) ?: prefs.getString("lastFix","Esperando ubicación")))
                            OutlinedButton(onClick={withLocation {track()}}){Text("Reanudar GPS")}
                            if(!incidentOpen) OutlinedButton(onClick={incidentOpen=true}) { Text("Reportar incidencia") }
                            if(incidentOpen) Panel("Incidencia del recorrido") {
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    OutlinedButton(onClick={menu=true},enabled=!busy) {Text(incidentCategory+" ▾")}
                                    DropdownMenu(menu,{menu=false}) {
                                        listOf("Vía bloqueada","Avería","Otro").forEach { category ->
                                            DropdownMenuItem(text={Text(category)},onClick={incidentCategory=category;menu=false})
                                        }
                                    }
                                }
                                OutlinedTextField(incidentNote,{incidentNote=it.take(500)},label={Text("Describe lo ocurrido")},
                                    enabled=!busy,modifier=Modifier.fillMaxWidth())
                                Text("Se adjuntará la última ubicación GPS disponible.",style=MaterialTheme.typography.bodySmall)
                                Action("Enviar incidencia",!busy && incidentNote.isNotBlank()){task {
                                    val result=request(route+"/incident",body("category" to incidentCategory,"note" to incidentNote.trim(),"request_id" to incidentKey))
                                    incidentKey=UUID.randomUUID().toString();incidentNote="";incidentOpen=false
                                    notice=result.getString("message");refresh++
                                }}
                                TextButton(onClick={incidentOpen=false},enabled=!busy) {Text("Cancelar")}
                            }
                            OutlinedTextField(note,{note=it.take(500)},label={Text("Observación del recorrido")},modifier=Modifier.fillMaxWidth())
                            Action("Finalizar recorrido",!busy && note.isNotBlank()){confirmation="finish"}
                        }
                        if(role=="driver" && d.optJSONArray("incidents").objects().isNotEmpty()) Panel("Incidencias reportadas") {
                            d.optJSONArray("incidents").objects().forEach { Text(it.text("category")+" · "+it.text("note")) }
                        }
                        if(state=="Finalizado") {
                            val rating=d.optJSONObject("rating")
                            if(role=="citizen") {
                                LaunchedEffect(route,rating?.toString()) {stars=rating?.optInt("stars")?:0;comment=rating?.text("comment").orEmpty()}
                                Text("Calificar servicio",style=MaterialTheme.typography.titleMedium)
                                Row { (1..5).forEach { n->TextButton(onClick={stars=n},contentPadding=PaddingValues(0.dp),modifier=Modifier.weight(1f)) {Text(if(n<=stars)"★" else "☆",style=MaterialTheme.typography.headlineMedium)} } }
                                OutlinedTextField(comment,{comment=it.take(500)},label={Text("Comentario opcional")},modifier=Modifier.fillMaxWidth())
                                Action("Guardar valoración",stars>0 && !busy){task {request(route+"/rate",body("stars" to stars,"comment" to comment));refresh++;notice="Valoración guardada."}}
                            }
                            if(d.optInt("votes")>0)Text("Promedio: "+d.text("average")+" / 5 · "+d.optInt("votes")+" valoraciones")
                        }
                    }
                }
            }
        }
        if(screen in listOf("list","profile")) BottomMenu(if(screen=="profile")"Perfil" else if(history)"Historial" else "Inicio") { selected ->
            if(selected=="Perfil") go("profile") else {history=selected=="Historial";refresh++;go("list")}
        }
    }
    if(confirmation.isNotEmpty()) AlertDialog(onDismissRequest={confirmation=""},title={Text(if(confirmation=="start")"¿Iniciar recorrido?" else "¿Finalizar recorrido?")},
        text={Text(if(confirmation=="start")"Todo el equipo asistió. Se registrará la ubicación del camión." else "Se guardará tu observación y se detendrá el GPS.")},
        dismissButton={TextButton(onClick={confirmation=""}){Text("Cancelar")}},
        confirmButton={TextButton(onClick={val action=confirmation;confirmation=""; task {
            if(action=="start") {
                val gps=activity.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                require(gps.isProviderEnabled(LocationManager.GPS_PROVIDER)){"Activa el GPS antes de iniciar."}
                request(route+"/start",body()); track()
            } else {
                TrackingService.closingRoute = route
                try {
                    Samples.flush(activity,route)
                    request(route+"/finish",body("observation" to note))
                } finally {
                    TrackingService.closingRoute = null
                }
                activity.stopService(Intent(activity,TrackingService::class.java));prefs.edit().remove("tracking").remove("lastFix").apply()
                note="";notice="Recorrido finalizado."
            }
            refresh++
        }}){Text("Confirmar")}})
}

@Composable
private fun ScheduleCard(item:JSONObject,history:Boolean,onClick:()->Unit) {
    OutlinedCard(shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,RsuColors.outlineVariant),colors=CardDefaults.outlinedCardColors(containerColor=Color.White),onClick=onClick,modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Column(Modifier.width(48.dp).heightIn(min=72.dp).clip(RoundedCornerShape(13.dp)).background(RsuColors.primaryContainer).padding(vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Text(prettyDate(item.text("date"),"d"),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=RsuColors.primary)
                Text(prettyDate(item.text("date"),"MMM").uppercase(Locale.forLanguageTag("es-PE")),style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold,color=RsuColors.primary)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.End) { StatusPill(item.text("state")) }
                ScheduleDataLine("zone",item.text("zone"),prominent=true)
                ScheduleDataLine("vehicle",item.text("vehicle"))
                ScheduleDataLine("shift",item.text("shift")+" · "+item.text("start")+"–"+item.text("end"))
                val groupDays=item.optJSONArray("weekdays")?.let { days ->
                    (0 until days.length()).mapNotNull { index ->
                        listOf("Lun","Mar","Mié","Jue","Vie","Sáb","Dom").getOrNull(days.getInt(index)-1)
                    }.joinToString(" · ")
                }.orEmpty()
                ScheduleDataLine("day",if(history) prettyDate(item.text("date"),"EEEE") else groupDays.ifBlank { "—" })
                if(history && item.text("started_at").isNotEmpty() && item.text("finished_at").isNotEmpty()) Text("Recorrido · "+localTime(item.text("started_at"))+" – "+localTime(item.text("finished_at")),style=MaterialTheme.typography.labelSmall,color=RsuColors.onSurfaceVariant)
                if(item.optInt("votes")>0)Text("★ "+item.text("average")+" ("+item.optInt("votes")+")",style=MaterialTheme.typography.labelMedium,color=RsuColors.onSurfaceVariant)
            }
            Text("›",fontSize=26.sp,color=RsuColors.primary)
        }
    }
}

@Composable
private fun ScheduleDataLine(kind:String,value:String,prominent:Boolean=false) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        ScheduleGlyph(kind)
        Text(value,style=if(prominent) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
            fontWeight=if(prominent) FontWeight.Bold else FontWeight.Normal,color=if(prominent) RsuColors.onSurface else RsuColors.onSurfaceVariant,
            maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
    }
}

@Composable
private fun DetailInfoRow(kind:String,label:String,value:String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
        ScheduleGlyph(kind)
        Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text(label.uppercase(Locale.forLanguageTag("es-PE")),style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.SemiBold,color=RsuColors.onSurfaceVariant)
            Text(value,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium,color=RsuColors.onSurface)
        }
    }
}

@Composable
private fun RouteTimeline(startedAt:String,finishedAt:String) {
    OutlinedCard(shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,RsuColors.outlineVariant),colors=CardDefaults.outlinedCardColors(containerColor=Color.White),modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(15.dp).clip(RoundedCornerShape(50)).background(Color(0xff258350)))
                Column {
                    Text("Inicio",style=MaterialTheme.typography.labelMedium,color=RsuColors.onSurfaceVariant)
                    Text(routeClock(startedAt),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                }
            }
            Box(Modifier.weight(.55f).height(2.dp).background(Color(0xffb9dc72)))
            Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(15.dp).clip(RoundedCornerShape(50)).background(Color(0xffc63c42)))
                Column {
                    Text("Fin",style=MaterialTheme.typography.labelMedium,color=RsuColors.onSurfaceVariant)
                    Text(routeClock(finishedAt),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
}

private fun routeClock(value:String):String = if(value.isBlank()) "—" else localTime(value).substringAfter(" ","").take(5).ifBlank { "—" }

@Composable
private fun ScheduleGlyph(kind:String) {
    Canvas(Modifier.size(18.dp)) {
        val color=RsuColors.primary
        val thin=androidx.compose.ui.graphics.drawscope.Stroke(width=1.7.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)
        val cx=size.width/2
        val cy=size.height/2
        when(kind) {
            "zone" -> {
                drawCircle(color,radius=size.width*.29f,center=androidx.compose.ui.geometry.Offset(cx,cy*.72f),style=thin)
                drawCircle(color,radius=size.width*.09f,center=androidx.compose.ui.geometry.Offset(cx,cy*.72f))
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.31f,size.height*.64f),androidx.compose.ui.geometry.Offset(cx,size.height*.94f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.69f,size.height*.64f),androidx.compose.ui.geometry.Offset(cx,size.height*.94f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
            }
            "vehicle" -> {
                drawRoundRect(color,topLeft=androidx.compose.ui.geometry.Offset(size.width*.08f,size.height*.28f),size=androidx.compose.ui.geometry.Size(size.width*.57f,size.height*.43f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),style=thin)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.65f,size.height*.43f),androidx.compose.ui.geometry.Offset(size.width*.86f,size.height*.43f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.86f,size.height*.43f),androidx.compose.ui.geometry.Offset(size.width*.94f,size.height*.62f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.94f,size.height*.62f),androidx.compose.ui.geometry.Offset(size.width*.94f,size.height*.72f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(color,size.width*.12f,androidx.compose.ui.geometry.Offset(size.width*.30f,size.height*.77f))
                drawCircle(color,size.width*.12f,androidx.compose.ui.geometry.Offset(size.width*.76f,size.height*.77f))
            }
            "shift" -> {
                drawCircle(color,radius=size.width*.39f,style=thin)
                drawLine(color,androidx.compose.ui.geometry.Offset(cx,cy),androidx.compose.ui.geometry.Offset(cx,size.height*.25f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(color,androidx.compose.ui.geometry.Offset(cx,cy),androidx.compose.ui.geometry.Offset(size.width*.72f,size.height*.62f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
            }
            "person" -> {
                drawCircle(color,size.width*.15f,androidx.compose.ui.geometry.Offset(cx,size.height*.28f),style=thin)
                drawArc(color,180f,180f,false,androidx.compose.ui.geometry.Offset(size.width*.18f,size.height*.44f),androidx.compose.ui.geometry.Size(size.width*.64f,size.height*.48f),style=thin)
            }
            "people" -> {
                drawCircle(color,size.width*.12f,androidx.compose.ui.geometry.Offset(size.width*.36f,size.height*.30f),style=thin)
                drawCircle(color,size.width*.12f,androidx.compose.ui.geometry.Offset(size.width*.68f,size.height*.34f),style=thin)
                drawArc(color,180f,180f,false,androidx.compose.ui.geometry.Offset(size.width*.06f,size.height*.50f),androidx.compose.ui.geometry.Size(size.width*.58f,size.height*.40f),style=thin)
                drawArc(color,180f,180f,false,androidx.compose.ui.geometry.Offset(size.width*.40f,size.height*.54f),androidx.compose.ui.geometry.Size(size.width*.55f,size.height*.36f),style=thin)
            }
            else -> {
                drawRoundRect(color,topLeft=androidx.compose.ui.geometry.Offset(size.width*.12f,size.height*.18f),size=androidx.compose.ui.geometry.Size(size.width*.76f,size.height*.72f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),style=thin)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.12f,size.height*.38f),androidx.compose.ui.geometry.Offset(size.width*.88f,size.height*.38f),thin.width)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.33f,size.height*.08f),androidx.compose.ui.geometry.Offset(size.width*.33f,size.height*.28f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(color,androidx.compose.ui.geometry.Offset(size.width*.67f,size.height*.08f),androidx.compose.ui.geometry.Offset(size.width*.67f,size.height*.28f),thin.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

private fun localTime(value:String):String = runCatching {
    val input=SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX",Locale.ROOT)
    SimpleDateFormat("dd/MM/yyyy HH:mm:ss",Locale.ROOT).apply {timeZone=TimeZone.getTimeZone("America/Lima")}.format(input.parse(value)!!)
}.getOrDefault(value)

@Composable
internal fun Choice(label:String,items:List<JSONObject>,selected:Int,choose:(Int)->Unit) {
    var expanded by remember {mutableStateOf(false)}
    Text(label,style=MaterialTheme.typography.titleMedium)
    Box {
        OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth()) {Text(items.find {it.optInt("id")==selected}?.text("name") ?: "Seleccionar")}
        DropdownMenu(expanded,{expanded=false}) {
            items.forEach { item -> DropdownMenuItem(text={Text(item.text("name"))},onClick={choose(item.getInt("id"));expanded=false}) }
        }
    }
}

@Composable
private fun ElapsedTime(start: String) {
    val since = remember(start) {
        runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT).parse(start)?.time }.getOrNull()
    } ?: return
    var seconds by remember(since) { mutableLongStateOf(0L) }
    LaunchedEffect(since) {
        while (isActive) {
            seconds = ((System.currentTimeMillis() - since) / 1000).coerceAtLeast(0)
            delay(1000)
        }
    }
    Text(String.format(Locale.ROOT, "Tiempo de recorrido · %02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60))
}
@Composable
private fun SampleTime(ms: Long, active: Boolean) {
    if(ms<=0) { Text("Sin ubicación GPS registrada"); return }
    val timestamp = remember(ms) {
        SimpleDateFormat("dd/MM HH:mm:ss",Locale.ROOT).apply { timeZone=TimeZone.getTimeZone("America/Lima") }.format(Date(ms))
    }
    var age by remember(ms) { mutableLongStateOf(0L) }
    LaunchedEffect(ms,active) {
        while(active) { age=((System.currentTimeMillis()-ms)/1000).coerceAtLeast(0); delay(1000) }
    }
    Text(when {
        !active -> "Última ubicación: "+timestamp
        age<=60 -> "Ubicación actualizada hace "+age+" s"
        else -> "Sin señal reciente · Última ubicación: "+timestamp
    },color=MaterialTheme.colorScheme.onSurfaceVariant)
}
