package cn.qingyou.ledger

import android.graphics.ImageFormat
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Observer

// Only bind a still camera while this screen is active. No output URI, file or MediaStore entry.
@Composable fun ReceiptCamera(u:Ui,entry:Entry) {
    val ctx=u.ctx
    var ready by remember { mutableStateOf(false) }
    var taking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val view=remember(ctx) { PreviewView(ctx).apply {
        implementationMode=PreviewView.ImplementationMode.COMPATIBLE
        scaleType=PreviewView.ScaleType.FIT_CENTER
    } }
    val camera=remember(ctx) { LifecycleCameraController(ctx) }
    fun close() { entry.camera=false }
    BackHandler(onBack=::close)
    DisposableEffect(ctx,entry) {
        ctx.secure(true)
        var active=true
        val stream=Observer<PreviewView.StreamState> { state ->
            ready=state==PreviewView.StreamState.STREAMING
        }
        view.previewStreamState.observe(ctx,stream)
        fun unavailable() {
            error="相机暂不可用，请返回检查权限或从相册选图"
            ready=false
        }
        try {
            camera.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            camera.imageCaptureMode=ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            camera.imageCaptureResolutionSelector=ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(2560,1920),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()
            val init=camera.initializationFuture
            init.addListener({
                if(active && entry.camera) try {
                    init.get()
                    view.controller=camera
                    camera.bindToLifecycle(ctx)
                } catch(_:Exception) { unavailable() }
            },ctx.mainExecutor)
        } catch(_:Exception) { unavailable() }
        onDispose {
            active=false
            view.previewStreamState.removeObserver(stream)
            view.controller=null
            camera.unbind()
            ctx.secure(u.enabled("lock"))
        }
    }
    fun shoot() {
        if(!ready || taking) return
        taking=true
        error=""
        fun retry() {
            taking=false
            error="未能拍摄，请重新对焦后再拍"
        }
        try {
            camera.takePicture(ctx.mainExecutor,object:ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image:ImageProxy) {
                    try {
                        if(!entry.camera || u.entry!==entry) return
                        check(image.format==ImageFormat.JPEG)
                        val buffer=image.planes[0].buffer
                        val bytes=ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        ctx.tools.captured(entry,bytes,image.imageInfo.rotationDegrees)
                    } catch(_:Exception) { retry() }
                    finally { image.close() }
                }
                override fun onError(exception:ImageCaptureException) { retry() }
            })
        } catch(_:Exception) { retry() }
    }
    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
        Header("拍照识别",::close,54) { Txt("照片不保存",13,Green,Semi);Gap(12) }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            AndroidView(factory={view},modifier=Modifier.fillMaxSize())
        }
        Gap(12)
        Txt(when {
            error.isNotEmpty()->error
            taking->"正在拍摄，请保持稳定"
            !ready->"正在打开相机…"
            else->"点按文字对焦，尽量拍全金额和收支标记"
        },14,if(error.isEmpty())Ink else Coral,Medium,Modifier.padding(horizontal=16.dp),2)
        Gap(12)
        Box(Modifier.size(76.dp).border(3.dp,if(ready)Green else Muted,CircleShape)
            .padding(6.dp).background(if(ready && !taking)Green else Muted,CircleShape)
            .semantics { contentDescription="拍照并识别" }.clickable(enabled=ready && !taking,onClick=::shoot),
            contentAlignment=Alignment.Center) { IconLine("拍照",White,30) }
        Gap(16)
    }
}
