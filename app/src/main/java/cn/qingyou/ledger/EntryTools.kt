package cn.qingyou.ledger

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import java.io.File
import kotlinx.coroutines.*

fun Suggestion.withCategories(data:Ledger,book:String):Suggestion {
    val cat=if(income!=null && category!=null) data.categories(book,income).resolve(category) else category
    return copy(category=cat,account=account?.let { data.accounts(book).resolve(it) })
}

class Entry(val bill:Bill) {
    var fromHome by mutableStateOf(false)
    val draftState=mutableStateOf(bill)
    var draft by draftState
    val inputState=mutableStateOf(if(bill.amount==0L)"" else decimal(bill.amount))
    var input by inputState
    val batch=mutableStateListOf<ReviewLine>()
    var oneBill by mutableStateOf(false)
    var camera by mutableStateOf(false)
    fun receivePicture(result:Suggestion?,data:Ledger) {
        if(result==null) {
            hint="没找到明确金额，请对焦后重拍或选择清晰的截图"
            return
        }
        oneBill=result.oneBill
        val accounts=data.accounts(draft.book)
        batch.clear()
        batch.addAll(result.reviewRows().map { row ->
            val incoming=row.income==true
            val bill=Bill(book=draft.book,amount=row.amount,income=incoming,
                category=data.categories(draft.book,incoming).resolve(row.category ?: if(incoming)"收款" else "其他"),
                merchant=row.title,time=row.time ?: draft.time,
                account=row.account?.let { accounts.resolve(it) } ?: draft.account)
            ReviewLine(bill,row.income!=null,inferredTime=row.time==null,checkAmount=row.checkAmount)
        })
    }
    var transcript by mutableStateOf<String?>(null)
    var hint by mutableStateOf("")
    fun fill(s:Suggestion, amount:Long) {
        val incoming=requireNotNull(s.income)
        val cat=s.category ?: if(incoming==draft.income) draft.category else if(incoming)"收款" else "其他"
        input=decimal(amount)
        draft=draft.copy(income=incoming,category=cat,account=s.account ?: draft.account,time=s.time ?: draft.time,
            note=s.note?.takeIf {it.isNotBlank()} ?: draft.note)
        hint="已填入"+(if(incoming)"收入" else "支出")+"，请核对金额、分类和账户"
    }
}

class EntryTools(private val ctx:MainActivity) {
    private var target:Entry?=null
    private var work:Job?=null
    var status by mutableStateOf("")
        private set
    @Volatile private var finish=false
    private fun valid(e:Entry)=ctx.ui.entry===e && !ctx.isFinishing && !ctx.isDestroyed
    private val permission=ctx.registerForActivityResult(RequestPermission()) { allowed ->
        val e=target
        target=null
        if(e!=null && valid(e)) {
            if(allowed && !ctx.ui.locked) listen(e)
            else {
                if(!allowed) e.hint="未获麦克风权限，可用键盘输入或在应用设置中授权"
                leaveHomeVoice(e)
            }
        }
    }
    private val pick=ctx.registerForActivityResult(PickVisualMedia()) { uri ->
        val e=target
        target=null
        if(e!=null && valid(e) && uri!=null) {
            runTask(e,"正在本机识别图片","未能读取图片，请换一张清晰的截图或小票") {
                val result=withContext(Dispatchers.IO) { LocalInputs.photo(ctx,uri) }
                if(valid(e)) e.receivePicture(result,ctx.ui.data)
            }
        }
    }
    private val requestCamera=ctx.registerForActivityResult(RequestPermission()) { allowed ->
        val e=target
        target=null
        if(e!=null && valid(e)) {
            if(allowed && !ctx.ui.locked) e.camera=true
            else e.hint="需要相机权限才能拍照。也可从相册选择图片"
        }
    }
    fun captured(e:Entry,jpeg:ByteArray,rotation:Int) {
        if(!valid(e) || !e.camera || status!="" || ctx.ui.locked) {
            jpeg.fill(0)
            return
        }
        e.camera=false
        runTask(e,"正在本机识别照片","未能读取照片，请对焦后重拍") {
            try {
                val result=withContext(Dispatchers.Default) { LocalInputs.capture(jpeg,rotation) }
                if(valid(e)) e.receivePicture(result,ctx.ui.data)
            } finally { jpeg.fill(0) }
        }
    }
    fun fromHome() {
        if(status!="" || ctx.ui.edit!=null || ctx.ui.locked) return
        ctx.ui.edit=Bill(book=ctx.ui.book)
        val entry=ctx.ui.entry!!
        entry.fromHome=true
        start(entry,"语音")
    }
    private fun leaveHomeVoice(e:Entry) {
        if(!e.fromHome || !valid(e)) return
        if(e.transcript!=null) e.fromHome=false
        else {
            ctx.ui.edit=null
            if(e.hint.isNotBlank()) ctx.ui.say(e.hint)
        }
    }
    fun start(e:Entry,kind:String) {
        if(!valid(e) || status!="" || ctx.ui.locked) return
        e.hint=""
        e.transcript=null
        target=e
        try {
            when(kind) {
                "相册" -> pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                "拍照" -> {
                    if(ctx.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) {
                        target=null
                        e.camera=true
                    } else requestCamera.launch(Manifest.permission.CAMERA)
                }
                "语音" -> {
                    if(ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) {
                        target=null
                        listen(e)
                    } else permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        } catch(ex:Exception) {
            target=null
            e.hint="无法打开"+kind+"，请检查设备是否支持或改用其他方式"
            leaveHomeVoice(e)
        }
    }
    // Only the pending external activity and the current draft survive a system recreation.
    fun saveTo(out:Bundle) {
        val e=target ?: ctx.ui.entry?.takeIf {it.camera} ?: return
        if(!valid(e)) return
        out.putBoolean("homeVoice",e.fromHome)
        out.putString("pictureBook",e.bill.book)
        out.putString("input",e.input)
        out.putBoolean("incoming",e.draft.income)
        out.putString("cat",e.draft.category)
        out.putLong("time",e.draft.time)
        out.putString("account",e.draft.account)
        out.putString("note",e.draft.note)
        out.putString("merchant",e.draft.merchant)
    }
    fun restore(state:Bundle?) {
        if(state!=null && state.containsKey("pictureBook")) {
            val book=state.getString("pictureBook")!!
            ctx.ui.edit=Bill(book=book)
            target=ctx.ui.entry!!.apply {
                fromHome=state.getBoolean("homeVoice")
                input=state.getString("input","")
                draft=bill.copy(income=state.getBoolean("incoming"),category=state.getString("cat","餐饮"),
                    account=state.getString("account","微信"),time=state.getLong("time"),
                    note=state.getString("note",""),merchant=state.getString("merchant",""))
            }
        }
        // Clean only orphaned private cache files left by the old external camera flow.
        File(ctx.cacheDir,"capture").listFiles()?.filter {it.name.matches(Regex("""receipt--?\d+\.jpg"""))}
            ?.forEach {it.delete()}
    }
    fun stopRecording() { finish=true }
    fun cancel() { work?.cancel(); finish=true }
    fun background() { ctx.ui.entry?.camera=false; if(status=="正在听" || status=="正在识别语音") cancel() }

    private fun runTask(e:Entry,title:String,error:String,block:suspend ()->Unit) {
        status=title
        work=ctx.lifecycleScope.launch {
            try { block() }
            catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { if(valid(e)) e.hint=error }
            catch(ex:LinkageError) { if(valid(e)) e.hint="设备不支持该识别组件，仍可手动输入" }
            finally { status="";leaveHomeVoice(e) }
        }
    }
    private fun listen(e:Entry) {
        finish=false
        runTask(e,"正在听","语音识别失败，请检查麦克风、存储空间后重试") {
            val audio=withContext(Dispatchers.IO) { LocalInputs.record {finish} }
            try {
                status="正在识别语音"
                val words=withContext(Dispatchers.Default) { LocalInputs.transcribe(ctx,audio) }
                if(!valid(e)) return@runTask
                if(words.isBlank()) e.hint="没听清，请靠近麦克风再说一次"
                else {
                    e.transcript=words
                    val s=SmartParser.voice(words)?.withCategories(ctx.ui.data,e.bill.book)
                    if(s==null) e.hint="金额不明确，请修改文字或直接输入金额"
                    else e.fill(s,s.amounts.single())
                }
            } finally { audio.fill(0) }
        }
    }
}
