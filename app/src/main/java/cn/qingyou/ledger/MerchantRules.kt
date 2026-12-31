package cn.qingyou.ledger

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MerchantRules(u:Ui) {
    val book=u.book
    val revision by u.db.revision.collectAsState()
    val rules by produceState<List<MerchantRule>?>(null,book,revision) {
        value=withContext(Dispatchers.IO) { u.db.merchantRules(book) }
    }
    val local=rules.orEmpty().filter { it.book==book }
    val shared=rules.orEmpty().filter { it.book.isEmpty() }
    var editing by remember(book) { mutableStateOf<MerchantRule?>(null) }
    var deleting by remember(book) { mutableStateOf<MerchantRule?>(null) }
    var clearing by remember(book) { mutableStateOf<List<MerchantRule>?>(null) }
    fun applyChange(change:()->Boolean) {
        editing=null
        deleting=null
        clearing=null
        u.runDb {
            if(!change()) withContext(Dispatchers.Main) { u.say("分类记忆已变化，请核对后重试") }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header("商家分类记忆",u::back) {
            if(local.isNotEmpty()) TextButton(onClick={ clearing=local }) { Txt("清空本账本",14,Coral,Medium) }
        }
        LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=22.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                Txt("「$book」 · ${local.size} 条",16,Ink,Semi,lines=2)
                Gap(5)
                Txt("点商家修改分类。更改只影响之后的自动记账。保存带商家的账单时，会重新记住分类。",13,Muted,lines=4)
                Gap(5)
            }
            if(rules==null) item { Txt("正在读取…",14,Muted) }
            else if(local.isEmpty()) item { Empty("本账本暂无分类记忆") }
            fun LazyListScope.rows(list:List<MerchantRule>) {
                items(list) { rule ->
                    val categories=u.data.categories(rule.book,rule.income)
                    val name=categories.mappedName(rule.category)
                    val category=if(name in categories.options) name else "$name（已删除）"
                    CardBox {
                        Row(Modifier.fillMaxWidth().padding(end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clickable { editing=rule }.padding(start=14.dp,top=13.dp,bottom=13.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Disc(categories.icon(name),size=36);Gap(12)
                                Column(Modifier.weight(1f)) {
                                    Txt(rule.merchant,15,Ink,Semi,lines=2)
                                    Txt(rule.direction+" · "+category,13,Muted,lines=2)
                                }
                                Gap(4);Txt("编辑",14,Green,Medium,Modifier.padding(8.dp))
                            }
                            TapIcon("del","删除"+rule.merchant+rule.direction+"记忆",Coral,18,46) { deleting=rule }
                        }
                    }
                }
            }
            rows(local)
            if(shared.isNotEmpty()) {
                item {
                    Gap(10);Txt("旧版通用记忆",15,Ink,Semi);Gap(4)
                    Txt("所有账本共用。同一商家、同一收支方向优先使用本账本的记忆。",13,Muted,lines=3)
                }
                rows(shared)
            }
        }
    }
    editing?.let { rule ->
        val categories=u.data.categories(rule.book,rule.income)
        val original=categories.mappedName(rule.category)
        var selected by remember(rule) { mutableStateOf(original) }
        AlertDialog(onDismissRequest={editing=null},title={Txt("修改商家分类",19,Ink,Bold)},
            text={Column(Modifier.verticalScroll(rememberScrollState())) {
                Txt(rule.merchant+" · "+rule.direction,16,Ink,Semi,lines=6)
                Gap(6)
                Txt(if(rule.book.isEmpty()) "旧版通用记忆，修改会影响所有使用它的账本。" else "仅用于「$book」，历史账单保持原分类。",
                    13,Muted,lines=4)
                Gap(10)
                val height=LocalConfiguration.current.screenHeightDp/LocalDensity.current.fontScale.coerceAtLeast(1f)
                val rows=((height-300)/53).toInt().coerceIn(2,6)
                CategoryPages(categories.options,selected,rows*2) { page ->
                    page.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                            pair.forEach { name ->
                                val on=selected==name
                                Row(Modifier.weight(1f).background(if(on)Mint else Paper,round).roundClick { selected=name }
                                    .heightIn(min=46.dp).padding(horizontal=10.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
                                    IconLine(if(on)"check" else categories.icon(name),if(on)Green else Muted,17)
                                    Gap(6);Txt(name,14,if(on)Forest else Ink,if(on)Semi else Medium,lines=4)
                                }
                            }
                            if(pair.size==1) Spacer(Modifier.weight(1f))
                        }
                        Gap(7)
                    }
                    if(categories.options.size>rows*2) Gap(53*(rows-(page.size+1)/2))
                }
            }},
            dismissButton={TextButton(onClick={editing=null}){Text("取消")}},
            confirmButton={TextButton(enabled=selected!=original,onClick={
                applyChange { u.db.changeRule(rule,selected) }
            }){Text("保存")}})
    }
    deleting?.let { rule ->
        val impact=when {
            rule.book.isEmpty() -> "这条旧版通用记忆将从所有账本移除。"
            shared.any { it.income==rule.income && it.merchant==rule.merchant } -> "此后会沿用旧版通用记忆。"
            else -> "此后会按默认规则分类。"
        }
        ConfirmRemoval("删除分类记忆？","删除「${rule.merchant}」的${rule.direction}分类记忆？$impact 历史账单保留。",
            "确认删除",back={deleting=null}) { applyChange { u.db.changeRule(rule,null) } }
    }
    clearing?.let { expected ->
        ConfirmRemoval("清空本账本记忆？","清空「$book」的 ${expected.size} 条商家分类记忆。历史账单、其他账本和旧版通用记忆均保留。",
            "确认清空",back={clearing=null}) { applyChange { u.db.clearRules(book,expected) } }
    }
}
