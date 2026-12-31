package cn.qingyou.ledger

import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

val expenses = listOf("餐饮", "购物", "交通", "居家", "娱乐", "医疗", "学习", "通讯", "人情", "旅行", "宠物", "其他")
val incomes = listOf("工资", "奖金", "收款", "理财", "退款", "其他")
val accounts = listOf("微信", "支付宝", "银行卡", "现金", "信用卡", "其他")
enum class ItemKind(val title: String, val defaults: List<String>) {
    EXPENSE("支出分类", expenses), INCOME("收入分类", incomes), ACCOUNT("资产账户", accounts)
}
fun categoryKind(income: Boolean) = if (income) ItemKind.INCOME else ItemKind.EXPENSE
// A renamed built-in keeps its original key for the icon, ordering and automatic recognition.
data class CustomItem(val book: String, val kind: ItemKind, val name: String,
                      val original: String = "", val hidden: Boolean = false, val purged:Boolean = false)

class BookItems(book:String, val kind:ItemKind, items:List<CustomItem>) {
    private val saved=items.filter { it.book==book && it.kind==kind }
    private val overrides=saved.filter { it.original.isNotEmpty() }.associateBy { it.original }
    private val isAccount=kind==ItemKind.ACCOUNT
    val builtIns=kind.defaults.filter { isAccount || it!="其他" }.mapNotNull { key ->
        (overrides[key] ?: CustomItem(book,kind,key,key)).takeUnless { it.hidden }
    }
    val custom=saved.filter { !it.hidden && it.original.isEmpty() }.map { it.name }
    val deleted=saved.filter { it.hidden && !it.purged }
    val options=builtIns.map { it.name } + (if(isAccount) emptyList() else listOf("其他")) + custom
    private val fallback=if(isAccount) "" else "其他"
    val first=builtIns.firstOrNull()?.name ?: custom.firstOrNull() ?: fallback
    fun mappedName(name:String)=overrides[name]?.name ?: name
    fun isPurged(name:String)=overrides[name]?.purged==true
    fun resolve(name:String):String {
        val mapped=mappedName(name)
        return if(saved.any { it.hidden && it.name==mapped }) fallback else mapped
    }
    fun icon(name:String)=builtIns.firstOrNull { it.name==name }?.original ?: name
}
fun balanceCents(input:String):Long? {
    val value=input.trim().removeSuffix(".")
    val digits=value.removePrefix("-")
    val amount=if(digits in listOf("0","0.0","0.00")) 0L else cents(digits) ?: return null
    return if(value.startsWith("-")) -amount else amount
}
fun String.validItemName() = this == trim() && validBook()
// Control characters are forbidden in item names. Archived accounts cannot collide with a new
// account of the same name, and the original label remains available on historic bills.
const val ARCHIVED_ACCOUNT_PREFIX="\u001f"
const val DEFAULT_BOOK = "日常账本"
const val LIMIT = 99_999_999_999L
fun cents(input: String): Long? {
    if (!input.matches(Regex("""\d{1,9}(\.\d{1,2})?"""))) return null
    return BigDecimal(input).movePointRight(2).longValueExact().takeIf { it in 1..LIMIT }
}
fun decimal(n: Long) = BigDecimal.valueOf(n, 2).toPlainString()
fun money(n: Long, hide: Boolean = false) = if (hide) "••••" else String.format(Locale.US, "%,.2f", BigDecimal.valueOf(n,2))
fun LocalDate.inMonth(month:YearMonth,today:LocalDate):LocalDate =
    if(month==YearMonth.from(today)) today else month.atDay(minOf(dayOfMonth,month.lengthOfMonth()))
fun LocalDate.dayLabel()="${monthValue}月${dayOfMonth}日"
fun Long.local(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()
fun LocalDateTime.stamp() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
fun LocalDateTime.fmt(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.CHINA))
data class Bill(
    val id: Long = 0,
    val book: String = DEFAULT_BOOK,
    val amount: Long = 0,
    val income: Boolean = false,
    val category: String = "餐饮",
    val merchant: String = "",
    val note: String = "",
    val account: String = "微信",
    val time: Long = System.currentTimeMillis(),
    val source: String = "手动",
    val pending: Boolean = false
) {
    val signed get() = if (income) amount else -amount
    val accountName get() = account.removePrefix(ARCHIVED_ACCOUNT_PREFIX)
    val accountLabel get() = if(account==accountName) account else "$accountName（已删除）"
    val date get() = time.local().toLocalDate()
    val name get() = merchant.ifBlank { note.ifBlank { category } }
}
fun List<Bill>.total(income: Boolean) = sumOf { if (it.income == income && !it.pending) it.amount else 0L }
fun String.normal() = trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""),"")
fun categoryFor(name: String, income: Boolean): String {
    if (income) return when {
        name.contains("工资") -> "工资"
        name.contains("退款") -> "退款"
        else -> "收款"
    }
    val rules = linkedMapOf(
        "餐饮" to "饭|餐|面馆|面包|食堂|美团|饿了么|咖啡|星巴克|瑞幸|奶茶|茶饮|蜜雪|霸王茶姬|小吃|汉堡|麦当劳|肯德基|火锅|烧烤|便利蜂|甜品|水果|馄饨|包子|烘焙|寿司|粉店|鱼馆|茶百道|喜茶",
        "交通" to "地铁|乘车|公交|滴滴|出行|单车|出租|停车|加油|充电桩|打车|高速|铁路|12306|高德",
        "医疗" to "医院|药房|药店|医疗|诊所|门诊|药业",
        "居家" to "房租|水费|电费|燃气|电网|物业|家具|家居",
        "娱乐" to "电影|影院|游戏|音乐|视频|KTV|哔哩哔哩|网吧|健身",
        "学习" to "书店|教育|课程|培训|学费|读书|文具",
        "通讯" to "话费|中国移动|中国联通|中国电信|宽带",
        "旅行" to "酒店|机票|携程|民宿|航空|景区",
        "宠物" to "宠物|猫粮|狗粮",
        "人情" to "红包|礼金|礼物",
        "购物" to "便利店|超市|淘宝|天猫|京东|拼多多|商场|商店|百货|服饰|商行|购物|小卖部|优衣库|全家|罗森|商贸|盒马"
    )
    return rules.entries.firstOrNull { Regex(it.value, RegexOption.IGNORE_CASE).containsMatchIn(name) }?.key ?: "其他"
}
