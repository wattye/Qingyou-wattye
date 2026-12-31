package cn.qingyou.ledger

import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.os.*
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    lateinit var ui: Ui
    val tools=EntryTools(this)
    private var authenticating = false
    private var signal: CancellationSignal? = null
    private val exportJson = registerForActivityResult(CreateDocument("application/json")) { it?.let { uri -> write(uri,false) } }
    private val exportCsv = registerForActivityResult(CreateDocument("text/csv")) { it?.let { uri -> write(uri,true) } }
    private val restore = registerForActivityResult(OpenDocument()) { it?.let { uri ->
        ui.runDb {
            val body = contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                while(true) {
                    val count = reader.read(buf)
                    if(count<0) break
                    require(sb.length+count<=24*1024*1024)
                    sb.append(buf,0,count)
                }
                sb.toString()
            }
            val n = ui.db.restore(body)
            withContext(Dispatchers.Main) { ui.say("恢复完成，新增 "+n+" 笔") }
        }
    } }
    fun export(csv:Boolean) {
        if(csv) exportCsv.launch("青柚流水-"+YearMonth.now()+".csv")
        else exportJson.launch("青柚备份-"+YearMonth.now()+".json")
    }
    fun importData() = restore.launch(arrayOf("application/json","text/*","application/octet-stream"))
    private fun write(uri: android.net.Uri,csv:Boolean) = ui.runDb {
        val data = if(csv) ui.db.csv() else ui.db.backup()
        contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(data) }
        withContext(Dispatchers.Main) { ui.say("已保存文件") }
    }
    val notifyPermission = registerForActivityResult(RequestPermission()) { granted ->
        ui.flag("alert",granted)
        if(!granted) ui.say("未开启记账提醒，入账功能不受影响")
    }
    private val verify = registerForActivityResult(StartActivityForResult()) {
        authenticating=false
        if(it.resultCode == RESULT_OK) ui.locked=false
    }
    fun unlock(){
        if(authenticating) return
        val kg = getSystemService(KeyguardManager::class.java)
        if(!kg.isDeviceSecure) { ui.say("请先在系统设置中设置锁屏密码"); return }
        authenticating=true
        if(Build.VERSION.SDK_INT>=30){
            signal=CancellationSignal()
            val flags = android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            BiometricPrompt.Builder(this).setTitle("解锁青柚记账").setAllowedAuthenticators(flags).build()
                .authenticate(signal!!,mainExecutor,object:BiometricPrompt.AuthenticationCallback(){
                    override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult?) { authenticating=false;ui.locked=false }
                    override fun onAuthenticationError(code:Int,msg:CharSequence?) { authenticating=false }
                })
        } else {
            @Suppress("DEPRECATION")
            verify.launch(kg.createConfirmDeviceCredentialIntent("解锁青柚记账","")!!)
        }
    }
    fun secure(on:Boolean) {
        if(on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ui=Ui(this)
        tools.restore(savedInstanceState)
        secure(ui.enabled("lock"))
        if(intent.getBooleanExtra("review",false)) ui.page="待确认"
        setContent {
            MaterialTheme(colorScheme=lightColorScheme(primary=Green,surface=White,background=Paper,onSurface=Ink,
                secondary=Forest,primaryContainer=Mint,surfaceContainerHigh=White,surfaceContainer=White,outline=Muted)) {
                val rev by ui.db.revision.collectAsState()
                LaunchedEffect(rev) {
                    ui.data = withContext(Dispatchers.IO) { ui.db.read() }
                    ui.book=ui.db.currentBook
                }
                Surface(color=Paper,modifier=Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        if(ui.locked) {
                            Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
                                Disc("lock",Green,72);Gap(15);Txt("账本已锁定",22,Ink,Bold);Gap(24)
                                Action("验证身份",click=::unlock)
                            }
                        } else Root(ui)
                    }
                }
            }
        }
    }
    override fun onNewIntent(intent:Intent) { super.onNewIntent(intent);if(intent.getBooleanExtra("review",false)) ui.page="待确认" }
    override fun onResume(){
        super.onResume()
        ui.refresh()
        PaymentNotifications.connect(this)
        if(ui.locked) unlock()
    }
    override fun onSaveInstanceState(out: Bundle) {
        tools.saveTo(out)
        super.onSaveInstanceState(out)
    }
    override fun onStop() {
        tools.background()
        if(ui.enabled("lock") && !isChangingConfigurations) ui.locked=true
        super.onStop()
    }
    override fun onDestroy() { signal?.cancel();super.onDestroy() }
}

@Stable class Ui(val ctx:MainActivity) {
    val db = LedgerDb.get(ctx)
    var data by mutableStateOf(Ledger())
    var book by mutableStateOf(db.currentBook)
    var today by mutableStateOf(LocalDate.now())
        private set
    var day by mutableStateOf(today)
    var month:YearMonth
        get()=YearMonth.from(day)
        set(value) { day=day.inMonth(value,today) }
    fun refreshDay() {
        val now=LocalDate.now()
        if(day==today) day=now
        today=now
    }
    var tab by mutableIntStateOf(0)
    var page by mutableStateOf("")
    var statsYear by mutableStateOf(false)
    var statsIncome by mutableStateOf(false)
    val statsScroll=ScrollState(0)
    var categoryView by mutableStateOf<CategoryView?>(null)
    var accountView by mutableStateOf(AccountView(""))
    fun openAccount(name:String) {
        accountView=AccountView(name)
        page="账户明细"
    }
    var dialog by mutableStateOf("")
    var filter by mutableStateOf("")
    var entry by mutableStateOf<Entry?>(null)
        private set
    var edit:Bill?
        get()=entry?.bill
        set(value) {
            entry=value?.let {
                if(it.id==0L && it.amount==0L) Entry(it.copy(category=data.categories(it.book,it.income).first,
                    account=data.accounts(it.book).first))
                else if(it.pending && it.account !in data.accounts(it.book).options)
                    Entry(it).apply { draft=it.copy(account="") }
                else Entry(it)
            }
        }
    var tick by mutableIntStateOf(0)
    var locked by mutableStateOf(enabled("lock"))
    var listener by mutableStateOf(false)
    var screen by mutableStateOf(false)
    val hide get() = enabled("hide")
    val auto get() = enabled("auto") && ((listener && (enabled("wechat",true) || enabled("alipay",true) || enabled("bank"))) ||
        (screen && enabled("screen") && (enabled("wechat",true)||enabled("alipay",true))))
    val all get() = data.bills.filter { it.book==book && !it.pending }
    val bills get() = all.filter { YearMonth.from(it.date)==month }
    val pending get() = data.bills.filter { it.pending }
    fun refresh() { refreshDay();listener=ctx.hasListener();screen=ctx.hasScreenService();tick++ }
    fun enabled(k:String, default:Boolean=false): Boolean { tick; return db.prefs.getBoolean(k,default) }
    fun flag(k:String,value:Boolean) {
        db.prefs.edit().putBoolean(k,value).apply()
        if(k=="auto" && value) PaymentNotifications.connect(ctx)
        if(k=="lock") ctx.secure(value)
        if(k=="hide"||k=="lock") runDb { SummaryWidget.updateAll(ctx) }
        tick++
    }
    fun say(s:String) { Toast.makeText(ctx,s,Toast.LENGTH_SHORT).show() }
    fun runDb(work:suspend ()->Unit) {
        ctx.lifecycleScope.launch {
            try { withContext(Dispatchers.IO) { work() } }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { say("操作未完成，请检查数据格式或存储空间") }
        }
    }
    fun back(){ when {
        dialog!="" -> dialog=""
        edit!=null -> edit=null
        page=="分类明细" -> { categoryView=null;page="" }
        page!="" -> page=""
        else->tab=0
    } }
    fun amount(n:Long) = money(n,hide)
}
@Composable
fun Root(u:Ui) {
    LaunchedEffect(u,u.today) {
        // Keep an open ledger on today's date across midnight, including DST changes.
        val midnight=u.today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        delay((midnight-System.currentTimeMillis()).coerceAtLeast(1000L))
        u.refreshDay()
    }
    BackHandler(u.tab!=0 || u.page!="" || u.edit!=null || u.dialog!=""){u.back()}
    val edit=u.edit
    if(edit!=null && u.entry?.fromHome!=true) Editor(u)
    else if(u.page!="") Detail(u)
    else MainTabs(u)
    if(u.dialog!="") Dialogs(u)
    if(u.ctx.tools.status!="") InputProgress(u.ctx.tools)
}
@Composable private fun MainTabs(u:Ui) {
    val swipe=remember(u.tab,u.book,u.day) { SwipeDeleteState() }
    BackHandler(swipe.openId!=null) { swipe.close() }
    Column(Modifier.fillMaxSize().dismissSwipe(swipe)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when(u.tab) {
                0 -> Home(u,swipe)
                1 -> Stats(u)
                2 -> Assets(u,swipe)
                else -> SettingsView(u)
            }
        }
        Row(Modifier.fillMaxWidth().background(White).height(76.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
            listOf("明细","统计","记一笔","资产","我的").forEachIndexed { i,item ->
                val index=if(i>2) i-1 else i
                val on=u.tab==index
                val color=if(on) Green else Muted
                if(i==2) {
                    Row(Modifier.height(54.dp).background(Mint,CircleShape),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(54.dp).background(Forest,CircleShape).roundClick(27){u.edit=Bill(book=u.book)},
                            contentAlignment=Alignment.Center) { IconLine("plus",White,29,"记一笔",2.1f) }
                        Row(Modifier.fillMaxHeight().width(80.dp).roundClick(27){u.ctx.tools.fromHome()}.padding(end=5.dp),
                            horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                            IconLine("语音",Forest,21,width=2.0f)
                            Gap(4);Txt("语音",15,Forest,Bold)
                        }
                    }
                } else Column(Modifier.weight(1f).roundClick { u.tab=index }.padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    IconLine(listOf("list","stats","asset","user")[index],color,23,width=if(on) 2.1f else 1.7f)
                    Gap(4); Txt(item,11,color,if(on) Bold else Medium)
                }
            }
        }
    }
}
