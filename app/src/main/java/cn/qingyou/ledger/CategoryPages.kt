package cn.qingyou.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
fun CategoryPages(names:List<String>,selected:String,capacity:Int,content:@Composable (List<String>)->Unit) {
    if(names.size<=capacity) {
        content(names)
        return
    }
    val count=(names.size+capacity-1)/capacity
    val selectedPage=names.indexOf(selected).coerceAtLeast(0)/capacity
    val pager=rememberPagerState(initialPage=selectedPage) { count }
    // A saved new category may reach the draft before the refreshed database list.
    LaunchedEffect(selected,selectedPage) {
        if(selected in names && pager.currentPage!=selectedPage) pager.scrollToPage(selectedPage)
    }
    HorizontalPager(state=pager,modifier=Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top) { page ->
        val start=page*capacity
        Column(Modifier.fillMaxWidth()) { content(names.subList(start,minOf(start+capacity,names.size))) }
    }
    val current=pager.currentPage.coerceAtMost(count-1)
    Row(Modifier.fillMaxWidth().height(14.dp).semantics {
        contentDescription="分类第${current+1}页，共${count}页"
    },horizontalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically) {
        if(count>8) Txt("${current+1} / $count",10,Muted)
        else repeat(count) { page ->
            val active=page==current
            Box(Modifier.size(if(active) 14.dp else 5.dp,5.dp).background(if(active) Green else Green.copy(.2f),CircleShape))
        }
    }
}
