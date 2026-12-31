package cn.qingyou.ledger

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.*
import com.k2fsa.sherpa.onnx.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs
import kotlin.math.max

object LocalInputs {
    // Preserve the text size in long screenshots. Decode once with a pixel budget, then OCR
    // overlapping sections. The midpoint of each overlap belongs to just one section.
    fun photo(ctx:Context,uri:Uri):Suggestion? {
        require(uri.scheme=="content")
        return decode(ImageDecoder.createSource(ctx.contentResolver,uri))
    }
    fun decode(source:ImageDecoder.Source):Suggestion? {
        val bitmap=ImageDecoder.decodeBitmap(source) { codec, info, _ ->
            val size=info.size
            val scale=maxOf(1.0,size.width/2400.0,size.height/12000.0,kotlin.math.sqrt(size.width*size.height.toDouble()/8_400_000.0))
            if(scale>1) codec.setTargetSize(max(1,(size.width/scale).toInt()),max(1,(size.height/scale).toInt()))
            codec.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return try { readBitmap(bitmap) } finally { bitmap.recycle() }
    }
    // CameraX returns encoded pixels and rotation separately. Do not apply EXIF a second time.
    fun capture(jpeg:ByteArray,rotation:Int):Suggestion? {
        val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(jpeg,0,jpeg.size,options)
        options.inJustDecodeBounds=false
        options.inSampleSize=1
        while(options.outWidth.toLong()*options.outHeight/options.inSampleSize/options.inSampleSize>8_400_000L)
            options.inSampleSize*=2
        val raw=BitmapFactory.decodeByteArray(jpeg,0,jpeg.size,options) ?: return null
        jpeg.fill(0)
        val photo=try {
            if(rotation==0) raw else Bitmap.createBitmap(raw,0,0,raw.width,raw.height,Matrix().apply {
                postRotate(rotation.toFloat())
            },true)
        } finally { if(rotation!=0) raw.recycle() }
        return try { readBitmap(photo,secondPass=true) } finally { photo.recycle() }
    }

    private data class Part(val text:String,val x:Int,val y:Double,val h:Int)
    private data class Scan(val result:Suggestion?,val skew:Double)
    // Keep this overload for single-pass gallery recognition.
    fun readBitmap(bitmap:Bitmap):Suggestion?=readBitmap(bitmap,false)
    private fun readBitmap(bitmap:Bitmap,secondPass:Boolean):Suggestion? {
        val recognizer=TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        try {
            val first=scan(bitmap,recognizer)
            if(!secondPass) return first.result
            val corrected=enhance(bitmap,first.skew)
            val other=try {scan(corrected,recognizer).result} finally {corrected.recycle()}
            return PhotoParser.compare(first.result,other)
        } finally { recognizer.close() }
    }
    private fun enhance(bitmap:Bitmap,skew:Double):Bitmap {
        // Level the baselines and increase contrast for grey thermal paper and weak print.
        val angle=-Math.toDegrees(kotlin.math.atan(skew)).toFloat()
        val transform=Matrix().apply { setRotate(angle) }
        val bounds=RectF(0f,0f,bitmap.width.toFloat(),bitmap.height.toFloat())
        transform.mapRect(bounds)
        val scale=minOf(1.45f,1600f/bitmap.width.coerceAtMost(1600),
            kotlin.math.sqrt(6_000_000f/(bounds.width()*bounds.height())))
        transform.postTranslate(-bounds.left,-bounds.top)
        transform.postScale(scale,scale)
        val toned=Bitmap.createBitmap((bounds.width()*scale).toInt().coerceAtLeast(1),
            (bounds.height()*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        val contrast=ColorMatrix(floatArrayOf(
            .39f,.78f,.15f,0f,-42f, .39f,.78f,.15f,0f,-42f, .39f,.78f,.15f,0f,-42f, 0f,0f,0f,1f,0f))
        Canvas(toned).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap,transform,Paint(Paint.FILTER_BITMAP_FLAG).also {it.colorFilter=ColorMatrixColorFilter(contrast)})
        }
        return toned
    }
    private fun scan(bitmap:Bitmap,recognizer:com.google.mlkit.vision.text.TextRecognizer):Scan {
        var skew=0.0
        val parts=mutableListOf<Part>()
        val step=if(bitmap.height<=3000)bitmap.height else 2000
        for(start in 0 until bitmap.height step step) {
            val top=max(0,start-180)
            val bottom=minOf(bitmap.height,start+step+180)
            val tile=Bitmap.createBitmap(bitmap,0,top,bitmap.width,bottom-top)
            try {
                val text=Tasks.await(recognizer.process(InputImage.fromBitmap(tile,0)))
                val lines=text.textBlocks.flatMap {it.lines}
                // Estimate tilt from word baselines so a right-aligned price stays with its row.
                val slopes=lines.mapNotNull { line->
                    val p=line.cornerPoints ?: return@mapNotNull null
                    if(p.size<2 || p[1].x-p[0].x<60) null
                    else ((p[1].y-p[0].y).toDouble()/(p[1].x-p[0].x)).takeIf {abs(it)<0.25}
                }.sorted()
                val slope=if(slopes.size>=3)slopes[slopes.size/2] else 0.0
                if(step==bitmap.height) skew=slope
                for(line in lines) {
                    val box=line.boundingBox ?: continue
                    val center=box.centerY()+top
                    if(center !in start until start+step) continue
                    if(line.confidence in 0.001f..0.25f && line.text.none(Char::isDigit)) continue
                    parts+=Part(line.text,box.left,center-slope*(box.centerX()-bitmap.width/2),box.height())
                }
            } finally { if(tile!==bitmap) tile.recycle() }
        }
        val rows=mutableListOf<MutableList<Part>>()
        for(part in parts.sortedBy { it.y }) {
            val last=rows.lastOrNull()?.firstOrNull()
            if(last==null || abs(last.y-part.y)>max(last.h,part.h)*0.5) rows+=mutableListOf(part)
            else rows.last()+=part
        }
        return Scan(SmartParser.photo(rows.map { row -> row.sortedBy {it.x}.joinToString(" "){it.text} }),skew)
    }

    private const val RATE=16000
    @SuppressLint("MissingPermission")
    suspend fun record(stop:()->Boolean):ShortArray {
        val min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        require(min>0)
        val recorder=AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,max(min,8192))
        val buffer=ShortArray(12*RATE)
        try {
            recorder.startRecording()
            check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING)
            var count=0
            while(count<buffer.size && !stop()) {
                currentCoroutineContext().ensureActive()
                val n=recorder.read(buffer,count,minOf(1600,buffer.size-count))
                check(n>0)
                count+=n
            }
            return buffer.copyOf(count)
        } finally {
            if(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING) runCatching { recorder.stop() }
            recorder.release()
            buffer.fill(0)
        }
    }
    // One native recognizer at a time, also when the previous screen was just cancelled.
    private val decoder=Mutex()
    suspend fun transcribe(ctx:Context,samples:ShortArray):String = decoder.withLock {
        if(samples.size<2400) return@withLock ""
        val peak=samples.maxOf { abs(it.toInt()) }
        if(peak<60) return@withLock ""
        // Give softly spoken amounts some headroom and keep the last syllable at the stop tap.
        val gain=(24000f/peak).coerceIn(1f,6f)/32768f
        val audio=FloatArray(samples.size+RATE/4)
        samples.forEachIndexed { i,v -> audio[i]=v*gain }
        try {
            val config=OfflineRecognizerConfig(
                featConfig=FeatureConfig(sampleRate=RATE,featureDim=80),
                modelConfig=OfflineModelConfig(
                    senseVoice=OfflineSenseVoiceModelConfig(
                        model="sense/model.int8.onnx",language="zh",useInverseTextNormalization=false),
                    tokens="sense/tokens.txt",numThreads=2,provider="cpu"))
            currentCoroutineContext().ensureActive()
            val recognizer=OfflineRecognizer(ctx.assets,config)
            try {
                currentCoroutineContext().ensureActive()
                val stream=recognizer.createStream()
                try {
                    stream.acceptWaveform(audio,RATE)
                    recognizer.decode(stream)
                    recognizer.getResult(stream).text.trim().replace(" ","")
                } finally { stream.release() }
            } finally { recognizer.release() }
        } finally { audio.fill(0f) }
    }
}
