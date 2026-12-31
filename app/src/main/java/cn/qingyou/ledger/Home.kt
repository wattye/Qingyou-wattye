package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.*

// The same citrus motif appears on the ledger card, app header and empty receipt.
@Composable
fun Yuzu(mod:Modifier=Modifier) {
    Canvas(mod) {
        val k=size.minDimension/128f
        scale(k,k,Offset.Zero) {
            val p = Path().apply { moveTo(66f,38f);cubicTo(66f,12f,90f,2f,110f,7f);cubicTo(103f,27f,89f,39f,66f,38f);close() }
            drawPath(p,Color(0xFF98DE68))
            drawLine(Color(0xFF429E64),Offset(66f,37f),Offset(96f,15f),2f,StrokeCap.Round)
            rotate(-95f,Offset(67f,38f)){scale(.68f,.68f,Offset(67f,38f)){drawPath(p,Color(0xFF67BB72))}}
            val o=Offset(64f,77f)
            drawCircle(Color(0xFF8AC540),49f,o)
            drawCircle(Color(0xFFFAFFD7),46f,Offset(64f,74f))
            rotate(-19f,o) {
                repeat(8) { i->
                    val r=39f
                    val col=listOf(0xFFDAEF76,0xFFBAE354,0xFFCCEA62,0xFFE2F681)[i%4]
                    rotate(i*45f,Offset(64f,74f)){
                        drawArc(Color(col),2.5f,40f,true,Offset(64-r,74-r), Size(2*r,2*r))
                        drawOval(White.copy(.6f),Offset(85f,81f),Size(7f,3.5f))
                    }
                }
            }
            drawCircle(Color(0xFFFAFFD7),6f,Offset(64f,74f))
        }
    }
}
@Composable
fun BookTitle(u:Ui,title:String="") {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start=18.dp,end=10.dp),verticalAlignment=Alignment.CenterVertically) {
        if(title.isEmpty()){
            Row(Modifier.weight(1f).wrapContentWidth(Alignment.Start).roundClick { u.dialog="账本" }.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).background(Forest,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center) {
                    Yuzu(Modifier.size(26.dp))
                }
                Gap(9); Txt(u.book,20,Ink,Bold,Modifier.weight(1f,false));Gap(5);IconLine("down",Ink,16)
            }
        } else Txt(title,23,Ink,Bold,Modifier.weight(1f))
        if(title.isEmpty()) {
            TapIcon("search","搜索账单") { u.filter="";u.page="搜索账单" }
            Box {
                TapIcon("inbox","待确认") { u.page="待确认" }
                if(u.pending.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(9.dp).background(Coral,CircleShape))
            }
        } else Row(Modifier.widthIn(max=165.dp).roundClick{u.dialog="账本"}.padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
            Txt(u.book,14,Green,Medium,Modifier.weight(1f,false));Gap(5);IconLine("down",Green,15)
        }
    }
}
@Composable
fun MonthPick(u:Ui,white:Boolean=false,year:Boolean=false){
    val c=if(white) White else Ink
    Row(verticalAlignment=Alignment.CenterVertically) {
        TapIcon("left","上一期",c,15,32){if(u.month.year>1970 || (!year&&u.month.monthValue>1))u.month=u.month.minusMonths(if(year)12 else 1)}
        Txt(if(year) (u.month.year.toString()+"年") else (u.month.year.toString()+"年"+u.month.monthValue+"月"),15,c,Semi,
            Modifier.roundClick{u.dialog="月份"}.padding(horizontal=4.dp,vertical=6.dp))
        TapIcon("next","下一期",c,15,32){if(u.month.year<2099 || (!year&&u.month.monthValue<12))u.month=u.month.plusMonths(if(year)12 else 1)}
    }
}
@Composable
fun CardAmount(text:String, size:Int, mod:Modifier=Modifier, align:TextAlign=TextAlign.Start, color:Color=White) {
    BasicText(text,mod,maxLines=1,softWrap=false,
        style=TextStyle(color=color,fontWeight=if(size>20) Bold else Semi,textAlign=align),
        autoSize=TextAutoSize.StepBased(minFontSize=10.sp,maxFontSize=size.sp,stepSize=1.sp))
}

@Composable
fun Hero(u:Ui,bills:List<Bill>) {
    val expense=bills.total(false)
    val income=bills.total(true)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF106950),Color(0xFF075443))))) {
        Canvas(Modifier.matchParentSize()) {
            val w=size.width;val h=size.height
            drawCircle(White.copy(.038f),w*.46f,Offset(w*.99f,h*.64f))
            drawCircle(White.copy(.05f),w*.36f,Offset(w*.99f,h*.64f))
            drawCircle(Lime.copy(.5f),3.dp.toPx(),Offset(w*.91f,h*.28f))
            drawCircle(Lime.copy(.45f),2.dp.toPx(),Offset(w*.65f,h*.35f))
            listOf(Offset(w*.72f,h*.23f),Offset(w*.92f,h*.77f),Offset(w*.63f,h*.64f)).forEach {
                val r=5.dp.toPx()
                drawLine(Lime,it-Offset(r,0f),it+Offset(r,0f),1.6.dp.toPx(),StrokeCap.Round)
                drawLine(Lime,it-Offset(0f,r),it+Offset(0f,r),1.6.dp.toPx(),StrokeCap.Round)
            }
        }
        Yuzu(Modifier.align(Alignment.CenterEnd).padding(end=12.dp).fillMaxWidth(.32f).aspectRatio(1f).rotate(13f))
        Column(Modifier.padding(start=20.dp,end=18.dp,top=12.dp,bottom=19.dp)) {
            Row(Modifier.offset(x=(-9).dp),verticalAlignment=Alignment.CenterVertically) {
                MonthPick(u,true);Push()
                TapIcon(if(u.hide)"hide" else "eye","显示或隐藏金额",White.copy(.85f),19,34){u.flag("hide",!u.hide)}
            }
            Gap(7);Txt("本月支出 (元)",13,White.copy(.81f),Medium)
            val text=u.amount(expense)
            Txt(text,when { text.length>12 -> 23;text.length>9 -> 29;else -> 38 },White,Bold,Modifier.fillMaxWidth(.78f))
            Gap(13)
            Row {
                listOf("收入" to income,"结余" to income-expense).forEach { (label,n)->
                    Column(Modifier.weight(1f)) {
                        Txt(label,12,White.copy(.77f)); Gap(2); Txt(u.amount(n),if(u.amount(n).length>12) 14 else 18,White,Semi)
                    }
                }
            }
        }
    }
}
@Composable
fun Home(u:Ui,swipe:SwipeDeleteState) {
    var confirming by remember(swipe) { mutableStateOf<Bill?>(null) }
    confirming?.let { b ->
        DeleteBillDialog(u,b,onDismiss={confirming=null})
    }
    val bills=u.bills
    val budget=u.data.budget(u.book,u.month)
    val spent=bills.total(false)
    var filter by remember { mutableIntStateOf(0) }
    val daily=bills.filter { it.date==u.day }
    val visible=daily.filter { filter==0 || it.income==(filter==2) }
    var calendar by remember { mutableStateOf(false) }
    if(calendar) LedgerCalendar(u) { calendar=false }
    Column {
        BookTitle(u)
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=16.dp,end=16.dp,top=3.dp,bottom=22.dp)) {
            item { Hero(u,bills);Gap(12) }
            item {
                CardBox {
                    Row(Modifier.fillMaxWidth().height(72.dp),verticalAlignment=Alignment.CenterVertically) {
                        listOf("自动记账","本月预算").forEachIndexed { i,s ->
                            if(i==1) Box(Modifier.size(1.dp,30.dp).background(Line))
                            Row(Modifier.weight(1f).fillMaxHeight().clickable { u.page=if(i==0) "自动记账" else "预算管理" }
                                .padding(horizontal=13.dp),verticalAlignment=Alignment.CenterVertically) {
                                Disc(if(i==0)"auto" else "budget",if(i==0) Green else palette.first(),36);Gap(9)
                                Column(Modifier.weight(1f)){
                                    Txt(s,14,Ink,Semi); Gap(2)
                                    val desc=when {
                                        i==0 -> if(u.auto) "已开启" else if(u.enabled("auto")) "检查权限" else "去开启"
                                        budget==0L -> "去设置"
                                        else -> if(spent>budget)"已超支" else "已用 "+(spent*100/budget)+"%"
                                    }
                                    Txt(desc,12,if(i==0) Green else if(budget>0&&spent>budget) Coral else Muted)
                                }
                                IconLine("next",Muted,14)
                            }
                        }
                    }
                }
                if(u.pending.isNotEmpty()) {
                    Gap(10)
                    Row(Modifier.fillMaxWidth().background(Mint,round).roundClick { u.page="待确认" }.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                        IconLine("inbox",Green,18);Gap(8);Txt("有 "+u.pending.size+" 笔交易待确认",14,Green,Medium);Push();IconLine("next",Green,16)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start=3.dp,end=3.dp,top=17.dp,bottom=5.dp),verticalAlignment=Alignment.CenterVertically) {
                    Txt("账单流水",18,Ink,Bold); Push()
                    Choices(listOf("全部","支出","收入"),filter,Modifier.width(166.dp)){filter=it}
                }
            }
            item { DayHeader(u,daily) { calendar=true } }
            if(visible.isEmpty()) item {
                val which=if(u.day==u.today) "今天还没有" else "这天没有"
                Empty(which+listOf("账单","支出","收入")[filter],
                    if(daily.isNotEmpty()) "点「全部」查看当天的其他账单" else "点上方日期查看其他日子的流水",true)
            } else billRows(u,visible,swipe) { confirming=it }
        }
    }
}
@Composable
fun Empty(title:String,detail:String="",art:Boolean=false) {
    Column(Modifier.fillMaxWidth().clip(round).background(White).padding(vertical=if(art) 29.dp else 26.dp,horizontal=16.dp),horizontalAlignment=Alignment.CenterHorizontally){
        if(art) Box(Modifier.size(112.dp,87.dp),contentAlignment=Alignment.Center){
            Box(Modifier.size(105.dp,68.dp).rotate(-9f).background(Color(0xFFEDF6E8),CircleShape))
            Column(Modifier.size(52.dp,66.dp).rotate(-10f).background(White,RoundedCornerShape(9.dp))
                .border(1.5.dp,Color(0xFFB4D6BE),RoundedCornerShape(9.dp)).padding(10.dp)) {
                repeat(3){Gap(7);Box(Modifier.size(if(it==2) 17.dp else 30.dp,3.dp).background(Color(0xFFBDDAC7),CircleShape))}
            }
            Yuzu(Modifier.align(Alignment.BottomEnd).size(52.dp).rotate(12f))
        } else Disc("list",Green,46)
        Gap(10);Txt(title,15,Ink,Semi)
        if(detail.isNotEmpty()) { Gap(5); Txt(detail,13,Muted,lines=3) }
    }
}
fun LazyListScope.billGroups(u:Ui, list:List<Bill>) {
    val today = LocalDate.now()
    list.groupBy { it.date }.forEach { (date,items) ->
        val name= when(date) { today->"今天";today.minusDays(1)->"昨天";else->"周"+"一二三四五六日"[date.dayOfWeek.value-1] }
        item {
            Row(Modifier.fillMaxWidth().padding(start=4.dp,end=4.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
                val year=if(date.year==today.year) "" else "${date.year}年"
                Txt(year+date.dayLabel()+"  "+name,13,Muted,Medium)
                Push()
                if(items.total(true)>0) Txt("收 "+u.amount(items.total(true)),12,Green)
                Gap(10);if(items.total(false)>0) Txt("支 "+u.amount(items.total(false)),12,Muted)
            }
        }
        billRows(u,items)
        item { Gap(18) }
    }
}
private fun LazyListScope.billRows(u:Ui,items:List<Bill>,swipe:SwipeDeleteState?=null,onDelete:(Bill)->Unit={}) {
    itemsIndexed(items,key={_,b->b.id}) { i,b ->
        val t=if(i==0) 20.dp else 0.dp
        val e=if(i==items.lastIndex) 20.dp else 0.dp
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(t,t,e,e)).background(White)) {
            if(swipe==null) BillRow(u,b) else SwipeDeleteRow(b.id.toString(),swipe,{onDelete(b)}) { BillRow(u,b) }
        }
    }
}
@Composable
fun BillRow(u:Ui,b:Bill) {
    Row(Modifier.fillMaxWidth().clickable { u.edit=b }.padding(horizontal=14.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
        Disc(b.category);Gap(12)
        Column(Modifier.weight(1f)) {
            Txt(b.name,15,Ink,Semi);Gap(4)
            val tag=if(b.source=="手动") "" else " · 自动"
            val detail=if(u.page=="账户明细") b.time.local().fmt("HH:mm")+" · "+(if(b.name==b.category) b.accountLabel else b.category)
                else (if(b.pending) b.book+" · " else "")+b.time.local().fmt(if(u.page=="") "HH:mm" else "yy/MM/dd HH:mm")+" · "+b.accountLabel
            Txt(detail+tag,11,Muted)
            if(b.pending && b.note!="") Txt(b.note,12,Coral)
        }
        Gap(6);Txt((if(b.income) "+" else "−")+u.amount(b.amount),17,if(b.income) Green else Ink,Semi)
    }
}
