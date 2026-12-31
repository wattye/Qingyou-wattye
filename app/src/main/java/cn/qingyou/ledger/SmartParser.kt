package cn.qingyou.ledger

import java.time.LocalDateTime
import java.text.Normalizer

data class Suggestion(
    val amounts:List<Long>, val category:String?=null, val account:String?=null,
    val income:Boolean?=null, val time:Long?=null, val note:String?=null,
    val rows:List<PhotoBill> = emptyList(), val oneBill:Boolean=false, val checkAmount:Boolean=false
)

fun Suggestion.reviewRows():List<PhotoBill> = rows.ifEmpty {
    amounts.map { PhotoBill(it,income,"",account,time,category,checkAmount) }
}

object SmartParser {
    private val digits="零一二三四五六七八九"
    private const val num="[零〇一二两三四五六七八九十百千万0-9]"
    private const val unit="[零〇一二两三四五六七八九0-9]"
    private val price=Regex("""$num+(?:[点.]$unit+)?(?:[元块]钱?(?:半|${unit}{1,2}(?:[角毛]$unit?分?|分)?)?|[角毛]$unit?分?|分(?!钟))?""")
    private fun integer(s:String):Long? {
        // A last digit following 百 / 千 / 万 without 零 is the next lower place.
        if(s.length>=3 && s[s.length-2] in "百千万") {
            val d=s.last().digitToIntOrNull() ?: digits.indexOf(s.last())
            if(d>0) {
                val base=integer(s.dropLast(1)) ?: return null
                return base+d*when(s[s.length-2]) { '百'->10; '千'->100; else->1000 }
            }
        }
        var total=0L; var section=0L; var n=0L
        if(s.length>15) return null
        for(c in s) {
            val d=c.digitToIntOrNull() ?: digits.indexOf(c)
            if(d>=0) { n=n*10+d; if(n>999999999L) return null; continue }
            if(c=='万') { total+=(section+n)*10000; section=0; n=0;continue }
            val scale=when(c) { '十'->10;'百'->100;'千'->1000;else->return null }
            section+=(if(n==0L)1L else n)*scale
            n=0
        }
        return (total+section+n).takeIf { it in 0..999999999L }
    }
    private fun spoken(s:String):Long? {
        val raw=s.replace('两','二').replace('〇','零').replace('块','元').replace('点','.').replace("钱","").replace("半","五")
        if('元' !in raw && raw.any { it in "角毛分" }) {
            if('.' in raw) return null
            val parts=raw.split('毛','角')
            val n=integer(parts.first().removeSuffix("分")) ?: return null
            val value=if(parts.size==1)n else n*10+(integer(parts[1].removeSuffix("分")) ?: return null)
            return value.takeIf { it in 1..LIMIT }
        }
        val whole=raw.substringBefore('元')
        val main=integer(whole.substringBefore('.')) ?: return null
        if('.' in whole && '元' in raw && raw.substringAfter('元').isNotEmpty()) return null
        val frac=if('.' in whole) whole.substringAfter('.') else raw.substringAfter('元',"")
        val f=frac.filterNot { it in "角毛分" }
        if(f.length>2) return null
        val value=if(f.isEmpty())0 else (integer(f) ?: return null)*if(f.length==1 && !frac.endsWith("分"))10 else 1
        return (main*100+value).takeIf { it in 1..LIMIT }
    }
    private val actions=Regex("花费了?|花了?|用了?|支付了?|付了?|消费了?|支出了?|收到了?|收入了?|赚了?|到账了?|一共|总共|扣了?|记一笔|帮我记|请记|人民币")
    internal fun channel(s:String):String? {
        val sources=accounts.dropLast(1).filter { it in s }
        return sources.filter { it=="微信" || it=="支付宝" }.singleOrNull() ?: sources.singleOrNull()
    }
    fun voice(text:String, now:LocalDateTime=LocalDateTime.now()):Suggestion? {
        val raw=Normalizer.normalize(text,Normalizer.Form.NFKC)
            .replace(Regex("""[\s，,。！!？?、]"""),"").removeSuffix(".")
            .replace(Regex("(?<=$num)快(?=$unit|钱|$)"),"块")
            .replace(Regex("(?<=$num)原(?=钱|$)"),"元")
        if(raw.isEmpty() || raw.length>160) return null
        val days=when { "前天" in raw->2L; "昨天" in raw || "昨晚" in raw->1L;else->0L }
        val day=now.minusDays(days)
        val s=raw.replace(Regex("今天|今日|昨天|前天|昨晚|今晚|上午|下午|晚上|中午|早上|记一笔|帮我记|请记|人民币"),"")
        val matches=price.findAll(s).filter { m->
            val suffix=s.drop(m.range.last+1)
            val before=s.take(m.range.first)
            !Regex("^[年月日号次个件杯份瓶笔人盒包张公里斤袋]").containsMatchIn(suffix) &&
                (suffix.isEmpty() || m.value.any { it in "元块角毛分" } || actions.containsMatchIn(before.takeLast(3)))
        }.toList()
        if(matches.size!=1) return null
        val m=matches.single()
        val amount=spoken(m.value) ?: return null
        val purpose=s.replace("支付宝","")
        val income=Regex("工资|收入|入账|收到|收款|到账|退款|奖金|赚了").containsMatchIn(purpose) &&
            !Regex("花了|支付|支出|消费").containsMatchIn(purpose)
        val category=when {
            income && "奖金" in s -> "奖金"
            !income && Regex("早餐|午饭|午餐|晚饭|夜宵|早饭|吃|外卖|饮料|奶茶|咖啡|快餐|餐厅|买菜|买水|米粉|牛奶").containsMatchIn(s) -> "餐饮"
            !income && Regex("买药|挂号|看病|药费").containsMatchIn(s) -> "医疗"
            !income && Regex("车费|公交|坐车|高铁|骑车|打的").containsMatchIn(s) -> "交通"
            !income && Regex("买书|考试|报名费").containsMatchIn(s) -> "学习"
            !income && Regex("买|购物|超市").containsMatchIn(s) && categoryFor(s,false)=="其他" -> "购物"
            else -> categoryFor(s,income)
        }
        val note=s.removeRange(m.range).replace(Regex("用?微信|用?支付宝|银行卡|现金|信用卡|付款了?|支付了?"),"")
            .replace(actions,"").trim('我','钱','了','的','用','是','块','元','¥','￥').take(60)
        return Suggestion(listOf(amount),category,channel(s),income,day.stamp(),note)
    }

    fun photo(lines:List<String>):Suggestion? = PhotoParser.parse(lines)
}
