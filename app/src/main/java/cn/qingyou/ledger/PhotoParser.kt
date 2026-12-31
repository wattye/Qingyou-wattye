package cn.qingyou.ledger

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class PhotoBill(val amount:Long,val income:Boolean?,val title:String,val account:String?,
                     val time:Long?,val category:String?,val checkAmount:Boolean=false)

object PhotoParser {
    private val number=Regex("""(?<![\d.,])(?:\d{1,3}(?:,\d{3})+|\d{1,9})(?:\.\d{1,2})?(?![\d.,])""")
    private val day=Regex("""(?<![\d.])(?:(20\d{2})[-/年])?(\d{1,2})[-/月](\d{1,2})日?(?![\d.])|今天|昨天|前天""")
    private val clock=Regex("""(?<!\d)([01]?\d|2[0-3]):([0-5]\d)(?::\d\d)?(?!\d)""")
    private val symbol=Regex("""(?:([+−–—-])\s*¥?|¥\s*([+−–—-]))\s*$""")
    private val labels=Regex(
        "原(?:支付|付款|交易|订单|商品)金额|优惠券?金额|优惠合计|余额(?:宝)?|减免金额|折扣金额|手续费|未优惠金额|已省|立减|退款前|"+
        "原价|小计|优惠券?|减免|折扣|找零|积分|节省|抹零|现金收款|数量|订单号|单价|折让|税额|运费|"+
        "退款金额|到账金额|收款金额|支出金额|收入金额|实付合计|实付金额|实际支付|实际付款|实付款|实付|实收金额|支付金额|付款金额|本次扣款|扣款金额|"+
        "合计金额|总金额|应付金额|应收金额|应付合计|应收合计|应付|应收|交易金额|订单金额|商品金额|总计|合计|总额|金额|实收|折后|(?i:total)")
    private fun rank(label:String?)=when(label?.lowercase()) {
        "实付合计","实付金额","实际支付","实际付款","实付款","实付","退款金额","到账金额","收款金额","支出金额","收入金额","扣款金额","本次扣款","折后" -> 8
        "支付金额","付款金额" -> 7
        "应付金额","应收金额","应付合计","应收合计","应付","应收","交易金额" -> 5
        "合计金额","总金额","总计","合计","总额","total" -> 4
        "实收金额","实收","金额" -> 3
        "订单金额","商品金额" -> 2
        null -> 0
        else -> -1
    }
    private val identifiers=Regex("^原(?:支|付|交易|商品|订单)|订单编号|流水号|条形码|联系电话|会员号|交易单号")
    private val unsettled=Regex("交易关闭|支付失败|转账失败|已取消|已撤销|已关闭|待付款|待支付|待收款|等待收款|退款中|退款失败|未到账|尚未收款|未收款|未完成|待入账|待转账|待领取|待对方收款|未支付|未付款")
    private fun ignored(line:String)=identifiers.containsMatchIn(line) || unsettled.containsMatchIn(line)
    private val summary=Regex("""(?:本月|本周|本日|当月|今日|本年|累计|月度|总|全部)(?:支出|收入|收支|消费|收款)|(?:支出|收入|收款)(?:共|合计|总计|总额)|支出.*收入|收入.*支出|共\d+笔""")
    private val receipt=Regex("小票|收银员|收银台|找零|商品合计|单价|商品数量|购物清单|应收合计|应付合计|实付合计")
    private val listHeader=Regex("账单列表|收支明细|交易明细|交易记录|账单流水|全部账单|全部交易|零钱明细|余额明细|我的账单|账单$|收支记录")
    private val outbound=Regex("(?:对方|商家|收款方|收款人)已收款|对方已接收|对方已领取|已转给(?!你|您|我)|转账支出|转出|转(?:账-?)?给(?!你|您|我)|付款给(?!你|您|我)|向(?!你|您|我).{1,20}(?:转账|付款|支付)|支出|已支付|支付成功|已付款|付款成功|支付完成|付款完成|消费成功|扣款成功|成功扣款|已扣款|付款金额|支付金额|扣款金额|实际支付|实付|应付|使用.{1,24}支付|付款码支付|扫码付款|商户消费|消费支出|发出红包|发红包")
    private val inbound=Regex("转账收款|转账收入|转账到账|转账-?来自|来自.{1,18}的转账|收到(?:了)?(?:一笔)?(?:微信|支付宝)?(?:转账|红包|款项|付款|退款|汇款)|向(?:你|您|我)(?:付款|转账|支付)|(?:转账|转|付款)给(?:你|您|我)|已存入零钱|存入余额|转入|入账金额|已入账|工资到账|工资收入|收入|收款到账|收款成功|收款金额|收款已到账|二维码收款|收钱到账|到账金额|(?:已|成功)到账|已收款|成功收款|收款码到账|收款通知|领取红包|退款成功|退款已到账|退款到账|退款金额|已退款|已退回|退回零钱|支付宝到账|收款方式|已收钱|收钱成功|已转入|转账已收|^收款(?:[¥:+0-9]|$)|^到账(?:[¥:+0-9]|$)")
    private val paperTotal=Regex("实际付款|实收|应收|应付|合计|总计|总金额|总额|找零|购物小票|收银员|(?i:total)")
    private val walletLine=Regex("""^(?:微信支付|微信扫码|支付宝支付|支付宝扫码|银行卡支付|支付宝)[:¥]?$""")
    private val payLine=Regex("""^(?:支付|付款|消费|扣款|收款|转账|到账|退款|工资|支出|收入|转入|转出|入账)[:¥]?$""")
    private val details=Regex("^(?:当前状态|支付方式|付款方式|收款方式|收款方|付款方|订单|支付时间|交易时间|账单详情|交易详情|商户单号|账单分类|转账备注|备注|支付凭证)")
    private val paidWith=Regex("使用(?:零钱通?|余额宝?|银行卡|信用卡|花呗)付|使用.{1,28}(?:支付|付款)|(?:零钱通?|余额宝?|银行卡|信用卡|花呗)(?:支付|付款)(?:成功)?$")
    private val cardAction=Regex("支付成功|付款成功|已支付|收款到账|收款成功|已存入零钱|收到转账|二维码收款|转账收款|退款到账|退款成功|已退款")
    private val navigation=Regex("详情|支付服务|查看账单|留言|复购|咨询|通知中心|优惠券|当前状态|账单分类|支付方式|付款方式|订单号|交易时间|已完成|交易成功")
    private val onlyCurrency=Regex("""^(?:[Yy¥￥*羊]|RMB|CNY|人民币|元)$""")
    private fun compact(s:String)=s.replace(" ","")
    private fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC)
        .replace('額','额').replace('賬','账').replace('帳','账').replace('轉','转')
        .replace('滿','满').replace('銀','银').replace('錢','钱').replace('費','费')
        .replace('餘','余').replace('計','计').replace('實','实').replace('優','优')
        .replace(Regex("余[颜颧頟頷]"),"余额")
        .replace(Regex("使用零[线錢绒]"),"使用零钱")
        .replace(Regex("""(?<=\d)\s*,\s*(?=\d{3}(?:[.,]|$))"""),",")
        .replace(Regex("""\s*([.:])\s*"""),"$1").replace(Regex("""\s+""")," ").trim().take(260)
    private data class Price(val row:Int,val value:Long,val weight:Int,val sign:Boolean?,val name:String,val label:String?)
    private fun prices(lines:List<String>,paper:Boolean):List<Price> = buildList {
        var pending:String?=null
        var pendingSign:String?=null
        for((i,line) in lines.withIndex()) {
            val previous=pending
            val prevSign=pendingSign
            pending=null
            pendingSign=null
            if(ignored(compact(line)) || summary.containsMatchIn(compact(line)) ||
                Regex("(?i)(?:KB|MB|GB)/S|[45]G[+丨| ]").containsMatchIn(line)) continue
            val below=compact(lines.getOrNull(i+1).orEmpty())
            if(unsettled.matches(below) || below.startsWith("当前状态") && unsettled.containsMatchIn(below)) continue
            val method=paidWith.containsMatchIn(compact(line))
            val tags=if(method) emptyList() else labels.findAll(line).toList()
            if(tags.isNotEmpty() && line.substring(tags.last().range.last+1).none(Char::isDigit)) pending=tags.last().value
            if(symbol.matches(line)) pendingSign=line
            val dates=(day.findAll(line)+clock.findAll(line)).map{it.range}.toList()
            for(m in number.findAll(line)) {
                if(dates.any {m.range.first in it}) continue
                val before=line.take(m.range.first).trimEnd()
                val after=line.drop(m.range.last+1).trimStart()
                if(after.startsWith("%") || after.startsWith(":") || before.endsWith(":") && before.dropLast(1).lastOrNull()?.isDigit()==true ||
                    Regex("^[年月日件个笔]").containsMatchIn(after) || before.endsWith("年")) continue
                val label=tags.lastOrNull { it.range.last<m.range.first }?.value ?:
                    previous?.takeIf {before.all { it in "¥+-−–— :" }}
                val score=rank(label)
                if(score<0 || m.value.length>=7 && "." !in m.value && !after.startsWith("元")) continue
                val prefix=if(before.isEmpty())prevSign.orEmpty() else before
                val sig=symbol.find(prefix)
                val sign=sig?.let { '+' in it.value }
                val currency=before.endsWith("¥") || after.startsWith("元") ||
                    Regex("""(?:^|[\s\u4e00-\u9fff])[Yy]$""").containsMatchIn(before)
                val value=cents(m.value.replace(",","")) ?: continue
                val name=before.take(sig?.range?.first ?: before.length).trimEnd(' ',':','¥')
                val weight=when {
                    paper && score>0 -> score
                    paper && (walletLine.matches(compact(before)) || method) -> 7
                    paper && sign!=null -> 2
                    sign!=null -> 9
                    score>0 -> score
                    currency || payLine.matches(compact(before)) -> 2
                    m.value.contains('.') && m.value.substringAfter('.').length==2 -> 1
                    else -> continue
                }
                add(Price(i,value,weight,sign,name,label))
            }
        }
    }
    // Direction belongs to a transaction. Neither discounts nor a counterparty's receipt are incoming money.
    private fun direction(text:String,sign:Boolean?,paper:Boolean=false):Boolean? {
        val active=text.lineSequence().map(::compact).filterNot { ignored(it) || summary.containsMatchIn(it) ||
            it.startsWith("原支付") || it.startsWith("原付款") || it.startsWith("原交易") || it.startsWith("备注") || it.startsWith("转账备注") }.toList()
        val paying=active.any { paidWith.containsMatchIn(it) || outbound.containsMatchIn(it) ||
            Regex("""^(支付|付款|消费|扣款)[:¥0-9-]""").containsMatchIn(it) }
        val receiving=active.any { inbound.containsMatchIn(it.replace(Regex("(?:对方|商家|收款方|收款人)已收款"),"")) ||
            Regex("""^(退款|工资|入账)[:¥+0-9]""").containsMatchIn(it) }
        if(paying && receiving) return null
        val words=when {
            paying->false
            receiving->true
            else->null
        }
        if(sign!=null && words!=null && sign!=words) return null
        return sign ?: words ?: if(paper) false else null
    }
    private fun category(text:String,income:Boolean?)=when(income) {
        true -> when {
            "退款" in text || "退回" in text -> "退款"
            "奖金" in text -> "奖金"
            else -> categoryFor(text,true)
        }
        false -> if("零食" in text) "餐饮"
            else if(Regex("超市|便利店|百货|商场|购物中心").containsMatchIn(text)) "购物"
            else categoryFor(text,false).takeUnless {it=="其他"}
        null -> null
    }
    private fun dateOf(line:String,today:LocalDate):LocalDate? {
        val match=day.find(line) ?: return null
        return when(match.value) {
            "今天" -> today
            "昨天" -> today.minusDays(1)
            "前天" -> today.minusDays(2)
            else -> runCatching {
                val (y,m,d)=match.destructured
                val parsed=LocalDate.of(y.toIntOrNull() ?: today.year,m.toInt(),d.toInt())
                if(y.isEmpty() && parsed>today) parsed.minusYears(1) else parsed
            }.getOrNull()
        }
    }
    private fun timeOf(line:String):LocalTime?=clock.find(line)?.let { LocalTime.of(it.groupValues[1].toInt(),it.groupValues[2].toInt()) }
    // Currency glyphs routinely turn into Latin letters. Never copy UI chrome or an
    // isolated icon into a merchant. Leave a doubtful name blank for manual review.
    private fun titleOf(line:String,card:Boolean=false):String {
        var name=line.replace(clock,"").replace(day,"").trim { !it.isLetterOrDigit() }
            .replace(Regex("""(?:\s+[Yy羊]|(?<=[\u4e00-\u9fff])[Yy])$"""),"")
            .trim { !it.isLetterOrDigit() }
        if(card) name=name.replace(Regex("""^[A-Za-z]\s*(?=[\u4e00-\u9fff]{3,})"""),"")
        if(name.length !in 2..48 || name.none(Char::isLetter) || onlyCurrency.matches(name) ||
            details.containsMatchIn(name) || listHeader.containsMatchIn(name) || summary.containsMatchIn(name) ||
            navigation.containsMatchIn(name) || paidWith.containsMatchIn(name) || cardAction.containsMatchIn(name) ||
            name in listOf("微信支付","微信","支付宝","交易成功","转账成功","付款金额","收款金额","使用零钱","对方已收款") ||
            Regex("""[�|{}<>\\]|[^\p{L}\p{N}\s]{3,}|\d{8}""").containsMatchIn(name)) return ""
        return name
    }

    // A wallet message has its own action ABOVE its amount and may end in a
    // "交易详情" link. Such a link is not a header for the entire screenshot.
    private fun paymentCards(data:List<String>,prices:List<Price>,now:LocalDateTime):List<PhotoBill> {
        val anchors=data.indices.filter {
            val line=compact(data[it])
            !ignored(line) && (paidWith.containsMatchIn(line) || cardAction.containsMatchIn(line))
        }
        if(anchors.isEmpty() || anchors.none {paidWith.containsMatchIn(compact(data[it]))} &&
            (anchors.size<2 || data.none { "详情" in it || timeOf(it)!=null })) return emptyList()
        val result=mutableListOf<PhotoBill>()
        val channel=SmartParser.channel(data.take(6).joinToString("\n"))
        val today=now.toLocalDate()
        var currentDate:LocalDate?=null
        var start=0
        val used=mutableSetOf<Int>()
        for((index,at) in anchors.withIndex()) {
            val end=minOf(at+4,anchors.getOrNull(index+1) ?: data.size)
            val candidate=prices.firstOrNull {it.row in at until end && it.label !in listOf("订单金额","商品金额")} ?: continue
            if(candidate.row in used || (at..candidate.row).any {ignored(compact(data[it]))}) continue
            val before=data.subList(start,at)
            val stamp=before.indexOfLast {timeOf(it)!=null || dateOf(it,today)!=null}
            val meta=before.getOrNull(stamp).orEmpty()
            currentDate=before.mapNotNull {dateOf(it,today)}.lastOrNull() ?: currentDate
            val time=timeOf(meta)?.let { LocalDateTime.of(currentDate ?: today,it).stamp() }
            val title=before.drop(stamp+1).takeLast(2).asReversed()
                .firstNotNullOfOrNull { s-> titleOf(s,true).takeIf { it.isNotEmpty() && !ignored(it) } }.orEmpty()
            val action=compact(data[at])
            val income=direction(action,candidate.sign)
            val account=channel ?: if("零钱" in action) "微信" else SmartParser.channel(action)
            result+=PhotoBill(candidate.value,income,title,account,time,category(title+action,income))
            start=candidate.row+1
            used+=candidate.row
        }
        // If a separate row has no readable action, let the list path keep it too.
        if(prices.any { it.row !in used && it.label==null }) return emptyList()
        return result
    }

    private fun transactions(data:List<String>,prices:List<Price>,header:Boolean,now:LocalDateTime):List<PhotoBill> {
        val priced=prices.groupBy {it.row}
        val channel=SmartParser.channel(data.take(3).filter { it in listOf("微信","微信支付","支付宝","微信账单","支付宝账单") }.joinToString())
        val today=now.toLocalDate()
        val rows=mutableListOf<PhotoBill>()
        var currentDate:LocalDate?=null
        for((i,line) in data.withIndex()) {
            val rowDate=dateOf(line,today)
            if(rowDate!=null) currentDate=rowDate
            val price=priced[i]?.singleOrNull() ?: continue
            if(price.label!=null && !header) continue
            if(price.label!=null && price.label !in listOf("收入金额","支出金额","收款金额","付款金额","退款金额","支付金额","到账金额","交易金额")) continue
            val previous=data.getOrNull(i-1).orEmpty()
            val name=titleOf(price.name).ifBlank {
                if(i-1 !in priced && previous.none(Char::isDigit) && !ignored(previous))
                    titleOf(previous) else ""
            }
            val status=data.getOrNull(i+1).orEmpty().takeIf { i+1 !in priced &&
                (it.startsWith("当前状态") || it in listOf("交易关闭","支付失败","待付款","待收款","已取消","对方已收款","已存入零钱")) }.orEmpty()
            if(ignored(status)) continue
            val context=(if(name!="" && name !in line) name+"\n" else "")+line+"\n"+status
            val incoming=direction(context,price.sign)
            val below=data.getOrNull(i+1).orEmpty().takeIf { i+1 !in priced && timeOf(it)!=null }.orEmpty()
            val stampDate=rowDate ?: dateOf(below,today) ?: currentDate
            val time=timeOf(line) ?: timeOf(below)
            val stamp=if(time==null && stampDate==null) null else
                LocalDateTime.of(stampDate ?: today,time ?: now.toLocalTime()).stamp()
            rows+=PhotoBill(price.value,incoming,name,SmartParser.channel(context) ?: channel,stamp,category(context,incoming))
        }
        if(rows.size<2) return emptyList()
        return rows
    }

    // Never concatenate OCR passes. Preserve repeated payments and require agreement
    // before copying a photographed merchant into the ledger.
    fun compare(first:Suggestion?,second:Suggestion?):Suggestion? {
        if(first==null && second==null) return null
        val scans=listOfNotNull(first,second)
        val primary=scans.firstOrNull {it.oneBill} ?: scans.maxBy {it.amounts.size}
        val other=if(primary===first) second else first
        val a=primary.reviewRows()
        val b=other?.reviewRows().orEmpty()
        val byAmount=b.groupBy {it.amount}
        val counts=a.groupingBy {it.amount}.eachCount()
        val checked=a.mapIndexed { index,line->
            val peer=if(b.getOrNull(index)?.amount==line.amount && a.size==b.size) b[index]
                else byAmount[line.amount]?.singleOrNull()?.takeIf {counts[line.amount]==1}
            val conflict=peer!=null && peer.income!=null && line.income!=null && line.income!=peer.income
            val income=if(conflict) null else line.income ?: peer?.income
            val name=line.title.takeIf {it.isNotBlank() && it.normal()==peer?.title?.normal()}.orEmpty()
            line.copy(title=name,income=income,checkAmount=peer==null,category=when {
                income==null -> null
                line.category==peer?.category -> line.category
                else -> category(name,income)
            })
        }
        return primary.copy(rows=checked,income=checked.singleOrNull()?.income,
            category=checked.singleOrNull()?.category,checkAmount=checked.any { it.checkAmount })
    }

    fun parse(lines:List<String>,now:LocalDateTime=LocalDateTime.now()):Suggestion? {
        val data=lines.take(500).map(::normalize).filter { it.isNotBlank() }
        val text=data.joinToString("\n")
        val header=data.take(12).any {listHeader.containsMatchIn(compact(it)) || summary.containsMatchIn(compact(it))}
        val paper=receipt.containsMatchIn(text) || data.any { paperTotal.containsMatchIn(compact(it)) &&
            !summary.containsMatchIn(compact(it)) }
        if(!header && data.any { unsettled.containsMatchIn(compact(it)) } &&
            data.count { number.containsMatchIn(it) }<=1) return null
        val prices=prices(data,paper)
        if(prices.isEmpty()) return null
        if(!paper) {
            val cards=paymentCards(data,prices,now)
            if(cards.isNotEmpty()) return Suggestion(cards.map { it.amount },income=cards.singleOrNull()?.income,
                account=cards.first().account,category=cards.singleOrNull()?.category,rows=cards)
        }
        val detail=data.take(8).any { it=="账单详情" || it=="交易详情" || it=="支付详情" } &&
            data.count { it.contains("详情") }==1
        val settled=prices.any {it.label in listOf("实付","实付金额","实际支付","实付款","支付金额","退款金额","收款金额","到账金额")}
        val actual=prices.filter {it.label in listOf("实付","实付金额","实际支付","实付款","实际付款","折后","实付合计")}
        val proof=data.count { cardAction.containsMatchIn(compact(it)) }==1 &&
            prices.count {it.sign!=null}<=1 && prices.count {it.row>0 && timeOf(data[it.row-1])!=null}<=1 &&
            prices.any { it.sign!=null || it.weight>=2 } &&
            (prices.any {it.label!=null || it.weight==1} || data.any { cardAction.matches(compact(it)) })
        val single=paper || detail || !header && (proof || actual.size==1 ||
            settled && prices.any {it.label in listOf("订单金额","商品金额","交易金额")})
        if(!single && prices.size>1) {
            val rows=transactions(data,prices,header,now)
            if(rows.isNotEmpty()) return Suggestion(rows.map { it.amount },rows=rows)
        }
        val candidates=if(single && actual.size==1) actual else prices
        val best=candidates.maxOf {it.weight}
        val winners=candidates.filter {it.weight==best}
        val choices=winners.map { it.value }.distinct()
        if(!single && winners.size>1) {
            val rows=winners.map { p->
                val incoming=direction(data[p.row],p.sign)
                PhotoBill(p.value,incoming,titleOf(p.name),SmartParser.channel(text),null,category(data[p.row],incoming))
            }
            return Suggestion(rows.map { it.amount },rows=rows)
        }
        val signs=winners.mapNotNull {it.sign}.distinct()
        val income=if(signs.size>1) null else direction(text,signs.singleOrNull(),paper)
        return Suggestion(choices,category(text,income),SmartParser.channel(text),income,oneBill=single)
    }
}
