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

import android.provider.Settings
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun ConfirmRemoval(title:String,message:String,confirm:String,back:()->Unit,remove:()->Unit) {
    AlertDialog(onDismissRequest=back,title={Txt(title,19,Ink,Bold)},
        text={Column(Modifier.verticalScroll(rememberScrollState())) { Txt(message,15,Ink,lines=16) }},
        dismissButton={TextButton(onClick=back){Text("取消")}},
        confirmButton={TextButton(onClick=remove){Txt(confirm,15,Coral,Semi)}})
}

@Composable
private fun RenameBook(u:Ui,original:String,back:()->Unit) {
    var name by remember(original) { mutableStateOf(original) }
    val value=name.trim()
    val duplicate=value!=original && value in u.data.books
    AlertDialog(onDismissRequest=back,title={Txt("修改账本名称",19,Ink,Bold)},
        text={Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name,{if(it.length<=16) name=it},singleLine=true,
                label={Text("账本名称")},isError=duplicate)
            Gap(10)
            if(duplicate) Txt("这个账本名称已在使用",13,Coral)
            else Txt("最多 16 个字符。改名后保留原账单、预算、账户和商家分类记忆。",13,Muted,lines=5)
        }},
        dismissButton={TextButton(onClick=back){Text("取消")}},
        confirmButton={TextButton(enabled=value.validBook() && !duplicate && value!=original,onClick={
            u.dialog=""
            u.runDb { u.db.renameBook(original,value) }
        }){Text("保存")}})
}

@Composable
fun Dialogs(u:Ui) {
    val d=u.dialog
    var deletion by remember { mutableStateOf<Pair<String,Int>?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    val opening=d.startsWith("账户-")
    val budget=d.startsWith("预算-")
    val label=d.substringAfter('-',"")
    val book=remember(d) { u.book }
    val month=remember(d) { u.month }
    val period="${month.year}年${month.monthValue}月"
    val cur=if(opening)u.data.opening(book,label) else if(budget)u.data.budget(book,month,label) else 0L
    var field by remember(d){ mutableStateOf(if(cur==0L) "" else decimal(cur)) }
    var clearing by remember(d){ mutableStateOf(false) }
    fun close(){u.dialog=""}
    fun saveAmount(amount:Long) {
        u.runDb { if(opening) u.db.opening(book,label,amount) else u.db.budget(book,month,label,amount) }
    }
    if(clearing) {
        val target=if(label.isEmpty()) "月度总预算" else "「$label」的分类预算"
        ConfirmRemoval(if(opening)"清除期初余额？" else "删除预算？",
            if(opening) "清除「$book」中「$label」的期初余额后，当前余额将按全部已入账收支重新计算。历史账单保留。"
            else "只删除「$book」$period 的$target，其他预算和已记账单均保留。",
            if(opening)"确认清除" else "确认删除",back={clearing=false}) {
            saveAmount(0L)
            close()
        }
        return
    }
    if(d=="账本" && renaming!=null) {
        RenameBook(u,renaming!!) { renaming=null }
        return
    }
    if(d=="账本" && deletion!=null) {
        val (name,count)=deletion!!
        val pending=u.data.bills.count { it.book==name && it.pending }
        val after=when {
            u.data.books.size==1 -> "删除后将新建一个空的日常账本。"
            name==u.book -> "自动记账将切换到「"+u.data.books.first {it!=name}+"」。"
            else -> "其他账本不受影响。"
        }
        AlertDialog(onDismissRequest={deletion=null}, title={Txt("删除账本？",20,Ink,Bold)},
            text={Column(Modifier.verticalScroll(rememberScrollState())) {
                Txt("「"+name+"」",17,Forest,Semi,lines=3); Gap(10)
                Txt("将永久删除 "+count+" 笔记录（含 "+pending+" 笔待确认）、所有预算及期初余额。"+after,15,Ink,lines=12)
                Gap(10); Txt("无法撤销。可先在「我的」中备份全部数据。",13,Coral,lines=4)
            }},
            dismissButton={TextButton(onClick={deletion=null}){Text("取消")}},
            confirmButton={TextButton(onClick={
                u.dialog=""
                u.runDb {
                    val ok=u.db.deleteBook(name,count)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        u.say(if(ok)"账本已删除" else "账本有变化，请重新核对再删除")
                    }
                }
            }){Txt("确认删除",15,Coral,Semi)}})
        return
    }
    var test by remember(d){mutableStateOf("付款码支付成功，商户：街角面馆，实付 16.80元")}
    var err by remember(d){mutableStateOf("")}
    val confirm=when(d) {
        "月份"->"回到本月"
        "账本"->"新建账本"
        "通知权限","无障碍权限"->"同意，去设置"
        "识别测试"->"完成"
        "恢复数据"->"选择文件"
        "备份数据","导出账单"->"选择保存位置"
        else->"保存"
    }
    AlertDialog(onDismissRequest=::close,
        title={Txt(when {opening->label+"期初余额";budget->label.ifEmpty{"月度总"}+"预算";d=="月份"->"选择月份";else->d},19,Ink,Bold,lines=3)},
        text={
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                when(d) {
                    "账本" -> {
                        u.data.books.forEach { book->
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Row(Modifier.weight(1f).roundClick {
                                    u.runDb { u.db.currentBook=book };close()
                                }.padding(vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
                                    IconLine("book",Green,19);Gap(9);Txt(book,15,Ink,Medium,Modifier.weight(1f),lines=2)
                                    if(book==u.book) IconLine("check",Green)
                                }
                                TapIcon("edit","修改账本名称"+book,Green,19,44) { renaming=book }
                                TapIcon("del","删除账本"+book,Coral,19,44) {
                                    deletion=book to u.data.bills.count { it.book==book }
                                }
                            }
                        }
                        Gap(8)
                        OutlinedTextField(field,{if(it.length<=16)field=it},label={Text("新账本名称")},singleLine=true)
                        Gap(8); Txt("自动记账跟随当前选择的账本。",12,Muted)
                    }
                    "月份" -> {
                        MonthGrid(u.month) { u.month=it; close() }
                    }
                    "通知权限"->Txt("系统会授予读取通知的权限。青柚仅解析你选中的支付应用发来的交易通知，用于保存金额、商家、账户和时间。通知原文不会保存或上传。你可以随时撤销授权。",15,Ink,lines=15)
                    "无障碍权限"->Txt("系统无障碍服务可以读取屏幕内容。开启后，青柚会在微信和支付宝窗口中检查支付结果标题，读取成功页的金额和商家用于记账。不会代你点击，也不保存截图或上传内容。授权可随时撤销。",15,Ink,lines=16)
                    "识别测试"->{
                        Txt("模拟一条来自「微信支付」的通知",14,Muted)
                        Gap(10)
                        OutlinedTextField(test,{if(it.length<=500)test=it},label={Text("通知正文")},minLines=3)
                        val r=PaymentParser.parse(WECHAT,"微信支付",test)
                        Gap(14)
                        if(r==null) Txt("未找到明确的交易结果和金额",14,Muted,lines=3)
                        else {
                            Txt((if(r.income)"收入" else "支出")+"   ¥ "+money(r.cents),22,Green,Bold)
                            val category=u.data.categories(u.book,r.income).resolve(if(r.refund)"退款" else categoryFor(r.merchant,r.income))
                            Txt(r.merchant.ifBlank{"未识别商家"}+" · "+category,14,Muted,lines=3)
                        }
                        Gap(8);Txt("仅验证解析规则，不会读取通知或保存账单。",12,Muted,lines=3)
                    }
                    "恢复数据"->Txt("请选择本应用导出的 JSON 文件。相同编号的账单会跳过，已有预算和余额会保留。仅导入可信文件。",15,Ink,lines=10)
                    "备份数据","导出账单"->Txt((if(d=="备份数据")"包含所有账本、待确认交易、自定义分类和账户、预算、期初余额和分类习惯。" else "包含全部账本已确认的流水。")+"文件为明文，请保存在安全的位置。",15,Ink,lines=8)
                    else->{
                        OutlinedTextField(field,{if(it.length<=14)field=it},label={Text("金额（元）")},singleLine=true,
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                        Gap(8)
                        if(opening) TextButton(onClick={field=if(field.startsWith("-")) field.drop(1) else "-"+field}){Text("切换正负金额")}
                        Txt(if(opening)"当前余额 = 期初余额 + 已记收入 − 已记支出。欠款可填负数。" else "仅用于「$book」$period。",13,Muted,lines=5)
                        if(cur!=0L) TextButton(onClick={clearing=true}) {
                            IconLine("del",Coral,17);Gap(5)
                            Txt(if(opening)"清除期初余额" else "删除预算",14,Coral,Medium)
                        }
                    }
                }
                if(err!=""){Gap(7);Txt(err,13,Coral,lines=3)}
            }
        },
        confirmButton={TextButton(onClick={
            when(d){
                "账本"->{
                    val s=field.trim()
                    if(!s.validBook() || s in u.data.books){err="请填写未使用的账本名称";return@TextButton}
                    u.runDb {u.db.createBook(s)}
                }
                "月份"->u.month=YearMonth.now()
                "通知权限"->{u.flag("auto",true);u.openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)}
                "无障碍权限"->{u.flag("auto",true);u.flag("screen",true);u.openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)}
                "备份数据"->u.ctx.export(false)
                "导出账单"->u.ctx.export(true)
                "恢复数据"->u.ctx.importData()
                "识别测试"->Unit
                else->{
                    val s=field.trim().removeSuffix(".")
                    val abs=if(opening)s.removePrefix("-") else s
                    val n=if(abs in listOf("0","0.0","0.00"))0L else cents(abs)
                    if(n==null){err="请输入最多两位小数的有效金额";return@TextButton}
                    if(n==0L && cur!=0L) { clearing=true;return@TextButton }
                    saveAmount(if(s.startsWith("-"))-n else n)
                }
            }
            close()
        }){Txt(confirm,15,Green,Semi)}},
        dismissButton={if(d!="识别测试")TextButton(onClick=::close){Txt("取消",15,Muted)}})
}
@Composable
fun MonthGrid(selected:YearMonth,select:(YearMonth)->Unit) {
    var year by remember(selected) {mutableIntStateOf(selected.year)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
        TapIcon("left","上一年"){if(year>1970)year--};Txt(year.toString()+" 年",18,Ink,Semi);TapIcon("next","下一年"){if(year<2099)year++}
    }
    Gap(7)
    (1..12).chunked(4).forEach{row->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { m ->
                val on=YearMonth.of(year,m)==selected
                Box(Modifier.weight(1f).height(50.dp).background(if(on)Mint else White,RoundedCornerShape(14.dp))
                    .roundClick{select(YearMonth.of(year,m))},contentAlignment=Alignment.Center) { Txt(m.toString()+"月",15,if(on)Green else Ink,Semi) }
            }
        }
    }
}
