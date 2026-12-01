package com.example.rsu_app_movile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Locale

private val Forest = Color(0xff103e38)
private val Pine = Color(0xff126453)
private val Lime = Color(0xffd1ef86)
private val Ink = Color(0xff172f2b)
private val Slate = Color(0xff50645d)
private val Line = Color(0xffdae3db)
val RsuColors = lightColorScheme(
    primary=Pine, onPrimary=Color.White, primaryContainer=Color(0xffd9eee2), onPrimaryContainer=Forest,
    secondary=Color(0xff396e51), secondaryContainer=Color(0xffdfefce), onSecondaryContainer=Forest,
    background=Color(0xfff4f6f0), onBackground=Ink, surface=Color.White, onSurface=Ink,
    surfaceVariant=Color(0xffeaf0e8), onSurfaceVariant=Slate, outline=Color(0xff788a80),
    outlineVariant=Line, error=Color(0xffa73536)
)

@Composable
fun RouteArt(modifier: Modifier) {
    Canvas(modifier) {
        fun p(x:Float,y:Float)=Offset(size.width*x,size.height*y)
        val street=Color(0xff326158)
        for(i in -4..9) {
            val v=i*.18f
            drawLine(street,p(v,-.1f),p(v+.57f,1.1f),2.dp.toPx())
            drawLine(street,p(-.1f,v),p(1.1f,v-.53f),2.dp.toPx())
        }
        val stops=listOf(p(.11f,.91f),p(.37f,.79f),p(.28f,.60f),p(.59f,.46f),p(.49f,.25f),p(.90f,.07f))
        stops.zipWithNext().forEach { (a,b) -> drawLine(Lime,a,b,3.dp.toPx(),StrokeCap.Round) }
        for(i in listOf(0,2,4,5)) {
            drawCircle(Forest,5.dp.toPx(),stops[i])
            drawCircle(Lime,5.dp.toPx(),stops[i],style=Stroke(2.dp.toPx()))
        }
    }
}

@Composable
fun Brand(label: String, modifier: Modifier = Modifier) {
    Row(modifier,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Lime),contentAlignment=Alignment.Center) {
            Canvas(Modifier.size(20.dp)) {
                fun p(x:Float,y:Float)=Offset(size.width*x,size.height*y)
                val points=listOf(p(.13f,.76f),p(.45f,.76f),p(.45f,.25f),p(.87f,.25f))
                points.zipWithNext().forEach { (a,b)->drawLine(Forest,a,b,2.5.dp.toPx(),StrokeCap.Round) }
                drawCircle(Forest,2.7.dp.toPx(),points.first());drawCircle(Forest,2.7.dp.toPx(),points.last())
            }
        }
        Text(label,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
    }
}

@Composable
fun AppHeader(title:String, back:(()->Unit)?) {
    Surface(color=RsuColors.background) {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
            if(back!=null) IconButton(onClick=back) { Text("‹",fontSize=32.sp) }
            if(back==null) Brand("RSU") else Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            if(back==null) { Spacer(Modifier.weight(1f)); Text(title,color=Slate,style=MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
fun FeaturePanel(heading:String, caption:String, brand:Boolean=false) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Forest)) {
        Box(Modifier.matchParentSize(),contentAlignment=Alignment.CenterEnd) {
            RouteArt(Modifier.fillMaxWidth(if(brand).38f else .26f).fillMaxHeight())
        }
        Column(Modifier.fillMaxWidth(if(brand).69f else .76f).padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(brand) CompositionLocalProvider(LocalContentColor provides Color.White) { Brand("RSU") }
            if(caption.isNotBlank()) Text(caption,color=Lime,style=MaterialTheme.typography.labelLarge)
            Text(heading,color=Color.White,fontSize=if(brand) 32.sp else 24.sp,lineHeight=if(brand) 36.sp else 29.sp,fontWeight=FontWeight.Bold)
        }
    }
}

@Composable
fun Panel(title:String="", content:@Composable ColumnScope.()->Unit) {
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),color=Color.White,border=BorderStroke(1.dp,Line)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(title.isNotBlank()) Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun ProfileSwitch(driver:Boolean, change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(RsuColors.surfaceVariant).padding(4.dp).selectableGroup()) {
        listOf(true to "Conductor",false to "Ciudadano").forEach { (value,label)->
            val selected=driver==value
            Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if(selected) Forest else Color.Transparent)
                .selectable(selected=selected,role=Role.RadioButton,onClick={change(value)}).heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                Text(label,fontWeight=FontWeight.SemiBold,color=if(selected)Color.White else Slate)
            }
        }
    }
}

@Composable
fun StatusPill(value:String) {
    val (bg,fg)=when(value) {
        "En curso","Presente"->Color(0xffdef2c9) to Color(0xff285326)
        "Faltante"->Color(0xffffe8df) to Color(0xff843917)
        "Finalizado"->Color(0xffe8ebef) to Color(0xff415166)
        else->Color(0xffe1eef8) to Color(0xff255572)
    }
    Surface(shape=CircleShape,color=bg) {
        Row(Modifier.padding(horizontal=10.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(6.dp).background(fg,CircleShape))
            Text(value,color=fg,style=MaterialTheme.typography.labelMedium)
        }
    }
}

fun prettyDate(value:String,pattern:String="EEEE d 'de' MMMM"):String = runCatching {
    val es=Locale.forLanguageTag("es-PE")
    SimpleDateFormat(pattern,es).format(SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).parse(value)!!).replaceFirstChar { it.uppercase(es) }
}.getOrDefault(value)

@Composable
fun BottomMenu(selected:String, navigate:(String)->Unit) {
    NavigationBar(containerColor=Color.White,tonalElevation=0.dp) {
        listOf("Inicio","Historial","Perfil").forEach { label ->
            val active=selected==label
            NavigationBarItem(selected=active,onClick={navigate(label)},label={Text(label)},icon={
                Canvas(Modifier.size(22.dp)) {
                    fun p(x:Float,y:Float)=Offset(size.width*x,size.height*y)
                    val c=if(active)Forest else Slate
                    val w=1.8.dp.toPx()
                    when(label) {
                        "Inicio"->{
                            val house=Path().apply {moveTo(size.width*.12f,size.height*.44f);lineTo(size.width*.5f,size.height*.12f);lineTo(size.width*.88f,size.height*.44f);lineTo(size.width*.88f,size.height*.86f);lineTo(size.width*.12f,size.height*.86f);close()}
                            drawPath(house,c,style=Stroke(w));drawLine(c,p(.49f,.64f),p(.49f,.86f),w)
                        }
                        "Historial"->{drawCircle(c,size.minDimension*.38f,style=Stroke(w));drawLine(c,p(.5f,.24f),p(.5f,.5f),w);drawLine(c,p(.5f,.5f),p(.67f,.60f),w)}
                        else->{drawCircle(c,size.minDimension*.16f,p(.5f,.28f),style=Stroke(w));drawArc(c,180f,180f,false,p(.15f,.56f),androidx.compose.ui.geometry.Size(size.width*.70f,size.height*.53f),style=Stroke(w))}
                    }
                }
            },colors=NavigationBarItemDefaults.colors(indicatorColor=Color(0xffdeedce)))
        }
    }
}
