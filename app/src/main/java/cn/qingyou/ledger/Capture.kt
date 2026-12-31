package cn.qingyou.ledger

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.*
import android.appwidget.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import android.provider.Settings
import android.service.notification.*
import android.view.accessibility.*
import android.widget.RemoteViews
import java.time.YearMonth
import java.util.concurrent.Executors

private val worker = Executors.newSingleThreadExecutor()

fun Context.hasListener(): Boolean =
    getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(ComponentName(this, PaymentNotifications::class.java))

fun Context.hasScreenService(): Boolean {
    val target = ComponentName(this, ReceiptScreen::class.java)
    return Settings.Secure.getString(contentResolver,Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.split(':')?.any { ComponentName.unflattenFromString(it) == target } == true
}

private fun Context.openLedger(review: Boolean) = PendingIntent.getActivity(this,if(review) 2 else 1,
    Intent(this,MainActivity::class.java).putExtra("review",review)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

private fun Context.active(pkg: String, screen: Boolean): Boolean {
    val prefs = LedgerDb.get(this).prefs
    if(!prefs.getBoolean("auto",false) || (screen && !prefs.getBoolean("screen",false))) return false
    return when(pkg) {
        WECHAT -> prefs.getBoolean("wechat",true)
        ALIPAY -> prefs.getBoolean("alipay",true)
        in banks -> !screen && prefs.getBoolean("bank",false)
        else -> false
    }
}
private fun Context.record(pkg: String, screen: Boolean, r: Receipt, token: String, now: Long) {
    val app = applicationContext
    worker.execute {
        if(!app.active(pkg,screen)) return@execute
        val db = LedgerDb.get(app)
        val bill = runCatching { db.receive(r, if(screen) "支付页" else "通知",token,now) }.getOrElse {
            db.prefs.edit().putLong("lastError",now).apply()
            return@execute
        } ?: return@execute
        if(!db.prefs.getBoolean("alert",false)) return@execute
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return@execute
        val manager = app.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel("bills","记账提醒", NotificationManager.IMPORTANCE_HIGH)
        manager.createNotificationChannel(channel)
        val private = db.prefs.getBoolean("hide",false) || db.prefs.getBoolean("lock",false)
        val message = if(private) "点按打开账本" else
            bill.accountLabel+" · "+bill.category+"  "+(if(bill.income) "+" else "−")+"¥"+money(bill.amount)
        val n = Notification.Builder(app,"bills").setSmallIcon(R.drawable.ic_coin)
            .setContentTitle(if(bill.pending) "有一笔交易待确认" else "已自动记账")
            .setContentText(message).setContentIntent(app.openLedger(bill.pending))
            .setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true).build()
        runCatching { manager.notify(43,n) }
    }
}
open class PaymentNotifications : NotificationListenerService() {
    companion object {
        val connected=mutableStateOf(false)
        private var tried=-60000L
        fun connect(ctx:Context) {
            if(connected.value || !ctx.getSharedPreferences("settings",Context.MODE_PRIVATE).getBoolean("auto",false)) return
            val now=SystemClock.elapsedRealtime()
            if(now-tried<15000L || !ctx.hasListener()) return
            tried=now
            runCatching { requestRebind(ComponentName(ctx,PaymentNotifications::class.java)) }
        }
    }
    override fun onListenerConnected() { connected.value=true }
    override fun onListenerDisconnected() { connected.value=false;connect(this) }
    override fun onDestroy() { connected.value=false;super.onDestroy() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if(pkg != WECHAT && pkg != ALIPAY && pkg !in banks) return
        if(!active(pkg,false)) return
        val n = sbn.notification
        if(n.extras.containsKey(Notification.EXTRA_MESSAGES) || n.extras.containsKey(Notification.EXTRA_CONVERSATION_TITLE) ||
            n.actions?.any { !it.remoteInputs.isNullOrEmpty() }==true) return
        if(n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return
        val now = System.currentTimeMillis()
        if(kotlin.math.abs(sbn.postTime - now) > 180000L) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = listOf(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT)
            .mapNotNull { n.extras.getCharSequence(it)?.toString() }.maxByOrNull { it.length }
            ?: n.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.singleOrNull()?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val r = PaymentParser.parse(pkg,title,body) ?: return
        record(pkg,false,r,sbn.key.hashCode().toString(),now)
    }
}

// Read-only, whitelisted payment result windows. No gestures, overlays, screenshots or text entry.
class ReceiptScreen : AccessibilityService() {
    private var lastWindow = -1
    private var lastReceipt: Receipt? = null
    private val handler=Handler(Looper.getMainLooper())
    private var retry:Runnable?=null
    private val skip=setOf("付款码付款","向商家付款","收付款码","返回","关闭","微信支付","支付宝","微信","微信付款码","收付款","付款码","支付码","付款码支付","支付宝付款码","支付结果","支付结果页","付款结果","更多","完成","服务","支付详情")
    private fun cancel() { retry?.let(handler::removeCallbacks); retry=null }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg=event?.packageName?.toString() ?: return
        if(pkg!=WECHAT && pkg!=ALIPAY) return
        cancel()
        if(!active(pkg,true)) return
        PaymentNotifications.connect(this)
        val window=event.windowId
        if(lastWindow!=window || event.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) lastReceipt=null
        if (!readPage(pkg,window)) {
            retry=Runnable { if(active(pkg,true)) readPage(pkg,window) }
            handler.postDelayed(retry!!,480)
        }
    }
    // Return false for an incomplete render only. Never collect the barcode or traverse form fields.
    private fun readPage(pkg:String,window:Int):Boolean {
        val root=rootInActiveWindow ?: return false
        if(root.packageName?.toString()!=pkg || root.windowId!=window) return false
        val queue=java.util.ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val lines=mutableListOf<String>()
        var count=0
        var heading:String?=null
        var code=false
        while(queue.isNotEmpty() && count++<200) {
            val node=queue.removeFirst()
            if(node.packageName?.toString()?.let { it!=pkg }==true || node.isPassword || node.isEditable) return true
            if(node.isVisibleToUser) {
                val s=(node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
                    .replace(Regex("[,， ]*(?:按钮|标题|文本)$"),"").trim()
                if(s.isNotEmpty() && s.length<=140) {
                    if(s.contains("付款码") || s.contains("支付码")) code=true
                    val first=s.takeWhile { it !in "\n ,，：:¥￥" }.trim()
                    if(PaymentParser.resultTitle.matches(first)) {
                        if(heading!=null && heading!=first) return true
                        heading=first
                        if(first.length<s.length) lines+=s.drop(first.length).trim(' ','\n',',','，',':','：')
                    } else if(heading==null) {
                        if(s !in skip) {
                            if(lines.size<5 && s.matches(Regex("""[¥￥−\-]?\s*(?:\d{1,7}(?:\.\d{1,2})?|\.\d{1,2})元?|[¥￥]"""))) lines+=s
                            else return true
                        }
                    } else if(!s.matches(Regex("""[\d ]{13,}"""))) lines+=s
                }
            }
            for(i in minOf(node.childCount,100)-1 downTo 0) node.getChild(i)?.let { queue.addFirst(it) }
        }
        if(heading==null) { lastReceipt=null; return lines.isEmpty() && !code }
        if(code) lines+="付款码"
        val result=PaymentParser.parse(pkg,heading,lines.joinToString("\n"),true) ?: return false
        if(lastWindow==window && lastReceipt?.let { it.cents==result.cents && it.income==result.income && it.account==result.account }==true) return true
        lastWindow=window
        lastReceipt=result
        record(pkg,true,result,"page-$window",System.currentTimeMillis())
        return true
    }
    override fun onInterrupt() { cancel(); lastReceipt=null }
    override fun onDestroy() { cancel(); super.onDestroy() }
}

class SummaryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val async = goAsync()
        worker.execute { try { updateAll(context) } finally { async?.finish() } }
    }
    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context,SummaryWidget::class.java))
            if(ids.isEmpty()) return
            val db = LedgerDb.get(context)
            val hide = db.prefs.getBoolean("hide",false) || db.prefs.getBoolean("lock",false)
            val list = db.read().bills.filter { it.book==db.currentBook && YearMonth.from(it.date)==YearMonth.now() }
            val view = RemoteViews(context.packageName,R.layout.widget).apply {
                setTextViewText(R.id.title,"青柚记账   ·   本月支出")
                setTextViewText(R.id.amount,"¥ "+money(list.total(false),hide))
                setTextViewText(R.id.detail,"本月收入    ¥ "+money(list.total(true),hide))
                setOnClickPendingIntent(R.id.widget,context.openLedger(false))
            }
            manager.updateAppWidget(ids,view)
        }
    }
}
