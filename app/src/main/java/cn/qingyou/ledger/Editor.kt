package cn.qingyou.ledger

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*

@Composable
fun Header(text:String,back:()->Unit,height:Int=60,end:@Composable RowScope.()->Unit={}) {
    Row(Modifier.fillMaxWidth().height(height.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
        TapIcon("back","返回",onClick=back); Gap(4); Txt(text,19,Ink,Bold,Modifier.weight(1f));end()
    }
}
@Composable
fun Editor(u:Ui) {
    val entry=u.entry ?: return
    if(entry.camera) ReceiptCamera(u,entry)
    else if(entry.batch.isNotEmpty()) PhotoReview(u,entry)
    else BillForm(u,entry)
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BillForm(u:Ui,entry:Entry,onCategoryChange:(Boolean,String,String)->Unit={_,_,_->},review:((Bill?)->Unit)?=null) {
    val b=entry.bill
    var draft by entry.draftState
    var input by entry.inputState
    var modal by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val income=draft.income
    val kind=categoryKind(income)
    val categories=u.data.categories(draft.book,income)
    val accounts=u.data.accounts(draft.book)
    val custom=categories.custom
    var editing by remember { mutableStateOf<String?>(null) }
    val time=draft.time.local()
    fun key(k:String) {
        val next=when(k) {
            "erase"->input.dropLast(1)
            "."->if(input.isEmpty()) "0." else input+"."
            else->if(input=="0") k else input+k
        }
        if(next.matches(Regex("""\d{0,9}(\.\d{0,2})?"""))) input=next
    }
    fun submit(){
        if(saving) return
        val n=cents(input.removeSuffix(".")) ?: run { u.say("请输入有效金额");return }
        if(draft.account.isBlank()) { modal="账户";return }
        val next=draft.copy(amount=n,pending=false)
        if(review!=null) { review(next);return }
        saving=true
        u.runDb {
            try {
                u.db.save(next)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    u.edit=null
                    if(u.page=="") { u.day=next.date; u.tab=0 }
                    val used=u.all.filter{it.id!=b.id && !it.income && YearMonth.from(it.date)==YearMonth.from(next.date)}
                    val over=listOf("",next.category).firstOrNull { c ->
                        val limit=u.data.budget(next.book,YearMonth.from(next.date),c)
                        !income && limit>0 && used.filter { c=="" || c==it.category }.total(false)+n>limit
                    }
                    u.say(if(over!=null) "已保存，"+over.ifEmpty{"本月"}+"预算已超支" else if(b.pending)"已确认入账" else "账单已保存")
                }
            } finally { saving=false }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale=LocalDensity.current.fontScale
        val hasResult=entry.hint.isNotBlank() || entry.transcript!=null
        val available=maxHeight.value-((scale-1f).coerceAtLeast(0f)*200f)-if(hasResult)30 else 0
        val compact=available<730
        val small=available<640
        val keyHeight=(available*.29f).coerceIn(if(small)160f else 180f,228f)
        val gap=if(small)5 else if(compact)8 else 12
        val controlHeight=if(small)42 else if(compact)46 else 52
        val iconSize=if(small)26 else if(compact)31 else 38
        Column(Modifier.fillMaxSize()) {
            Header(if(review!=null)"核对这笔" else if(b.pending)"确认交易" else if(b.id!=0L)"编辑账单" else "记一笔",{if(review!=null)review(null) else u.edit=null},if(compact)52 else 60) {
                if(b.id==0L && review==null) PhotoActions(u,entry,saving)
                if(b.id!=0L) TapIcon("del",if(b.pending)"忽略" else "删除",Coral){modal="删除"}
            }
            Column(Modifier.weight(1f).padding(horizontal=16.dp).verticalScroll(rememberScrollState())) {
                if(b.id==0L) InputResult(u,entry)
                if(b.pending && draft.account.isBlank()) {
                    Txt("「${b.accountName}」已删除，请重新选择账户。",13,Coral,lines=3)
                    Gap(6)
                }
                Choices(listOf("支出","收入"),if(income)1 else 0,Modifier.fillMaxWidth()){
                    if((it==1)!=income) {
                        val next=u.data.categories(draft.book,!income)
                        val category=if(review!=null || entry.hint.startsWith("已填入")) next.resolve(categoryFor(draft.merchant,!income))
                            else next.first
                        draft=draft.copy(income=!income,category=category)
                        if(entry.hint.startsWith("已填入")) entry.hint="请核对金额、分类和账户"
                    }
                }
                Gap(gap)
                CardBox {
                    Row(Modifier.heightIn(min=(if(small)48 else if(compact)56 else 72).dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                        Txt("¥",24,Green,Bold);Gap(9)
                        CardAmount(input.ifBlank{"0.00"},if(compact)31 else 37,
                            Modifier.weight(1f).roundClick { input="" },color=if(input.isEmpty()) Muted else Ink)
                        if(input.isNotEmpty()) TapIcon("close","清空金额",Muted,17,32) { input="" }
                    }
                    HorizontalDivider(color=Line)
                    Column(Modifier.padding(horizontal=5.dp,vertical=(if(compact)3 else 7).dp)) {
                        val names=categories.builtIns.map { it.name }+custom
                        androidx.compose.runtime.key(income) {
                            CategoryPages(names,draft.category,11) { page ->
                                CategoryGrid(page,categories,draft.category,iconSize,compact,small,names.size>11,
                                    edit={editing=it},select={draft=draft.copy(category=it)})
                            }
                        }
                    }
                }
                Gap(gap)
                CardBox {
                    Row(Modifier.fillMaxWidth().padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically) {
                        Row(Modifier.weight(.42f).roundClick {modal="账户"}.heightIn(min=controlHeight.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
                            IconLine("asset",Green,18);Gap(7)
                            Txt(draft.accountLabel.ifEmpty { "选择账户" },14,if(draft.account.isEmpty()) Coral else Ink,Medium,Modifier.weight(1f,false),2)
                            Gap(4);IconLine("down",Muted,13)
                        }
                        Row(Modifier.weight(.58f).roundClick {
                            DatePickerDialog(u.ctx,{_,y,m,d->
                                TimePickerDialog(u.ctx,{_,h,min->
                                    draft=draft.copy(time=LocalDateTime.of(y,m+1,d,h,min).stamp())
                                },time.hour,time.minute,true).show()
                            },time.year,time.monthValue-1,time.dayOfMonth).apply {
                                datePicker.minDate=0L;datePicker.maxDate=4102444799999L
                            }.show()
                        }.heightIn(min=controlHeight.dp).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
                            IconLine("calendar",Green,18); Gap(6)
                            Txt(if(time.toLocalDate()==LocalDate.now()) "今天 "+time.fmt("HH:mm") else time.fmt("yy/MM/dd HH:mm"),13)
                            Gap(4);IconLine("down",Muted,13)
                        }
                    }
                    HorizontalDivider(color=Line)
                    Row(Modifier.fillMaxWidth().heightIn(min=controlHeight.dp).clickable {modal="备注"}.padding(horizontal=15.dp),verticalAlignment=Alignment.CenterVertically) {
                        IconLine("file",Green,18);Gap(8)
                        val info=listOf(draft.merchant,draft.note).filter{it.isNotBlank()}.joinToString(" · ")
                        Txt(info.ifBlank{"添加商家、备注"},14,if(info.isBlank())Muted else Ink,mod=Modifier.weight(1f))
                        IconLine("next",Muted,16)
                    }
                }
                Gap(gap)
                Txt(draft.book+"  ·  "+(if(b.source=="手动")"手动记录" else "来自"+b.source+"识别")+"  ·  "+draft.category,12,Muted,mod=Modifier.padding(start=8.dp))
                Gap(if(small)1 else 5)
            }
            Column(Modifier.fillMaxWidth().background(White,RoundedCornerShape(topStart=24.dp,topEnd=24.dp)).padding(horizontal=12.dp,vertical=gap.dp)) {
                Row(Modifier.height(keyHeight.dp).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    listOf(listOf("1","4","7","."),listOf("2","5","8","0"),listOf("3","6","9","erase")).forEach { col ->
                        Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            col.forEach { k->
                                Box(Modifier.weight(1f).fillMaxWidth().background(Paper,RoundedCornerShape(14.dp)).roundClick {key(k)},contentAlignment=Alignment.Center) {
                                    if(k=="erase") IconLine(k,Ink,23,"退格") else Txt(k,23,Ink,Medium)
                                }
                            }
                        }
                    }
                    Column(Modifier.weight(1.08f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f).fillMaxWidth().background(Mint,RoundedCornerShape(14.dp)).roundClick{input=""},contentAlignment=Alignment.Center) {Txt("清空",15,Green,Semi)}
                        Column(Modifier.weight(3.2f).fillMaxWidth().background(Forest,RoundedCornerShape(16.dp)).roundClick{ submit() },
                            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                            IconLine("check",White,24);Gap(6);Txt(if(review!=null)"完成" else if(b.pending)"确认" else "保存",17,White,Bold)
                        }
                    }
                }
            }
        }
    }
    editing?.let { old ->
        ItemDialog(u,draft.book,kind,old.ifEmpty { null },close={editing=null},onRemoved={
            if(draft.category==old && (b.id==0L || b.category!=old || b.income!=income)) {
                val next=(categories.builtIns.map { it.name }+custom).firstOrNull { it!=old } ?: "其他"
                draft=draft.copy(category=next)
            }
            onCategoryChange(income,old,"其他")
        }) { name->
            if(old.isEmpty() || draft.category==old) draft=draft.copy(category=name)
            if(old.isNotEmpty()) onCategoryChange(income,old,name)
        }
    }
    if(modal=="删除") {
        DeleteBillDialog(u,b,onDismiss={modal=""},onDeleted={u.edit=null})
    } else if(modal=="新增账户") {
        ItemDialog(u,draft.book,ItemKind.ACCOUNT,close={modal=""}) { name->
            draft=draft.copy(account=name)
        }
    } else if(modal!=""){
        var who by remember {mutableStateOf(draft.merchant)}
        var note by remember {mutableStateOf(draft.note)}
        AlertDialog(onDismissRequest={modal=""},title={Txt(if(modal=="账户") "选择账户" else "商家与备注",19,Ink,Bold)},
            text={
                when(modal){
                    "账户"->Column(Modifier.verticalScroll(rememberScrollState())) {
                        if(accounts.options.isEmpty()) Txt("请先新增账户，或到「分类与账户」恢复。",14,Muted,lines=4)
                        accounts.options.forEach { a->
                        Row(Modifier.fillMaxWidth().roundClick{draft=draft.copy(account=a);modal=""}.padding(9.dp),verticalAlignment=Alignment.CenterVertically){
                            Disc(accounts.icon(a),size=32);Gap(12);Txt(a,15,mod=Modifier.weight(1f),lines=2);if(a==draft.account)IconLine("check",Green)
                        }
                    } }
                    else-> Column {
                        OutlinedTextField(who,{ if(it.length<=48)who=it },label={Text(if(income)"付款方" else "商家")},singleLine=true)
                        Gap(10);OutlinedTextField(note,{if(it.length<=200)note=it},label={Text("备注")},maxLines=3)
                        if(review==null) { Gap(8); Txt("下次识别到同一商家时，会沿用本次分类。",12,Muted,lines=3) }
                    }
                }
            },
            confirmButton={
                if(modal=="账户") TextButton(onClick={modal="新增账户"}) { Txt("新增账户",15,Green,Semi) }
                else TextButton(onClick={
                    draft=draft.copy(merchant=who.trim(),note=note.trim())
                    modal=""
                }) { Txt("完成",15,Green,Semi) }
            }, dismissButton={TextButton(onClick={modal=""}){Text("取消")}})
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryGrid(page:List<String>,categories:BookItems,selected:String,iconSize:Int,
                         compact:Boolean,small:Boolean,paged:Boolean,edit:(String)->Unit,select:(String)->Unit) {
    val vertical=(if(small)2 else if(compact)4 else 7).dp
    val gap=if(compact)2 else 4
    // The twelfth slot is reserved for adding a category, even on full pages.
    (page+"").chunked(6).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { name ->
                val add=name.isEmpty()
                val active=name==selected && !add
                val cell=Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                val button=if(add) cell.clickable { edit("") }.semantics { contentDescription="新增分类" }
                    else cell.combinedClickable(onLongClickLabel="编辑或删除分类",onLongClick={edit(name)},onClick={select(name)})
                Column(button.padding(vertical=vertical),horizontalAlignment=Alignment.CenterHorizontally) {
                    if(add) Disc("plus",Green,iconSize) else Disc(categories.icon(name),size=iconSize,selected=active)
                    Gap(gap)
                    Txt(if(add)"新增" else name,12,if(active || add) Green else Ink,if(active) Bold else Medium)
                }
            }
            if(row.size<6) Spacer(Modifier.weight((6-row.size).toFloat()))
        }
    }
    // Keep the account and notes at the same height on a short last page.
    if(paged && page.size<6) Column(Modifier.padding(vertical=vertical)) {
        Gap(iconSize);Gap(gap);Txt(" ",12)
    }
}

@Composable
fun DeleteBillDialog(u:Ui,b:Bill,onDismiss:()->Unit,onDeleted:()->Unit={}) {
    AlertDialog(onDismissRequest=onDismiss,
        title={Txt(if(b.pending)"忽略这笔交易？" else "删除这笔账单？",19,Ink,Bold)},
        text={
            Column {
                Txt(b.name,16,Ink,Semi,lines=2)
                Gap(4)
                Txt(b.time.local().fmt("MM月dd日 HH:mm")+" · "+b.accountLabel,13,Muted)
                Txt((if(b.income)"收入 " else "支出 ")+u.amount(b.amount),16,if(b.income)Green else Ink,Semi)
                Gap(10)
                Txt("删除后无法撤销。",14,Muted)
            }
        },
        confirmButton={TextButton(onClick={
            onDismiss()
            u.runDb {
                u.db.remove(b.id)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){onDeleted()}
            }
        }) { Txt("确定删除",15,Coral,Semi) }},
        dismissButton={TextButton(onClick=onDismiss){Text("取消")}})
}
@Composable private fun RowScope.PhotoActions(u:Ui,e:Entry,saving:Boolean) {
    Row(Modifier.background(Mint,CircleShape),verticalAlignment=Alignment.CenterVertically) {
        listOf("相册","拍照").forEachIndexed { index,kind ->
            if(index>0) Box(Modifier.width(1.dp).height(16.dp).background(Green.copy(alpha=.20f)))
            Row(Modifier.height(42.dp).roundClick(21) { if(!saving) u.ctx.tools.start(e,kind) }
                .padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                IconLine(kind,Green,18);Gap(5);Txt(kind,14,Forest,Semi)
            }
        }
    }
    Gap(6)
}

@Composable private fun InputResult(u:Ui,e:Entry) {
    var revise by remember { mutableStateOf<String?>(null) }
    e.transcript?.let { words ->
        Row(Modifier.fillMaxWidth().roundClick { revise=words }.padding(6.dp),verticalAlignment=Alignment.CenterVertically) {
            Txt("“"+words+"”",14,Ink,Medium,Modifier.weight(1f),2)
            Txt("修改",13,Green,Semi)
        }
    }
    if(e.hint!="" && (e.transcript==null || e.input.isBlank())) {
        Txt(e.hint,13,Forest,Medium,Modifier.padding(start=6.dp,bottom=10.dp),3)
    }
    if(revise!=null) {
        val suggestion=SmartParser.voice(revise.orEmpty())?.withCategories(u.data,e.bill.book)
        AlertDialog(onDismissRequest={revise=null},title={Txt("修改语音内容",19,Ink,Bold)},text={
            Column {
                OutlinedTextField(revise.orEmpty(),{if(it.length<=150)revise=it},maxLines=4)
                Gap(12)
                Txt(if(suggestion==null)"请说清一笔金额" else suggestion.category.orEmpty()+"  ¥ "+money(suggestion.amounts.single()),14,Green)
            }
        },confirmButton={TextButton(enabled=suggestion!=null,onClick={
            if(suggestion!=null) { e.transcript=revise;e.fill(suggestion,suggestion.amounts.single());revise=null }
        }){Text("填入")}},dismissButton={TextButton(onClick={revise=null}){Text("取消")}})
    }
}

@Composable fun InputProgress(tools:EntryTools) {
    val listening=tools.status=="正在听"
    var ticks by remember { mutableIntStateOf(0) }
    LaunchedEffect(listening) {
        while(listening && ticks<120) { kotlinx.coroutines.delay(100);ticks++ }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest=tools::cancel,
        properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp),contentAlignment=Alignment.BottomCenter) {
            CardBox {
                Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        if(listening) Disc("语音",Green,48) else Box(Modifier.size(48.dp),contentAlignment=Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(32.dp),color=Green,strokeWidth=3.dp)
                        }
                        Gap(14)
                        Column(Modifier.weight(1f)) {
                            Txt(tools.status,19,Ink,Bold)
                            Gap(3)
                            Txt(when {
                                listening->"试着说「今天午饭花了十五」"
                                tools.status.contains("语音")->"正在本机处理，首次使用请稍候"
                                else->"正在识别金额和收支"
                            },14,Muted,lines=3)
                        }
                    }
                    Gap(18)
                    if(listening) {
                        Bar(ticks/120f,Green)
                        Gap(9)
                        Txt("仅在本机识别 · 还可说 "+(12-ticks/10)+" 秒",13,Muted)
                        Gap(16)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Action("取消",Modifier.weight(1f),primary=false,click=tools::cancel)
                        if(listening) Action("说完了",Modifier.weight(2f),click=tools::stopRecording)
                    }
                }
            }
        }
    }
}
