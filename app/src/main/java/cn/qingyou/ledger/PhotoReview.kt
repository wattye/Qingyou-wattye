package cn.qingyou.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ReviewLine(val bill:Bill,val known:Boolean,val checked:Boolean=false,val inferredTime:Boolean=false,
                              val checkAmount:Boolean=false) {
    fun changeDirection(incoming:Boolean,data:Ledger):ReviewLine {
        if(known && incoming==bill.income) return this
        val category=data.categories(bill.book,incoming).resolve(categoryFor(bill.merchant,incoming))
        return copy(bill=bill.copy(income=incoming,category=category),known=true,checked=false)
    }
}
private fun Bill.similarKey()=Triple(date,income,amount)

@Composable fun PhotoReview(u:Ui,entry:Entry) {
    val lines=entry.batch
    val position=rememberLazyListState()
    var editing by remember { mutableIntStateOf(-1) }
    var deleting by remember { mutableIntStateOf(-1) }
    var saving by remember { mutableStateOf(false) }
    fun close() { if(!saving) lines.clear() }
    BackHandler { if(editing>=0) editing=-1 else close() }
    if(deleting in lines.indices) {
        val index=deleting
        val b=lines[index].bill
        val title=b.merchant.ifBlank { "第 "+(index+1)+" 笔" }
        val after=if(lines.size==1) "删除后返回记账草稿。" else "其他识别结果保留。"
        ConfirmRemoval("删除识别条目？","从本次核对中移除「$title」¥${u.amount(b.amount)}。$after 原图和已入账账单不受影响。",
            "确认删除",back={deleting=-1}) {
            if(deleting==index && !saving) {
                deleting=-1
                lines.removeAt(index)
            }
        }
    }
    if(editing>=0) {
        val old=lines[editing]
        val detail=remember(editing) { Entry(old.bill) }
        BillForm(u,detail,onCategoryChange={ income,from,to ->
            fun Bill.rename()=if(this.income==income && category==from) copy(category=to) else this
            entry.draft=entry.draft.rename()
            lines.indices.forEach { i ->
                val line=lines[i]
                val updated=line.bill.rename()
                if(updated!=line.bill) lines[i]=line.copy(bill=updated,checked=false)
            }
        }) { result ->
            val current=lines[editing]
            if(result!=null) lines[editing]=current.copy(bill=result,checked=current.checked && result==current.bill,
                inferredTime=current.inferredTime && result.time==current.bill.time)
            editing=-1
        }
        return
    }
    val existing=remember(u.data,entry.draft.book) {
        u.data.bills.filter { it.book==entry.draft.book }.map { it.similarKey() }.toSet()
    }
    val counts=lines.filter {it.known}.groupingBy { it.bill.similarKey() }.eachCount()
    fun suspect(line:ReviewLine):Boolean {
        val key=line.bill.similarKey()
        return line.known && (key in existing || (counts[key] ?: 0)>1)
    }
    val alternative=entry.oneBill && lines.size>1
    fun large(line:ReviewLine)=line.bill.amount>=1_000_000L
    fun manual(line:ReviewLine)=alternative || !line.known || line.bill.account.isBlank() || suspect(line) || large(line) || line.checkAmount
    val chosen=lines.filter { it.checked && it.known }.map {it.bill}
    fun save() {
        if(saving || chosen.isEmpty() || alternative && chosen.size>1) return
        saving=true
        u.runDb {
            try {
                u.db.savePictures(chosen)
                withContext(Dispatchers.Main) {
                    u.edit=null
                    if(u.page.isEmpty()) { u.day=chosen.first().date; u.tab=0 }
                    u.say("已保存 "+chosen.size+" 笔")
                }
            } finally { withContext(Dispatchers.Main) {saving=false} }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header("核对账单",::close,54) {
            if(chosen.isNotEmpty() || lines.any { !manual(it) }) TextButton(enabled=!saving,onClick={
                val clear=chosen.isNotEmpty()
                lines.indices.forEach { i->
                    val line=lines[i]
                    lines[i]=line.copy(checked=!clear && !manual(line))
                }
            }) { Txt(if(chosen.isEmpty())"勾选明确项" else "清空勾选",14,Green,Semi) }
        }
        Column(Modifier.padding(horizontal=18.dp)) {
            Txt((if(alternative)"同一笔有多个候选金额" else "识别到 "+lines.size+" 笔")+"  ·  "+entry.draft.book,16,Ink,Bold)
            Gap(4)
            Txt(when {
                alternative -> "请只选实付或总额，点金额可修改。"
                entry.oneBill -> "同一笔只计一次。请核对总额，勾选后保存。"
                else -> "只保存勾选的账单。点金额可修改，请核对收支和日期。"
            },13,Muted,lines=3)
            Gap(10)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=position,contentPadding=PaddingValues(horizontal=14.dp,vertical=4.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            itemsIndexed(lines) { i,line ->
                val b=line.bill
                CardBox {
                    Row(Modifier.fillMaxWidth().padding(end=14.dp,top=9.dp),verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=line.checked,enabled=line.known && b.account.isNotBlank() && !saving,onCheckedChange={ checked ->
                            if(alternative && checked) lines.indices.forEach { k->lines[k]=lines[k].copy(checked=false) }
                            lines[i]=line.copy(checked=checked)
                        })
                        Column(Modifier.weight(1f).clickable(enabled=!saving && line.known){editing=i}.padding(vertical=4.dp)) {
                            Txt(b.merchant.ifBlank { "第 "+(i+1)+" 笔" },16,Ink,Semi)
                            Txt((if(line.inferredTime)"录入时间 " else "")+b.time.local().fmt("MM-dd HH:mm")+" · "+b.account.ifEmpty { "未选账户" },12,Muted)
                        }
                        Gap(6)
                        Column(Modifier.clickable(enabled=!saving && line.known) {editing=i}.padding(vertical=6.dp),
                            horizontalAlignment=Alignment.End) {
                            val sign=if(!line.known)"¥ " else if(b.income)"+" else "−"
                            Txt(sign+money(b.amount),18,if(line.known && b.income)Green else Ink,Bold)
                            Txt(if(line.known)b.category+" · 修改" else "方向不明",12,if(line.known)Muted else Coral)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(start=14.dp,end=5.dp,top=4.dp,bottom=9.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            if(!line.known) Txt("请选择收支",12,Coral)
                            else if(b.account.isBlank()) Txt("点金额选择账户",12,Coral)
                            else if(line.checkAmount) Txt("请仔细核对金额",12,Coral,Medium,lines=2)
                            else if(suspect(line)) Txt("同日同额，可能重复",12,Coral,Medium,lines=2)
                            else if(large(line)) Txt("大额，请单独核对",12,Coral,Medium,lines=2)
                            else Txt(if(line.checked)"已勾选" else "待核对",12,if(line.checked)Green else Muted)
                        }
                        Choices(listOf("支出","收入"),if(!line.known)-1 else if(b.income)1 else 0,Modifier.width(144.dp)) {
                            if(!saving) lines[i]=line.changeDirection(it==1,u.data)
                        }
                        TapIcon("del","删除第"+(i+1)+"笔识别结果",Coral,18,44) { if(!saving) deleting=i }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(White).padding(horizontal=16.dp,vertical=12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Txt("支出 ¥"+money(chosen.total(false)),14,Ink,Semi,Modifier.weight(1f))
                Txt("收入 ¥"+money(chosen.total(true)),14,Green,Semi,Modifier.weight(1f))
            }
            Gap(10)
            Action(if(saving)"正在保存" else "保存已选 "+chosen.size+" 笔",Modifier.fillMaxWidth(),enabled=chosen.isNotEmpty() && !saving,click=::save)
        }
    }
}
