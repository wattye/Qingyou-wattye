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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.*

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import android.os.Build

@Composable
fun SettingsView(u:Ui){
    Column {
        BookTitle(u,"我的")
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
            verticalArrangement=Arrangement.spacedBy(13.dp)) {
            Row(Modifier.fillMaxWidth().clip(round).background(Mint).padding(19.dp),verticalAlignment=Alignment.CenterVertically) {
                Yuzu(Modifier.size(60.dp));Gap(15)
                Column { Txt("青柚记账",21,Forest,Bold);Gap(4); Txt("本地存储  ·  共 "+u.all.size+" 笔记录",13,Green) }
            }
            CardBox {
                ItemRow("auto","自动记账",tail=if(u.auto)"已开启" else "未开启"){u.page="自动记账"}
                ItemRow("inbox","待确认",tail=if(u.pending.isEmpty())"" else u.pending.size.toString()+" 笔"){u.page="待确认"}
                ItemRow("book","账本管理","切换、新建、改名或删除",tail=u.book.take(8)){u.dialog="账本"}
                ItemRow("list","分类与账户","自定义收支分类、资产账户"){u.page="分类与账户"}
                ItemRow("budget","预算管理",color=palette[0]){u.page="预算管理"}
                ItemRow("shop","商家分类记忆","修改或清除自动记账的分类习惯"){u.page="商家分类记忆"}
            }
            CardBox {
                SwitchRow("lock","应用锁","使用系统指纹、面容或锁屏密码",u.enabled("lock")) { checked->
                    if(checked && !u.ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure) u.say("请先设置系统锁屏密码")
                    else { u.flag("lock",checked); if(checked){u.locked=true;u.ctx.unlock()} }
                }
                SwitchRow("eye","隐藏金额","同时隐藏桌面组件与新提醒的金额",u.hide){u.flag("hide",it)}
            }
            CardBox {
                ItemRow("export","备份全部数据","保存为 JSON 文件"){u.dialog="备份数据"}
                ItemRow("import","从备份恢复","合并记录，保留本机已有数据"){u.dialog="恢复数据"}
                ItemRow("file","导出账单","CSV 格式，可用 Excel 打开"){u.dialog="导出账单"}
            }
            Column(
                Modifier.fillMaxWidth().padding(bottom=5.dp),
                horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(3.dp)
            ) {
                Txt("青柚记账  1.0.6  ·  无需登录，数据仅保存在本机",12,Muted)
                Txt(stringResource(R.string.maker_credit),12,Muted)
            }
        }
    }
}
@Composable
fun Detail(u:Ui) {
    if(u.page=="分类与账户") { ManageItems(u);return }
    if(u.page=="商家分类记忆") { MerchantRules(u);return }
    if(u.page=="账户明细") { AccountDetail(u);return }
    if(u.page=="分类明细") { CategoryDetail(u,requireNotNull(u.categoryView));return }
    Column(Modifier.fillMaxSize()) {
        Header(u.page,{u.back()})
        if(u.page=="自动记账") Auto(u)
        else if(u.page=="预算管理") Budgets(u)
        else {
            val inbox = u.page=="待确认"
            var query by remember { mutableStateOf(u.filter) }
            val list=if(inbox)u.pending else u.all.filter { b->
                query.trim().let { q-> listOf(b.category,b.merchant,b.note,b.account,b.date.toString(),decimal(b.amount),b.source).any{ it.contains(q,true) } }
            }
            if(inbox) Txt("这里的交易尚未计入收支。点开可以确认或删除。",13,Muted,mod=Modifier.padding(horizontal=20.dp),lines=3)
            else OutlinedTextField(query,{ query=it;u.filter=it },Modifier.fillMaxWidth().padding(horizontal=16.dp),
                placeholder={Txt("商家、分类、金额、日期或备注",14,Muted)},singleLine=true,shape=RoundedCornerShape(16.dp),
                leadingIcon={IconLine("search",Muted,18)},trailingIcon={if(query!="")TapIcon("close","清空"){query="";u.filter=""}})
            Gap(14)
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=16.dp,vertical=6.dp)) {
                if(list.isEmpty()) item {Empty(if(inbox)"没有待确认的账单" else "没有找到记录")}
                else if(inbox) items(list,key={it.id}){ b->CardBox { BillRow(u,b) };Gap(10) }
                else billGroups(u,list)
            }
        }
    }
}
fun Ui.openSettings(action:String,app:Boolean=false) {
    runCatching {
        val intent=Intent(action)
        if(app) intent.data=Uri.parse("package:"+ctx.packageName)
        ctx.startActivity(intent)
    }.onFailure { say("请在系统设置中搜索相应权限") }
}
@Composable
fun Auto(u:Ui) {
    val auto=u.enabled("auto")
    val screen=u.enabled("screen")
    val notify=u.ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)){
        CardBox {
            SwitchRow("auto","自动记账",when {u.auto->"识别后记入「"+u.book+"」";auto->"请检查下方权限和支付来源";else->"开启后可识别新发生的支付"},auto){u.flag("auto",it)}
            if(auto) {
                HorizontalDivider(color=Line)
                SwitchRow("inbox","每笔先确认","关闭后直接入账，疑似重复仍需确认",u.enabled("review")){u.flag("review",it)}
                SwitchRow("bell","记账提醒","通过系统通知提醒，可点按查看",u.enabled("alert")&&notify){
                    when {
                        it && !notify && Build.VERSION.SDK_INT>=33 -> u.ctx.notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        it && !notify -> u.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,true)
                        else -> u.flag("alert",it)
                    }
                }
            }
        }
        if(auto) Txt("商家扫你的微信或支付宝付款码后，青柚会根据扣款通知或成功页记账。仅亮码不会入账。若付款后没有可读金额，可点「＋」用相册或拍照填单。",13,Forest,mod=Modifier.padding(horizontal=5.dp),lines=6)
        Txt("识别权限",15,Ink,Semi,Modifier.padding(start=4.dp))
        CardBox {
            ItemRow("bell","支付通知","仅处理已选应用的交易通知",if(!u.listener)"去授权" else if(PaymentNotifications.connected.value)"已连接" else "已授权 · 未连接"){
                if(u.listener) u.openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) else u.dialog="通知权限"
            }
            SwitchRow("list","支付成功页识别","可选，仅限微信和支付宝",screen){
                if(it) u.dialog="无障碍权限" else u.flag("screen",false)
            }
            if(screen || u.screen) ItemRow("lock","系统无障碍设置",tail=if(u.screen)"已授权" else "去授权"){
                u.openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }
        }
        Txt("支付来源",15,Ink,Semi,Modifier.padding(start=4.dp))
        CardBox {
            SwitchRow("微信","微信支付",on=u.enabled("wechat",true)){u.flag("wechat",it)}
            SwitchRow("支付宝","支付宝",on=u.enabled("alipay",true)){u.flag("alipay",it)}
            SwitchRow("银行卡","银行 App 通知","部分工行、建行、农行、招行等交易通知，不读取短信",u.enabled("bank")){u.flag("bank",it)}
        }
        CardBox {
            ItemRow("check","试一试识别规则","使用示例文本，不写入账本"){u.dialog="识别测试"}
        }
        Column(Modifier.fillMaxWidth().clip(round).background(Mint).padding(17.dp)) {
            Txt("一加 · ColorOS 设置建议",15,Forest,Semi)
            Gap(6)
            Txt("1. 在系统设置中允许支付应用显示通知详情。部分付款不发通知，可选择成功页识别。\n2. 在应用信息中允许青柚记账后台运行。若系统提示设置受限，请先确认安装包来源可信。\n3. 请核对首笔真实交易。隐藏金额、页面改版或系统清理后台都可能造成漏记。",13,Forest,lines=16)
            Gap(8);Txt("打开应用信息  ›",14,Green,Bold,Modifier.roundClick {u.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,true)}.padding(vertical=6.dp))
        }
        Txt("关闭总开关后停止识别。若要撤回授权，请到系统通知使用权和无障碍设置中关闭对应服务。",12,Muted,lines=5)
        Gap(12)
    }
}
