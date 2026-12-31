package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import java.time.YearMonth

data class CategoryView(val book:String, val name:String, val income:Boolean, val month:YearMonth, val yearly:Boolean) {
    fun records(ledger:Ledger) = ledger.bills.filter {
        !it.pending && it.book==book && it.income==income && it.category==name &&
            (if(yearly) it.date.year==month.year else YearMonth.from(it.date)==month)
    }
}

@Composable
fun CategoryDetail(u:Ui,view:CategoryView) {
    val records=remember(u.data,view) { view.records(u.data) }
    val tag=if(view.income) "收入" else "支出"
    val period=if(view.yearly) "${view.month.year}年" else "${view.month.year}年${view.month.monthValue}月"
    Column(Modifier.fillMaxSize()) {
        Header(tag+"明细",u::back) {
            TapIcon(if(u.hide)"hide" else "eye","显示或隐藏金额",Green,20){u.flag("hide",!u.hide)}
        }
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=22.dp)) {
            item {
                Column(Modifier.fillMaxWidth().background(Forest,round).padding(18.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Txt(view.name,18,White,Semi,Modifier.weight(1f),lines=3)
                        Gap(8);Txt(period,13,Lime,Medium)
                    }
                    Gap(12)
                    Txt(tag+"合计 (元)",13,White.copy(.85f))
                    CardAmount(u.amount(records.total(view.income)),32,Modifier.fillMaxWidth())
                    Gap(8)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Txt(view.book,13,White.copy(.85f),mod=Modifier.weight(1f),lines=2)
                        Gap(8);Txt("共 "+records.size+" 笔",13,White)
                    }
                }
                Gap(18)
            }
            if(records.isEmpty()) item { Empty("本期暂无"+tag+"记录") }
            else billGroups(u,records)
        }
    }
}
