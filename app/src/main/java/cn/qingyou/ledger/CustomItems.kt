package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AddItemButton(label:String, click:()->Unit) {
    Row(Modifier.background(Mint,CircleShape).roundClick(20,click).padding(horizontal=11.dp,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically) {
        IconLine("plus",Green,15);Gap(4);Txt(label,13,Forest,Semi)
    }
}

@Composable
fun ItemDialog(u:Ui, book:String, kind:ItemKind, original:String?=null, close:()->Unit,
               deleteOnly:Boolean=false, allowDelete:Boolean=true,
               onRemoved:()->Unit={}, onSaved:(String)->Unit={}) {
    var name by remember { mutableStateOf(original.orEmpty()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(deleteOnly) }
    val value=name.trim()
    val label=kind.title
    val category=kind!=ItemKind.ACCOUNT
    val editingAccount=!category && original!=null && !deleteOnly
    val before=remember { if(editingAccount) u.data.balances(book)[original] else null }
    val initialText=remember { if(before==null || u.hide) "" else decimal(before) }
    var amount by remember { mutableStateOf(initialText) }
    val stored=u.data.items.filter { it.book==book && it.kind==kind }
    val source=stored.firstOrNull { it.name==original }?.original ?: original
    fun cancel() {
        if(!busy) {
            if(deleting && !deleteOnly) { deleting=false;error="" } else close()
        }
    }
    fun submit() {
        if(busy) return
        var balance:LedgerDb.BalanceChange?=null
        if(!deleting) {
            if(!value.validItemName()) { error="请输入 1 至 16 个字符";return }
            if(stored.any { it.hidden && !it.purged && it.name.normal()==value.normal() }) {
                error="此${label}已删除，可在「我的 → 分类与账户」恢复";return
            }
            val freshDefault=original==null && stored.any { it.purged && it.name==value }
            if((value in kind.defaults && value!=source && !freshDefault) ||
                u.data.options(book,kind).any { it!=original && it.normal()==value.normal() }) {
                error="这个名称已在使用";return
            }
            if(before!=null && amount!=initialText) {
                val after=balanceCents(amount)
                if(after==null) { error="请输入有效余额，最多保留两位小数";return }
                if(after!=before) balance=LedgerDb.BalanceChange(before,after)
            }
            if(value==original && balance==null) { close();return }
        }
        busy=true
        u.runDb {
            try {
                if(deleting) u.db.hideItem(book,kind,requireNotNull(original),true)
                else u.db.saveItem(CustomItem(book,kind,value),original,balance)
                withContext(Dispatchers.Main) {
                    if(category && !deleting && original!=null) {
                        u.categoryView?.let { view ->
                            if(view.book==book && categoryKind(view.income)==kind && view.name==original)
                                u.categoryView=view.copy(name=value)
                        }
                    }
                    close()
                    if(deleting) onRemoved() else onSaved(value)
                }
            } catch(_:LedgerDb.StaleBalance) {
                withContext(Dispatchers.Main) { error="余额已变动，请取消后重新打开编辑并核对。" }
            } catch(_:LedgerDb.OpeningOutOfRange) {
                withContext(Dispatchers.Main) { error="调整后的期初余额超出范围，请核对金额。" }
            } finally { withContext(Dispatchers.Main) { busy=false } }
        }
    }
    AlertDialog(onDismissRequest=::cancel,
        title={ Txt(when {deleting && !category->"删除账户？";deleting->"删除$label？";editingAccount->"编辑账户";original==null->"新增$label";else->"重命名$label"},19,Ink,Bold) },
        text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if(deleting && !category) {
                    Txt("确认从「$book」删除「$original」？",16,Ink,Medium,lines=5)
                    Gap(10)
                    Txt("该账户将从资产和记账列表移除，余额不再计入资产或负债。历史账单和期初余额保留。",14,Ink,lines=8)
                    Gap(10)
                    Txt("可在「我的 → 分类与账户 → 资产账户」恢复。",13,Muted,lines=4)
                } else if(deleting) Txt("确认从「$book」删除「$original」？历史账单和预算会保留，可在「我的 → 分类与账户」恢复。",15,Ink,lines=7)
                else {
                    OutlinedTextField(name,{ if(it.length<=16) { name=it;error="" } },singleLine=true,enabled=!busy,
                        label={ Text("名称") },placeholder={ Text(when(kind) {
                            ItemKind.ACCOUNT->"例如 工资卡、零钱通"
                            ItemKind.INCOME->"例如 兼职、稿费"
                            ItemKind.EXPENSE->"例如 房租、健身"
                        }) })
                    Gap(8)
                    if(editingAccount) {
                        OutlinedTextField(amount,{ if(it.length<=16) { amount=it;error="" } },singleLine=true,enabled=!busy,
                            label={Text("当前余额（元）")},placeholder={ Text(if(u.hide)"留空保持不变" else "0.00") },
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
                            trailingIcon={if(amount.isNotEmpty()) TapIcon("close","清空余额输入",Muted,17,36){ if(!busy) {amount="";error=""} }})
                        TextButton(enabled=!busy,onClick={amount=if(amount.startsWith("-")) amount.drop(1) else "-"+amount;error=""}) {
                            Txt("切换正负金额",13,Green,Medium)
                        }
                        Txt("改名会同步更新「$book」里的账单。修改当前余额会自动调整期初余额，不影响收支统计。",13,Muted,lines=6)
                    } else Txt(if(original==null) "仅在「$book」中使用" else "改名后，「$book」里的相关记录会同步更新。",13,Muted,lines=4)
                }
                if(error.isNotEmpty()) { Gap(8);Txt(error,13,Coral,lines=4) }
            }
        },
        confirmButton={TextButton(enabled=!busy && (deleting || value!=original || amount!=initialText),onClick=::submit) {
            Txt(if(deleting)"确认删除" else "保存",15,if(deleting) Coral else Green,Semi)
        }},
        dismissButton={
            if(allowDelete && original!=null && !deleting) TextButton(enabled=!busy,onClick={ deleting=true;error="" }){ Txt("删除",15,Coral) }
            TextButton(onClick=::cancel){ Text("取消") }
        })
}

@Composable
fun ManageItems(u:Ui) {
    var kind by remember { mutableStateOf(ItemKind.EXPENSE) }
    var editing by remember { mutableStateOf<String?>(null) }
    val book=u.book
    var purging by remember(book,kind) { mutableStateOf<CustomItem?>(null) }
    val entries=BookItems(book,kind,u.data.items)
    val custom=entries.custom
    Column(Modifier.fillMaxSize()) {
        Header("分类与账户",u::back)
        Column(Modifier.padding(horizontal=16.dp)) {
            Choices(ItemKind.entries.map { it.title },kind.ordinal,Modifier.fillMaxWidth()) { kind=ItemKind.entries[it] }
            Gap(14)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Txt(u.book,15,Ink,Semi,Modifier.weight(1f));Gap(8)
                AddItemButton("新增"+kind.title) { editing="" }
            }
            Gap(12)
            key(kind) {
                LazyColumn(contentPadding=PaddingValues(bottom=24.dp)) {
                    if(custom.isEmpty()) item { Txt("还没有自定义"+kind.title,13,Muted,mod=Modifier.padding(8.dp)) }
                    items(custom) { name->
                        Row(Modifier.fillMaxWidth().background(White,round).roundClick { editing=name }.padding(13.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Disc(name,size=33);Gap(10);Txt(name,15,Ink,Medium,Modifier.weight(1f),2)
                            Txt("编辑",13,Green);Gap(4);IconLine("next",Muted,14)
                        }
                        Gap(6)
                    }
                    if(entries.builtIns.isNotEmpty()) item {
                        Gap(10);Txt("内置"+kind.title,14,Muted,Medium);Gap(8)
                        CardBox {
                            entries.builtIns.forEach { entry->
                                Row(Modifier.fillMaxWidth().clickable { editing=entry.name }.padding(horizontal=14.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Disc(entry.original,size=30);Gap(10);Txt(entry.name,14,mod=Modifier.weight(1f),lines=2)
                                    Txt("编辑",13,Green);Gap(4);IconLine("next",Muted,14)
                                }
                            }
                        }
                    }
                    if(entries.deleted.isNotEmpty()) {
                        item { Gap(18);Txt("已删除的"+kind.title,14,Muted,Medium);Gap(8) }
                        items(entries.deleted) { item->
                            Row(Modifier.fillMaxWidth().background(White,round).padding(horizontal=14.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Txt(item.name,14,Ink,mod=Modifier.weight(1f),lines=2)
                                TextButton(onClick={ u.runDb { u.db.hideItem(book,item.kind,item.name,false) } }) {
                                    Txt("恢复",14,Green,Semi)
                                }
                                TextButton(onClick={ purging=item }) { Txt("彻底删除",14,Coral,Semi) }
                            }
                            Gap(6)
                        }
                    }
                }
            }
        }
    }
    editing?.let { ItemDialog(u,u.book,kind,it.takeIf(String::isNotEmpty),close={editing=null}) }
    purging?.let { item ->
        val impact=when(item.kind) {
            ItemKind.ACCOUNT -> "期初余额将被清除。历史账单保留原账户名，同名新账户不会计入旧流水。"
            ItemKind.EXPENSE -> "相关支出将归入「其他」，该分类各月的预算和本账本的相关商家分类记忆会被清除。"
            ItemKind.INCOME -> "相关收入将归入「其他」，本账本的相关商家分类记忆会被清除。"
        }
        ConfirmRemoval("彻底删除${item.kind.title}？","「$book」中的「${item.name}」将无法恢复。$impact 账单和收支总额保留。",
            "确认彻底删除",back={purging=null}) {
            purging=null
            u.runDb {
                val removed=u.db.purgeItem(item)
                withContext(Dispatchers.Main) { u.say(if(removed)"已彻底删除" else "项目已变化，请重新核对") }
            }
        }
    }
}
