package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import java.time.*

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.*
import java.util.Locale

@Composable
fun Stats(u:Ui) {
    val year=u.statsYear
    val income=u.statsIncome
    val categories=u.data.categories(u.book,income)
    val list=if(year) u.all.filter {it.date.year==u.month.year} else u.bills
    val filtered=list.filter {it.income==income}
    val total=filtered.total(income)
    val groups=filtered.groupBy {it.category}.mapValues {it.value.total(income)}.toList().sortedByDescending {it.second}
    val bars=List(if(year)12 else u.month.lengthOfMonth()){ i->
        filtered.filter{ (if(year) it.date.monthValue else it.date.dayOfMonth)==i+1 }.total(income)
    }
    val max=bars.maxOrNull()?.coerceAtLeast(1) ?: 1L
    val tag=if(income)"收入" else "支出"
    Column {
        BookTitle(u,"收支统计")
        Column(Modifier.fillMaxSize().verticalScroll(u.statsScroll).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                MonthPick(u,year=year);Push()
                Choices(listOf("按月","按年"),if(year)1 else 0,Modifier.width(127.dp)){u.statsYear=it==1}
            }
            CardBox {
                Row(Modifier.fillMaxWidth().padding(17.dp),verticalAlignment=Alignment.CenterVertically){
                    Txt("分类占比",17,Ink,Bold);Push()
                    Choices(listOf("支出","收入"),if(income)1 else 0,Modifier.width(126.dp)){u.statsIncome=it==1}
                }
                Box(Modifier.align(Alignment.CenterHorizontally).size(187.dp),contentAlignment=Alignment.Center){
                    Canvas(Modifier.fillMaxSize().padding(12.dp)){
                        val stroke=Stroke(width=21.dp.toPx())
                        drawCircle(Line,style=stroke)
                        var angle=-90f
                        groups.forEach { (cat,value)->
                            val sweep=value*360f/total
                            val pad=if(groups.size>1) minOf(2.1f,sweep*.18f) else 0f
                            drawArc(tint(categories.icon(cat)),angle+pad/2,sweep-pad,false,style=stroke)
                            angle+=sweep
                        }
                    }
                    Column(horizontalAlignment=Alignment.CenterHorizontally){
                        Txt("总"+tag+" (元)",12,Muted);Gap(3)
                        Txt(u.amount(total),if(u.amount(total).length>10)15 else 21,Ink,Bold)
                        Txt(filtered.size.toString()+" 笔",12,Muted)
                    }
                }
                Gap(15)
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp)){
                    val plus=list.total(true);val minus=list.total(false)
                    listOf("收入" to plus,"支出" to minus,"结余" to plus-minus).forEach { (name,n)->
                        Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                            Txt(name,12,Muted);Gap(3);Txt(u.amount(n),if(u.amount(n).length>10)12 else 15,Ink,Semi)
                        }
                    }
                }
                Gap(18)
            }
            CardBox {
                Column(Modifier.padding(18.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Txt(tag+"趋势",17,Ink,Bold);Push()
                        if(total>0) Txt("最高  ¥"+u.amount(max),12,Muted)
                    }
                    Gap(18)
                    Canvas(Modifier.fillMaxWidth().height(92.dp)){
                        val step=size.width/bars.size
                        repeat(3){ val y=size.height*it/2
                            drawLine(Line,Offset(0f,y),Offset(size.width,y),1.dp.toPx()) }
                        bars.forEachIndexed { i,n->
                            val h=size.height*(n.toFloat()/max)
                            if(n>0)drawRoundRect(if(n==max) Green else Color(0xFF81C8A9),Offset((i+.18f)*step,size.height-h),Size(step*.64f,h),CornerRadius(3.dp.toPx()))
                        }
                    }
                    Gap(6)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        (if(year) listOf("1月","4月","7月","10月","12月") else listOf("1日","8日","15日","22日",bars.size.toString()+"日")).forEach { Txt(it,11,Muted) }
                    }
                }
            }
            CardBox {
                Txt(tag+"排行",17,Ink,Bold,Modifier.padding(18.dp))
                if(groups.isEmpty()) Txt("本期暂无"+tag+"记录",14,Muted,mod=Modifier.padding(start=18.dp,bottom=20.dp))
                groups.forEach { (cat,n)->
                    val icon=categories.icon(cat)
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel="查看分类明细") {
                        u.categoryView=CategoryView(u.book,cat,income,u.month,year)
                        u.page="分类明细"
                    }.padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Disc(icon);Gap(12)
                        Column(Modifier.weight(1f)){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Txt(cat,14,Ink,Semi,Modifier.weight(1f),2);Gap(8)
                                Txt(String.format(Locale.CHINA,"%.1f%%",n*100.0/total),12,Muted);Gap(10)
                                Txt(u.amount(n),15,Ink,Semi)
                            }
                            Gap(8);Bar(n.toFloat()/total,tint(icon))
                        }
                    }
                }
                Gap(8)
            }
            Gap(8)
        }
    }
}
@Composable
fun Assets(u:Ui,swipe:SwipeDeleteState) {
    val balances=remember(u.data,u.book) { u.data.balances(u.book) }
    val accounts=u.data.accounts(u.book)
    var adding by remember { mutableStateOf(false) }
    var deleting by remember(u.book) { mutableStateOf<String?>(null) }
    if(adding) ItemDialog(u,u.book,ItemKind.ACCOUNT,close={adding=false},onSaved=u::openAccount)
    deleting?.let { ItemDialog(u,u.book,ItemKind.ACCOUNT,it,close={deleting=null},deleteOnly=true) }
    Column {
        BookTitle(u,"我的资产")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=16.dp)) {
            Column(Modifier.fillMaxWidth().clip(round).background(Forest).padding(20.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically){
                    Txt("账本净资产 (元)",14,White.copy(.85f));Gap(4)
                    TapIcon(if(u.hide)"hide" else "eye","显示或隐藏金额",White,18,32){u.flag("hide",!u.hide)}
                }
                CardAmount(u.amount(balances.values.sum()),31,Modifier.fillMaxWidth());Gap(16)
                Row {
                    listOf("总资产" to balances.values.filter{it>0}.sum(),"总负债" to -balances.values.filter{it<0}.sum()).forEach{ (label,n)->
                        Column(Modifier.weight(1f)){Txt(label,12,Lime);Gap(3);CardAmount(u.amount(n),17,Modifier.fillMaxWidth())}
                    }
                }
            }
            Gap(14)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Txt("账户余额",17,Ink,Bold,Modifier.padding(start=4.dp));Push()
                AddItemButton("新增账户"){adding=true}
            }
            Gap(10)
            CardBox {
                if(balances.isEmpty()) Empty("暂无账户","点「新增账户」创建，或到「分类与账户」恢复")
                balances.forEach { (a,n)->
                    key(a) {
                        SwipeDeleteRow(a,swipe,{deleting=a}) {
                            Row(Modifier.fillMaxWidth().clickable { u.openAccount(a) }
                                .padding(horizontal=15.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically){
                                Disc(accounts.icon(a));Gap(13);Txt(a,15,Ink,Medium,Modifier.weight(1f),2);Gap(6);Txt(u.amount(n),16,if(n<0) Coral else Ink,Semi);Gap(8);IconLine("next",Muted,16)
                            }
                        }
                    }
                }
            }
            Gap(13);Txt("点账户查看明细，在右上角编辑名称和余额。左滑账户可删除，历史账单保留。",12,Muted,mod=Modifier.padding(horizontal=5.dp),lines=5);Gap(20)
        }
    }
}
@Composable
fun Budgets(u:Ui) {
    val bills=u.bills
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=16.dp)){
        MonthPick(u);Gap(10)
        CardBox {
            val archived=u.data.categories(u.book,false).deleted.map { it.name }.filter { u.data.budget(u.book,u.month,it)>0 }
            (listOf("")+u.data.options(u.book,ItemKind.EXPENSE)+archived).forEach { cat->
                val limit=u.data.budget(u.book,u.month,cat)
                val spent=bills.filter { cat=="" || it.category==cat }.total(false)
                val over=limit>0&&spent>limit
                Column(Modifier.fillMaxWidth().clickable {u.dialog="预算-"+cat}.padding(horizontal=16.dp,vertical=14.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Disc(cat.ifEmpty{"budget"},size=36);Gap(12)
                        Column(Modifier.weight(1f)){
                            Txt(cat.ifEmpty{"月度总预算"},15,Ink,Semi,lines=2)
                            Txt("已用 "+u.amount(spent)+(if(over)"  超支 "+u.amount(spent-limit) else ""),12,if(over) Coral else Muted)
                        }
                        Txt(if(limit>0)u.amount(limit) else "设置",14,Green,Medium);Gap(4);IconLine("next",Muted,15)
                    }
                    if(limit>0){Gap(10);Bar(spent.toFloat()/limit,if(over)Coral else Green)}
                }
            }
        }
        Gap(20)
    }
}
