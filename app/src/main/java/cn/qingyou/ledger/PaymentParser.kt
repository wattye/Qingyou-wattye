package cn.qingyou.ledger

const val WECHAT = "com.tencent.mm"
const val ALIPAY = "com.eg.android.AlipayGphone"
val banks = setOf("com.icbc", "com.chinamworld.main", "com.chinamworld.bocmbci", "com.android.bankabc",
    "cmb.pb", "com.bankcomm.Bankcomm", "com.pingan.paces.ccms", "com.cib.cibmb", "com.cmbchina.ccd.pluto.cmbActivity")
data class Receipt(val cents: Long, val income: Boolean, val merchant: String, val account: String, val refund: Boolean = false)

object PaymentParser {
    private val number = """(?:[1-9]\d{0,2}(?:,\d{3})+|\d{1,9})(?:\.\d{1,2})?"""
    private val amount = Regex("""(?:(?:¥|￥|人民币|CNY|RMB)\s*($number)(?![\d.,])|(?<![\d.,])($number)\s*元)""")
    private val expense = Regex("支付成功|付款成功|支付完成|付款完成|消费成功|扣款成功|转账成功|成功支付|成功付款|已支付|已付款|已向(?!您|你).{1,36}付[款了]|向(?!您|你).{1,36}(?:付款|支付)|成功扣款|实际付款|支出金额|付款金额|支付金额|交易类型[：:]?消费")
    private val incoming = Regex("收款到账|收款成功|收款金额|收钱到账|转账到账|收到转账|已收款|收款码到账|二维码收款|微信收款(?!助手|商业版)|支付宝到账|收款通知.{0,5}到账|到账金额|向你付款|向您付款|成功收款")
    private val refund = Regex("退款成功|退款到账|已退款|退款已到账")
    private val reject = Regex("(?:支付|付款|消费|收款)成功后|已过期|未完成|等待支付|未到账|等待收款|可领取|有机会获得|最高可得|满减活动|如果支付|待扣款|失败|未成功|已取消|已关闭|已撤销|待支付|待付款|待收款|待确认|待入账|待领取|待转账|未支付|未付款|尚未|将于|将向|即将|请求付款|请支付|请付款|正在支付|支付中|处理中|退款中|预计|验证码|免密支付开通|付款中|未扣款|未成功|拒付|撤销|优惠券到账|积分到账|红包待|额度调整|还款提醒|风险提示|预授权|测试通知|模拟支付")
    private val codeTag = Regex("付款码|支付码|条码支付|被扫支付|被扫付款")
    private val codePaid = Regex("(?:(?:支付|付款|扣款|消费|交易)(?:成功|完成)|成功(?:付款|支付|扣款)|已(?:支付|付款|扣款|消费|支出)|(?:你|您)(?:已)?(?:使用|通过)?(?:微信|支付宝)?(?:付款码|支付码)?(?:支付|付款|消费)了|(?:你|您)?(?:使用|通过)付款码(?:向.{1,36})?(?:支付|付款)了|已(?:使用|通过)(?:微信|支付宝)?付款码向.{1,36}(?:支付|付款))")
    private val unsafeCode = Regex("成功即可|仅需|交易关闭|支付关闭|交易取消|已过期|付款码收款|请.{0,6}(?:出示|展示|刷新|开启)|刷新.{0,5}码|条形码数字|免密额度|勿.{0,5}(?:泄|截)|待扫码|等待.{0,5}扫|未支付|未扣款|未付款|限额|上笔|上一笔|上次|记录|详情页|账单详情|交易详情|成功后|成功可|活动|优惠券|收款成功|收款到账|收款金额|向您付款|向你付款|已收到|商家收款|退款|退回|将扣款|正在|即将|密码|收钱码")
    val resultTitle = Regex("""^(?:(?:微信|支付宝)?(?:付款码|支付码|条码|被扫|扫码)?(?:支付成功|付款成功|支付完成|付款完成|扣款成功|消费成功|交易成功)|转账成功|收款成功)$""")
    private val merchantLabel = Regex("""(?:收款方全称|收款单位|收款方|商户名称|商家名称|消费商户|交易商户|商户全称|商户|商家|付款方(?!式)|付款人|对方账户|收款人|商品说明)\s*[：:]?\s*([^\n，,。|；;￥¥]{1,62})""")
    private val towards = Regex("""(?:向|在|给|支付给)\s*([^\n，,。￥¥]{1,40}?)(?=支付|付款|付了|消费|转账|[￥¥]|\d+\.\d+元)""")
    private val trailing = Regex("""\s*(?:付款方式|支付方式|订单号|商户单号|交易时间|支付时间|交易单号|交易金额|付款金额|支付金额|收款金额|实付|点击|查看|详情|余额|备注|[0-9,.]+\s*元).*""")
    private val nonTotal = Regex("""(?:余额|可用|优惠|减免|已省|立减|原价|折扣|手续费|积分|累计|红包抵扣|节省|奖励|优惠券|额度)[^\d￥¥]{0,10}$""")
    private val actual = Regex("""(?:实际支付|实付金额|实付|本次扣款|实际付款|实际到账)\s*[:：]?\s*$""")

    fun parse(pkg: String, title: String, body: String, screen: Boolean = false): Receipt? {
        if (pkg != WECHAT && pkg != ALIPAY && pkg !in banks) return null
        val name = title.trim()
        if(name.length>120 || body.length>2400) return null
        val raw = (name + "\n" + body).replace('\u00a0',' ').replace('\u3000',' ')
        if (reject.containsMatchIn(raw)) return null
        val code = codeTag.containsMatchIn(raw)
        if(code && Regex("好友|对方已|收款方已|领取|发红包|余额不足|需确认").containsMatchIn(raw)) return null
        if (code && (pkg !in setOf(WECHAT,ALIPAY) || unsafeCode.containsMatchIn(raw) ||
                !(codePaid.containsMatchIn(raw) || (raw.contains("微信支付凭证") && Regex("实付|支付金额|付款金额").containsMatchIn(raw))))) return null
        if (screen) {
            // Only accept payment result headings, never amounts in chats or account lists.
            if (pkg in banks || !resultTitle.matches(name)) return null
        } else {
            if (pkg == WECHAT && !(name=="服务通知" && body.trimStart().startsWith("微信支付凭证") && code) && !name.matches(Regex("""^(微信支付|微信收款助手|微信支付凭证|微信支付商家助手|微信收款商业版|收款到账通知|微信支付服务|微信支付通知|微信支付扣费凭证|微信支付助手|微信付款码支付成功|付款码支付成功)(?:[（(]\d+条[）)])?$"""))) return null
            if (pkg == ALIPAY && !name.matches(Regex("""^(支付宝|支付宝通知|支付助手|支付宝支付|支付宝支付凭证|支付成功|付款成功|支付通知|收款通知|收钱到账通知|收款到账通知|收款成功|交易提醒|交易通知|支付宝到账|支付宝收款|支付宝支付成功|支付宝付款成功|支付宝付款码支付成功|付款码支付成功|付款码付款成功|付款码支付|付款完成|支付宝收款助手|账单通知|退款成功)(?:\s*[￥¥]?\d+(?:\.\d{1,2})?元?)?$"""))) return null
        }
        val isRefund = refund.containsMatchIn(raw)
        val plus = incoming.containsMatchIn(raw) || (pkg in banks && Regex("转入|收入人民币|入账人民币|存入人民币").containsMatchIn(raw))
        val minus = code || expense.containsMatchIn(raw) || Regex("(?:您|你)(?:已)?(?:支付|付款)了").containsMatchIn(raw) || (!plus && raw.contains("微信支付凭证")) || (screen && name == "交易成功" && raw.contains("付款方式")) ||
            (pkg in banks && Regex("消费(?:人民币|支出|￥|¥|\\d)|支出(?:人民币|￥|¥|\\d)|扣款人民币|快捷支付人民币").containsMatchIn(raw))
        if (!isRefund && plus == minus) return null
        if (!isRefund && raw.contains("退款") && !screen) return null
        // Different wallets render the currency symbol, integer and fraction in separate nodes.
        val prices = if (screen) raw.replace(Regex("""([¥￥])\s*\n\s*(?=\d)"""),"$1").replace(Regex("""(?<=\d)\s*\.\s*(?=\d{1,2}(?:\s|元|$))"""),".")
            .replace(Regex("""(?m)^([-−]?\d{1,7}\.\d{2})$""")) { "¥"+it.value.trimStart('-','−') }
            else raw
        val candidates = amount.findAll(prices).mapNotNull { m ->
            val before = prices.substring(maxOf(0, m.range.first - 18), m.range.first)
            if (nonTotal.containsMatchIn(before) && !actual.containsMatchIn(before)) return@mapNotNull null
            val n = cents(m.groupValues.drop(1).first { it.isNotEmpty() }.replace(",","")) ?: return@mapNotNull null
            n to actual.containsMatchIn(before)
        }.toList()
        val selected = candidates.filter { it.second }.ifEmpty { candidates }.map { it.first }.distinct().singleOrNull() ?: return null
        val labeled = merchantLabel.findAll(body).firstOrNull {
            !minus || !(it.value.startsWith("付款方") || it.value.startsWith("付款人"))
        }?.groupValues?.get(1)
        val found = towards.find(body)?.groupValues?.get(1) ?: labeled ?: if (screen) {
            body.lines().take(5).map { it.trim() }.firstOrNull { it.length in 2..28 &&
                it.any { c -> c.isLetter() } && it.none { c -> c in "¥￥：:元" } && !Regex("成功|完成|扣款|支付|付款|查看|订单|返回|优惠|方式|详情|账户|服务|商家|交易|\\d{4,}").containsMatchIn(it) }
        } else null
        val merchant = found.orEmpty().replace(trailing,"").trim(' ','：',':','。','【','】','“','”').take(48)
            .takeUnless { it in listOf("您","你","本人","商家","付款码","支付码","付款","支付","付款成功","支付成功") || Regex("\\d{7,}").containsMatchIn(it) }.orEmpty()
        val account = when (pkg) { WECHAT -> "微信"; ALIPAY -> "支付宝"; else -> "银行卡" }
        return Receipt(selected, plus || isRefund, merchant, account, isRefund)
    }
}
