package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun DayHeader(u:Ui,bills:List<Bill>,open:()->Unit) {
    val day=u.day
    val isToday=day==u.today
    val income=bills.total(true)
    val expense=bills.total(false)
    val totals=listOfNotNull(
        if(income>0) "收 "+u.amount(income) to Green else null,
        if(expense>0) "支 "+u.amount(expense) to Muted else null
    )
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom=6.dp)) {
        val scale=LocalDensity.current.fontScale
        val space=if(isToday) 175 else 202
        val wrap=totals.isNotEmpty() && maxWidth.value < (space+totals.sumOf { it.first.length*8 })*scale
        Column {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.heightIn(min=44.dp).roundClick(action=open).padding(horizontal=5.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    IconLine("calendar",Green,17,"选择日期")
                    Gap(5)
                    Txt(day.dayLabel(),14,Forest,Semi)
                    Gap(3)
                    IconLine("down",Green,14)
                }
                if(isToday) Txt("今天",13,Muted,Medium,Modifier.padding(start=3.dp))
                else Txt("回到今天",13,Green,Medium,Modifier.roundClick{u.day=u.today}.padding(horizontal=6.dp,vertical=12.dp))
                Push()
                if(!wrap) totals.forEach { (text,color)-> Txt(text,12,color,mod=Modifier.padding(start=9.dp,end=3.dp)) }
            }
            if(wrap) {
                Row(Modifier.fillMaxWidth().padding(start=5.dp,bottom=6.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    totals.forEach { (text,color)-> Txt(text,12,color,mod=Modifier.weight(1f,false),lines=2) }
                }
            }
        }
    }
}

@Composable
fun LedgerCalendar(u:Ui,close:()->Unit) {
    var month by remember { mutableStateOf(u.month) }
    var chooseMonth by remember { mutableStateOf(false) }
    val recorded=remember(u.data,u.book) { u.all.mapTo(mutableSetOf()) { it.date } }
    fun select(date:LocalDate) { u.day=date; close() }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Box(Modifier.padding(horizontal=16.dp,vertical=24.dp).widthIn(max=400.dp)) {
            CardBox {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=14.dp,vertical=12.dp)) {
                    if(chooseMonth) {
                        MonthGrid(month) { month=it; chooseMonth=false }
                    } else {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.SpaceBetween) {
                            TapIcon("left","上个月",Green,18,44) {
                                if(month>YearMonth.of(1970,1)) month=month.minusMonths(1)
                            }
                            Row(Modifier.roundClick { chooseMonth=true }.padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                                Txt("${month.year}年${month.monthValue}月",18,Ink,Bold)
                                Gap(5)
                                IconLine("down",Green,15,"选择年月")
                            }
                            TapIcon("next","下个月",Green,18,44) {
                                if(month<YearMonth.of(2099,12)) month=month.plusMonths(1)
                            }
                        }
                        Gap(8)
                        Row(Modifier.fillMaxWidth()) {
                            "一二三四五六日".forEach { name->
                                Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
                                    Txt(name.toString(),13,Muted,Medium)
                                }
                            }
                        }
                        Gap(6)
                        val offset=month.atDay(1).dayOfWeek.value-1
                        repeat((offset+month.lengthOfMonth()+6)/7) { week->
                            Row(Modifier.fillMaxWidth()) {
                                repeat(7) { column->
                                    val n=week*7+column-offset+1
                                    Box(Modifier.weight(1f).height(46.dp),contentAlignment=Alignment.Center) {
                                        if(n in 1..month.lengthOfMonth()) {
                                            val date=month.atDay(n)
                                            val active=date==u.day
                                            val today=date==u.today
                                            val marked=date in recorded
                                            Box(Modifier.fillMaxSize().roundClick { select(date) }.semantics {
                                                selected=active
                                                contentDescription=date.dayLabel()+(if(today)" 今天" else "")+(if(marked)" 有账单" else "")
                                            },contentAlignment=Alignment.Center) {
                                                val shape=RoundedCornerShape(13.dp)
                                                Box(Modifier.size(40.dp).clip(shape).background(when {
                                                    active->Forest
                                                    today->Mint
                                                    else->Color.Transparent
                                                }),contentAlignment=Alignment.Center) {
                                                    Txt(n.toString(),15,when {active->White; today->Forest; else->Ink },
                                                        if(active || today)Bold else Medium)
                                                    if(marked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom=4.dp)
                                                        .size(4.dp).background(if(active)Lime else Green,CircleShape))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Gap(8)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                    Gap(6)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        if(!chooseMonth) {
                            Gap(7)
                            Box(Modifier.size(6.dp).background(Green,CircleShape))
                            Gap(5)
                            Txt("有账单",12,Muted)
                        }
                        Push()
                        Txt("取消",14,Muted,Medium,Modifier.roundClick(action=close).padding(12.dp))
                        Gap(5)
                        Txt("回到今天",14,Forest,Semi,Modifier.clip(round).background(Mint)
                            .clickable { select(u.today) }.padding(horizontal=14.dp,vertical=10.dp))
                    }
                }
            }
        }
    }
}
