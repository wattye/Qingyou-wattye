package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import java.time.YearMonth

data class AccountView(val name:String, val month:YearMonth?=null, val filter:Int=0) {
    fun records(ledger:Ledger, book:String) = ledger.bills.filter {
        it.book==book && it.account==name && !it.pending && (month==null || YearMonth.from(it.date)==month)
    }
}

@Composable
fun AccountDetail(u:Ui) {
    val view=u.accountView
    val month=view.month
    val opening=u.data.opening(u.book,view.name)
    val balance=remember(u.data,u.book,view.name) { u.data.balances(u.book)[view.name] ?: 0L }
    val records=remember(u.data,u.book,view.name,month) { view.records(u.data,u.book) }
    val visible=records.filter { view.filter==0 || it.income==(view.filter==2) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    if(editing) ItemDialog(u,u.book,ItemKind.ACCOUNT,view.name,close={editing=false},allowDelete=false) {
        u.accountView=view.copy(name=it)
    }
    fun select(value:YearMonth?) { u.accountView=view.copy(month=value);picking=false }
    if(picking) AlertDialog(onDismissRequest={picking=false},title={Txt("选择月份",19,Ink,Bold)},
        text={ Column(Modifier.verticalScroll(rememberScrollState())) { MonthGrid(month ?: u.month,::select) } },
        confirmButton={TextButton(onClick={select(YearMonth.now())}){Text("回到本月")}},
        dismissButton={TextButton(onClick={picking=false}){Text("取消")}})
    Column(Modifier.fillMaxSize()) {
        Header(view.name+"明细",u::back) {
            TapIcon(if(u.hide)"hide" else "eye","显示或隐藏金额",Green,20){u.flag("hide",!u.hide)}
            TextButton(onClick={editing=true}) { Txt("编辑",15,Green,Semi) }
        }
        key(view) {
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=22.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().clip(round).background(Forest).padding(18.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Txt("当前余额 (元)",13,White.copy(.88f),Medium);Push()
                            Txt(u.book,13,Lime,Medium,Modifier.widthIn(max=150.dp))
                        }
                        Gap(3)
                        CardAmount(u.amount(balance),32,Modifier.fillMaxWidth())
                        Gap(9)
                        Row(Modifier.fillMaxWidth().roundClick{u.dialog="账户-"+view.name}.padding(vertical=6.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Txt("期初余额",13,White.copy(.86f));Gap(9)
                            CardAmount(u.amount(opening),15,Modifier.weight(1f))
                            Txt("设置",13,Lime,Medium);Gap(4);IconLine("next",Lime,14)
                        }
                    }
                    Gap(12)
                    CardBox {
                        Column(Modifier.padding(horizontal=14.dp,vertical=12.dp)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Choices(listOf("全部时间","按月"),if(month==null)0 else 1,Modifier.width(150.dp)) {
                                    select(if(it==0) null else month ?: u.month)
                                }
                                Push();Txt("共 "+records.size+" 笔",13,Muted)
                            }
                            if(month!=null) {
                                Gap(6)
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.SpaceBetween) {
                                    TapIcon("left","上个月",Green,16,38) {
                                        if(month>YearMonth.of(1970,1)) select(month.minusMonths(1))
                                    }
                                    Row(Modifier.roundClick{picking=true}.padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Txt("${month.year}年${month.monthValue}月",15,Ink,Semi)
                                        Gap(5);IconLine("down",Green,13)
                                    }
                                    TapIcon("next","下个月",Green,16,38) {
                                        if(month<YearMonth.of(2099,12)) select(month.plusMonths(1))
                                    }
                                }
                            }
                            Gap(12)
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                for(incoming in listOf(false,true)) {
                                    Column(Modifier.weight(1f)) {
                                        Txt(if(incoming)"收入合计" else "支出合计",12,Muted)
                                        val amount=u.amount(records.total(incoming))
                                        Txt(amount,if(amount.length>11) 14 else 19,if(incoming)Green else Ink,Bold,lines=2)
                                    }
                                }
                            }
                        }
                    }
                    Gap(15)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Txt("账单流水",17,Ink,Bold);Push()
                        Choices(listOf("全部","支出","收入"),view.filter,Modifier.width(166.dp)) {
                            u.accountView=view.copy(filter=it)
                        }
                    }
                    Gap(12)
                }
                if(visible.isEmpty()) item {
                    Empty("暂无"+listOf("账单","支出","收入")[view.filter],"只统计这个账户已确认的账单")
                } else billGroups(u,visible)
            }
        }
    }
}
