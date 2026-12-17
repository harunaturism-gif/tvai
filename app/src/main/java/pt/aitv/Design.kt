package pt.aitv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*

object Palette { var light by mutableStateOf(false) }
val night get()=if(Palette.light) Color(0xFFFAFAFB) else Color(0xFF101016)
val panel get()=if(Palette.light) Color(0xFFF1F1F4) else Color(0xFF1C1C26)
val edge get()=if(Palette.light) Color(0xFFE2E2E8) else Color(0xFF30303D)
val ink get()=if(Palette.light) Color(0xFF17171C) else Color(0xFFF6F4FD)
val soft get()=if(Palette.light) Color(0xFF60606B) else Color(0xFFABAABF)
val lilac get()=if(Palette.light) Color(0xFF6046BF) else Color(0xFFBEAAFF)
val mint get()=if(Palette.light) Color(0xFF007660) else Color(0xFF7CDEC1)
val danger get()=if(Palette.light) Color(0xFFB02835) else Color(0xFFFF838E)
val scheme get()=if(Palette.light) lightColorScheme(primary=lilac, background=night, surface=panel,onSurface=ink,onBackground=ink,surfaceVariant=edge,onSurfaceVariant=soft) else darkColorScheme(primary=lilac, onPrimary=Color(0xFF231643), background=night,
    surface=panel,onSurface=ink,onBackground=ink,surfaceVariant=edge,onSurfaceVariant=soft,
    primaryContainer=Color(0xFF392D57),outline=Color(0xFF575565),error=danger)
val cardShape = RoundedCornerShape(18.dp)
val heroFont get()= TextStyle(fontWeight=FontWeight.Bold,letterSpacing=(-0.8).sp,color=ink)

private val artwork = mapOf(
    "touch" to "M8 13V5A2 2 0 0 1 12 5V11V9A2 2 0 0 1 16 9V12V11A2 2 0 0 1 20 11V16Q20 21 15 21H11L4 14Q3 10 8 13",
    "star" to "M12 3L15 9L22 10L17 15L18 22L12 19L6 22L7 15L2 10L9 9Z",
    "layers" to "M2 7L12 2L22 7L12 12Z M2 12L12 17L22 12 M2 17L12 22L22 17",
    "search" to "M17 10A7 7 0 1 0 3 10A7 7 0 1 0 17 10M15 15L21 21",
    "library" to "M3 4H10V12H3Z M14 4H21V9H14Z M3 16H10V20H3Z M14 13H21V20H14Z",
    "menu" to "M3 6H21 M3 12H16 M3 18H21",
    "history" to "M3 4V10H9 M3.5 9.5A9 9 0 1 1 4 16 M12 7V12L15.5 14",
    "gear" to "M9 4L10 2H14L15 4L17 5L19 5L21.5 9L20 11V13L21.5 15L19 19L17 19L15 20L14 22H10L9 20L7 19L5 19L2.5 15L4 13V11L2.5 9L5 5L7 5Z M15.4 12A3.4 3.4 0 1 0 8.6 12A3.4 3.4 0 1 0 15.4 12",
    "tv" to "M5 4H19Q22 4 22 7V15Q22 18 19 18H5Q2 18 2 15V7Q2 4 5 4 M8 21H16",
    "chevron" to "M6 9L12 15L18 9",
    "right" to "M9 5L16 12L9 19",
    "diagonal" to "M6 18L18 6 M6 6H18V18",
    "chat" to "M4 17L2.7 21L8.3 20Q10 21 12 21C18 21 22 17 22 12C22 7 18 3 12 3C6 3 2 7 2 12Q2 15 4 17Z M8 10H16 M8 14H13",
    "remote" to "M10 2H14Q18 2 18 6V18Q18 22 14 22H10Q6 22 6 18V6Q6 2 10 2 M14.5 8A2.5 2.5 0 1 0 9.5 8A2.5 2.5 0 1 0 14.5 8 M10 15H10.1 M14 15H14.1 M10 18H10.1 M14 18H14.1",
    "clock" to "M21 12A9 9 0 1 0 3 12A9 9 0 1 0 21 12 M12 7V12L16 14",
    "moon" to "M20.5 14A9 9 0 0 1 10 3.5A9 9 0 1 0 20.5 14Z M17 3V9 M14 6H20",
    "mic" to "M9 5C9 1 15 1 15 5V11C15 15 9 15 9 11Z M5 10V11A7 7 0 0 0 19 11V10 M12 18V22",
    "send" to "M12 20V4 M5 11L12 4L19 11",
    "stop" to "M6 6H18V18H6Z",
    "back" to "M20 12H4 M11 5L4 12L11 19",
    "power" to "M12 2V12 M7 5A9 9 0 1 0 17 5",
    "home" to "M3 10L12 3L21 10V20H15V14H9V20H3Z",
    "volume" to "M3 9H7L12 5V19L7 15H3Z M16 9Q19 12 16 15 M19 6Q25 12 19 18",
    "mute" to "M3 9H7L12 5V19L7 15H3Z M16 9L22 15 M16 15L22 9",
    "play" to "M6 4L20 12L6 20Z",
    "pause" to "M8 5V19 M16 5V19",
    "fast" to "M3 5L12 12L3 19Z M12 5L21 12L12 19Z",
    "plus" to "M4 12H20 M12 4V20",
    "minus" to "M4 12H20",
    "trash" to "M3 6H21 M9 6V3H15V6 M6 6L7 21H17L18 6 M10 10V17 M14 10V17",
    "check" to "M4 12L10 18L20 6",
    "edit" to "M4 16L16 4L20 8L8 20H4Z M13 7L17 11"
)

@Composable fun Glyph(id: String, color: Color = ink, size: Int = 24, angle: Float = 0f, label: String? = null) {
    val path = remember(id) { PathParser().parsePathString(artwork.getValue(id)).toPath() }
    Canvas(Modifier.size(size.dp).rotate(angle).semantics { if (label != null) contentDescription = label }) {
        scale(this.size.width/24f, this.size.height/24f, Offset.Zero) {
            drawPath(path,color,style=if (id == "stop") Fill else Stroke(if (id == "pause") 3f else 1.8f,
                cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
    }
}

@Composable fun CircleKey(id: String, label: String, bg: Color = Color.Transparent, tint: Color = ink,
                          diameter: Int = 48, angle: Float = 0f, click: () -> Unit) {
    Box(Modifier.size(diameter.dp).clip(CircleShape).background(bg).clickable(onClickLabel=label,onClick=click),
        contentAlignment=Alignment.Center) { Glyph(id,tint,23,angle,label) }
}

@Composable fun Hero(compact: Boolean) {
    Canvas(Modifier.size(if (compact) 120.dp else 164.dp, if (compact) 84.dp else 122.dp)) {
        val scale = size.width/164f
        translate(0f,(size.height - scale*122f)/2) {
            scale(scale,scale,Offset.Zero) {
                val gradient = Brush.linearGradient(listOf(Color(0xFFDECCFF),Color(0xFFAC8AFF),Color(0xFF9381FA)),Offset(43f,19f),Offset(125f,102f))
                drawCircle(Brush.radialGradient(listOf(Color(0x444E35AD),Color.Transparent),Offset(83f,60f),81f),81f,Offset(83f,60f))
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF524373),Color(0xFF221B3D)),Offset(42f,27f),Offset(102f,95f)),
                    Offset(36f,26f),Size(92f,64f),CornerRadius(15f))
                drawRoundRect(gradient,Offset(36f,26f),Size(92f,64f),CornerRadius(15f),style=Stroke(4.5f))
                drawLine(gradient,Offset(66f,101f),Offset(98f,101f),4.5f,StrokeCap.Round)
                fun sparkle(x: Float,y: Float,r: Float, color: Color) {
                    val p = Path().apply {
                        moveTo(x,y-r)
                        quadraticTo(x+r*.16f,y-r*.16f,x+r,y)
                        quadraticTo(x+r*.16f,y+r*.16f,x,y+r)
                        quadraticTo(x-r*.16f,y+r*.16f,x-r,y)
                        quadraticTo(x-r*.16f,y-r*.16f,x,y-r)
                    }
                    drawPath(p,color)
                }
                sparkle(81f,59f,21f,Color(0xFFD8C7FF))
                sparkle(99f,43f,7f,lilac)
                sparkle(134f,23f,12f,Color(0xFFCEBAFF))
                sparkle(21f,78f,8f,Color(0xFF977AE9))
                drawCircle(lilac,2f,Offset(25f,35f))
                drawCircle(lilac,2.4f,Offset(144f,63f))
            }
        }
    }
}

@Composable fun Section(title: String) {
    Text(title,color=ink,fontWeight=FontWeight.SemiBold,fontSize=18.sp,modifier=Modifier.padding(top=6.dp,bottom=2.dp))
}
@Composable fun Hint(text: String) { Text(text,color=soft,fontSize=14.sp,lineHeight=20.sp) }
@Composable fun SheetColumn(body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp,12.dp,20.dp,28.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp),content=body)
}
@Composable fun Field(value: String, hint: String, secret: Boolean = false, number: Boolean = false, update: (String) -> Unit) {
    OutlinedTextField(value,update,Modifier.fillMaxWidth(),label={ Text(hint) },singleLine=true,
        shape=RoundedCornerShape(14.dp),
        visualTransformation=if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=if (number) KeyboardType.Number else if (secret) KeyboardType.Password else KeyboardType.Text))
}
@Composable fun Primary(text: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick=click,enabled=enabled,shape=RoundedCornerShape(16.dp),
        modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text(text,fontSize=16.sp,fontWeight=FontWeight.SemiBold) }
}
