package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.graphics.PathParser

val Forest = Color(0xFF08634E)
val Green = Color(0xFF117C60)
val Mint = Color(0xFFE1F4E9)
val Lime = Color(0xFFCEF28C)
val Paper = Color(0xFFF5F7F4)
val Ink = Color(0xFF192F29)
val Muted = Color(0xFF70847C)
val Line = Color(0xFFEBEFEC)
val Coral = Color(0xFFD45C3E)
val White = Color.White
val Medium = FontWeight.Medium
val Bold = FontWeight.Bold
val Semi = FontWeight.SemiBold
val round = RoundedCornerShape(22.dp)
fun Modifier.roundClick(r: Int=14, action: () -> Unit) = clip(RoundedCornerShape(r.dp)).clickable(onClick=action)

private val paths = mapOf(
    "语音" to "M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0ZM5 10v1a7 7 0 0 0 14 0v-1M12 18v4M9 22h6",
    "相册" to "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM3 17l6-6 4 4 3-3 5 5M16 7a1 1 0 1 0 0 2a1 1 0 1 0 0-2",
    "拍照" to "M4 6h4l2-3h4l2 3h4a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2ZM16 13a4 4 0 1 0-8 0a4 4 0 1 0 8 0",
    "list" to "M5 3h14a1 1 0 0 1 1 1v17l-4-2-4 2-4-2-4 2V4a1 1 0 0 1 1-1 M8 8h8M8 12h5",
    "stats" to "M4 20v-7h3v7ZM10.5 20V4h3v16ZM17 20V9h3v11Z",
    "asset" to "M20 8V6H5a2 2 0 0 1 0-4h12v4M3 4v14a2 2 0 0 0 2 2h15v-5M21 10h-5a2.5 2.5 0 0 0 0 5h5ZM17 12.5h.2",
    "user" to "M12 13a5 5 0 1 0-.01 0M3 21c1-8 17-8 18 0",
    "plus" to "M12 4v16M4 12h16","close" to "M6 6l12 12M6 18L18 6",
    "down" to "M6 9l6 6 6-6","left" to "M15 5l-7 7 7 7","next" to "M9 5l7 7-7 7",
    "back" to "M20 12H4l7-7M4 12l7 7",
    "search" to "M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 1 1 15 0M16 16l5 5",
    "inbox" to "M3 13l3-9h12l3 9v7H3ZM3 13h5l1 3h6l1-3h5",
    "eye" to "M2 12Q12-3 22 12Q12 27 2 12ZM15 12a3 3 0 1 0-6 0 3 3 0 1 0 6 0",
    "hide" to "M3 3l18 18M6 7l-4 5Q6 19 13 19l3-2M9 5Q16 3 22 12l-3 4",
    "auto" to "M14 2L4 14h7l-1 8 10-13h-7Z",
    "budget" to "M12 21a9 9 0 1 1 9-9 9 9 0 0 1-9 9M8 8l4 4 4-4M8 12h8M9 15h6M12 12v5",
    "calendar" to "M4 5h16v16H4ZM4 10h16M8 3v4M16 3v4M8 14h1M12 14h1M8 17h1",
    "check" to "M4 12l5 5L20 6","del" to "M4 6h16M6 6l1 15h10l1-15M9 6V3h6v3M10 10v7M14 10v7",
    "erase" to "M2 12l6-8h14v16H8ZM11 9l6 6M11 15l6-6",
    "edit" to "M4 16L16 4Q17 3 18 4L20 6Q21 7 20 8L8 20L3 21ZM14 6l4 4M13 21h8",
    "shop" to "M4 11v10h16V11M3 8l2-5h14l2 5a3 3 0 0 1-6 0a3 3 0 0 1-6 0a3 3 0 0 1-6 0ZM9 21v-6h6v6",
    "lock" to "M5 10h14v11H5ZM8 10V7a4 4 0 1 1 8 0v3M12 15v2",
    "file" to "M14 2H5v20h14V7ZM14 2v5h5M9 12h6M9 16h4",
    "export" to "M12 3v12M7 8l5-5 5 5M4 14v7h16v-7",
    "import" to "M12 3v12M7 10l5 5 5-5M4 14v7h16v-7",
    "book" to "M5 5a2 2 0 0 1 2-2h12v18H7a2 2 0 0 1 0-4h12M5 5v14M9 3v8l2-2 2 2V3",
    "bell" to "M5 16v-6a7 7 0 0 1 14 0v6l2 2H3ZM10 21h4",
    "餐饮" to "M4 3v5q0 4 3 4t3-4V3M7 3v18M19 21V3q-5 1-5 11h5",
    "购物" to "M4 7h16l1 14H3ZM8 10V7a4 4 0 1 1 8 0v3",
    "交通" to "M5 17V7q0-4 7-4t7 4v10ZM5 12h14M9 17l-3 4M15 17l3 4M8 14.5h1M15 14.5h1M5 7h14",
    "居家" to "M2 11L12 3l10 8M5 9v12h5v-7h4v7h5V9",
    "娱乐" to "M4 9q1-4 5-3h6q4-1 5 3l2 9q0 3-4 1l-3-4H9l-3 4q-4 2-4-1ZM6 11h4M8 9v4M15 11h.2M18 10h.2",
    "医疗" to "M9 3h6v6h6v6h-6v6H9v-6H3V9h6Z",
    "学习" to "M2 5q5-2 10 1 5-3 10-1v14q-5-2-10 1-5-3-10-1ZM12 6v14",
    "通讯" to "M6 3h12v18H6ZM11 18h2M10 6h4",
    "人情" to "M4 10h16v11H4ZM3 7h18v4H3ZM12 7v14M12 7Q0 6 7 2q3-1 5 5Q24 6 17 2q-3-1-5 5",
    "旅行" to "M2 14l8-5v-5q2-4 4 0v5l8 5v2l-8-2v5l2 2H8l2-2v-5l-8 2Z",
    "宠物" to "M5 18q7-14 14 0 0 4-7 2-7 2-7-2M5 9a1.5 2 0 1 0 .01 0M10 4a1.5 2 0 1 0 .01 0M16 4a1.5 2 0 1 0 .01 0M21 9a1.5 2 0 1 0 .01 0",
    "其他" to "M4 4h6v6H4ZM14 4h6v6h-6ZM4 14h6v6H4ZM14 14h6v6h-6Z",
    "工资" to "M3 7h18v13H3ZM9 7V4h6v3M3 12h18M11 12v2h2v-2",
    "理财" to "M3 20V4M3 20h18M6 15l5-6 4 3 6-7M16 5h5v5",
    "退款" to "M4 9h10q7 0 7 5 0 6-7 6H7M9 4L4 9l5 5",
    "微信" to "M4 16q-6-8 3-12 8-3 11 4M4 16l-1 4 5-3M11 18a7 6 0 1 1 9-1l1 4-4-2Q13 20 11 18M13 13h.2M17 13h.2",
    "银行卡" to "M3 5h18v14H3ZM3 10h18M6 15h4"
)
@Composable
fun IconLine(name: String, color: Color=Ink, size: Int=22, label: String?=null, width:Float=1.8f) {
    val code = paths[when(name){"收款","现金","支付宝"->"budget";"信用卡"->"银行卡";"奖金"->"人情";else->name}] ?: paths.getValue("其他")
    val path = remember(code) { PathParser.createPathFromPathData(code)!!.asComposePath() }
    Canvas(Modifier.size(size.dp).semantics { if(label!=null) contentDescription=label }) {
        val k = this.size.width / 24f
        scale(k,k,Offset.Zero) { drawPath(path,color,style=Stroke(width,cap=StrokeCap.Round,join=StrokeJoin.Round)) }
    }
}
@Composable
fun TapIcon(name:String,label:String,color:Color=Ink,size:Int=22,box:Int=42,onClick:()->Unit) {
    Box(Modifier.size(box.dp).clip(CircleShape).clickable(onClick=onClick),contentAlignment=Alignment.Center) {
        IconLine(name,color,size,label)
    }
}
val palette = listOf(Color(0xFFE58D39), Color(0xFFDE716D),Color(0xFF408DD3),Color(0xFF1C9C80),
    Color(0xFF9275CE),Color(0xFFE96885),Color(0xFF537CCD),Color(0xFF35AAB9),Color(0xFFDD7595),
    Color(0xFF439F69),Color(0xFFAA7543),Color(0xFF758A83))
fun tint(name:String): Color = when(name) {
    "微信","工资","收款" -> Green
    "支付宝","理财" -> palette[2]
    "银行卡","信用卡","奖金" -> palette[1]
    "现金","退款" -> palette[0]
    else -> palette.getOrNull(expenses.indexOf(name)) ?: Green
}
@Composable
fun Disc(name:String, color:Color=tint(name),size:Int=42,selected:Boolean=false) {
    Box(Modifier.size(size.dp).background(if(selected) Green else color.copy(alpha=.12f),CircleShape), contentAlignment=Alignment.Center) {
        IconLine(name,if(selected) White else color,(size*.52f).toInt())
    }
}
@Composable
fun Txt(s:String,sp:Int=14,c:Color=Ink,w:FontWeight=FontWeight.Normal,mod:Modifier=Modifier,lines:Int=1) {
    Text(s,mod,color=c,fontSize=sp.sp,fontWeight=w,maxLines=lines,overflow=TextOverflow.Ellipsis,lineHeight=(sp*1.42f).sp)
}
@Composable
fun Gap(n:Int) { Spacer(Modifier.size(n.dp)) }
@Composable
fun CardBox(mod:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    Column(mod.fillMaxWidth().clip(round).background(White),content=content)
}
@Composable
fun Action(text:String,mod:Modifier=Modifier,primary:Boolean=true,enabled:Boolean=true,click:()->Unit){
    val bg = if(primary) Green else Mint
    Box(mod.height(50.dp).clip(RoundedCornerShape(16.dp)).background(if(enabled) bg else Line)
        .clickable(enabled=enabled,onClick=click).padding(horizontal=16.dp),contentAlignment=Alignment.Center){
        Txt(text,16,if(!enabled) Muted else if(primary) White else Forest,Semi)
    }
}
@Composable
fun RowScope.Push() = Spacer(Modifier.weight(1f))
@Composable
fun ItemRow(icon:String,title:String,desc:String="",tail:String="",color:Color=Green,click:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=click).padding(horizontal=16.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
        Disc(icon,color,36); Gap(12)
        Column(Modifier.weight(1f)) {
            Txt(title,15,Ink,Medium)
            if(desc.isNotBlank()) { Gap(2); Txt(desc,12,Muted,lines=4) }
        }
        if(tail.isNotBlank()) { Gap(6); Txt(tail,13,Green) }
        Gap(4); IconLine("next",Muted,16)
    }
}
@Composable
fun SwitchRow(icon:String,title:String,desc:String="",on:Boolean,toggle:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().clickable { toggle(!on) }.padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
        Disc(icon,Green,36);Gap(12)
        Column(Modifier.weight(1f)) {
            Txt(title,15,Ink,Medium)
            if(desc.isNotEmpty()) Txt(desc,12,Muted,lines=5)
        }
        Gap(8)
        Switch(on,toggle,colors=SwitchDefaults.colors(checkedTrackColor=Green,uncheckedTrackColor=Line,uncheckedBorderColor=Line))
    }
}
@Composable
fun Choices(items:List<String>, index:Int,mod:Modifier=Modifier,click:(Int)->Unit) {
    Row(mod.clip(RoundedCornerShape(14.dp)).background(Color(0xFFE9EFEB)).padding(3.dp)) {
        items.forEachIndexed { i, text ->
            Box(Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(11.dp)).background(if(i==index) White else Color.Transparent)
                .clickable { click(i) },contentAlignment=Alignment.Center) {
                Txt(text,13,if(i==index) Forest else Muted,if(i==index) Semi else Medium)
            }
        }
    }
}
@Composable
fun Bar(progress: Float, color: Color=Green) {
    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Line)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f,1f)).fillMaxHeight().clip(CircleShape).background(color))
    }
}
