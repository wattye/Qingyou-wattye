package cn.qingyou.ledger

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt

private val actionWidth=72.dp
private val deleteRed=Color(0xFFCD3C39)

@Stable
class SwipeDeleteState {
    var openId by mutableStateOf<String?>(null)
    var host:LayoutCoordinates?=null
    var action:LayoutCoordinates?=null

    fun close() {
        openId=null
        action=null
    }
}

// Capture the first press outside the button before the row or bottom bar handles it.
// Leave subsequent moves to the list so a vertical drag can still scroll.
fun Modifier.dismissSwipe(state:SwipeDeleteState):Modifier =
    onGloballyPositioned { state.host=it }.pointerInput(state) {
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            if(state.openId!=null) {
                val host=state.host
                val action=state.action
                if(host?.isAttached!=true || action?.isAttached!=true ||
                    down.position !in host.localBoundingBoxOf(action)) {
                    down.consume()
                    state.close()
                }
            }
        }
    }

@Composable
fun SwipeDeleteRow(id:String,state:SwipeDeleteState,onDelete:()->Unit,content:@Composable ()->Unit) {
    val width=with(LocalDensity.current) { actionWidth.toPx() }
    val open=state.openId==id
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val reveal by animateFloatAsState(
        targetValue=when { dragging->drag; open->width; else->0f },
        animationSpec=if(dragging) snap() else tween(155),
        label="左滑删除"
    )
    DisposableEffect(state,id) {
        onDispose { if(state.openId==id) state.close() }
    }
    Box(Modifier.fillMaxWidth().pointerInput(state,id,width) {
        detectHorizontalDragGestures(
            onDragStart={ drag=0f; dragging=true },
            onDragCancel={ dragging=false },
            onDragEnd={
                if(drag>=width*.35f) state.openId=id
                dragging=false
            }
        ) { change,dx ->
            change.consume()
            drag=(drag-dx).coerceIn(0f,width)
        }
    }) {
        if(open || reveal>0f) {
            Box(Modifier.matchParentSize(),contentAlignment=Alignment.CenterEnd) {
                val button=if(open) Modifier.onGloballyPositioned {
                    if(state.openId==id) state.action=it
                }.clickable(role=Role.Button) {
                    if(state.openId==id) {
                        state.close()
                        onDelete()
                    }
                } else Modifier
                Column(Modifier.width(actionWidth).fillMaxHeight()
                    .absoluteOffset { IntOffset(actionWidth.roundToPx()-reveal.roundToInt(),0) }
                    .background(deleteRed).then(button),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    IconLine("del",White,20)
                    Gap(2)
                    Txt("删除",14,White,Semi)
                }
            }
        }
        // Slide the icon out, then use the row's flexible space to keep the name and price visible.
        Box(Modifier.layout { measurable,constraints ->
            val exposed=reveal.roundToInt()
            val shift=minOf(exposed,57.dp.roundToPx())
            val row=measurable.measure(constraints.offset(horizontal=shift-exposed))
            layout(constraints.maxWidth,row.height) { row.place(-shift,0) }
        }.background(White)) { content() }
    }
}
