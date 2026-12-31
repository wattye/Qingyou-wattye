package cn.qingyou.ledger

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.YearMonth

class ClassicTest {
    @Test fun navigateBetweenMonths() {
        val today=LocalDate.of(2026,12,30)
        val last=LocalDate.of(2024,1,31)
        assertEquals(LocalDate.of(2024,2,29),last.inMonth(YearMonth.of(2024,2),today))
        assertEquals(LocalDate.of(2025,2,28),last.inMonth(YearMonth.of(2025,2),today))
        assertEquals(today,last.inMonth(YearMonth.from(today),today))
    }
    @Test fun wxBarcode() {
        val r=PaymentParser.parse(WECHAT,"微信支付","付款码支付成功，商户：青禾超市，实付￥18.56，优惠2.50元")!!
        assertEquals(1856L,r.cents)
        assertFalse(r.income)
        assertEquals("青禾超市",r.merchant)
        assertEquals(1320L,PaymentParser.parse(WECHAT,"微信支付凭证","付款方式：付款码\n实付 13.20元")?.cents)
    }
    @Test fun merchantAndChannel() {
        assertEquals("购物",SmartParser.photo(listOf("社区超市","面包 8.00","合计 8.00"))?.category)
        assertEquals(1800L,PaymentParser.parse(WECHAT,"服务通知","微信支付凭证 付款码支付，支付金额￥18.00")?.cents)
        assertEquals(222L,PaymentParser.parse(ALIPAY,"支付宝","已使用付款码向青禾超市支付 2.22元")?.cents)
    }
    @Test fun aliCode() {
        assertEquals(1525L,PaymentParser.parse(ALIPAY,"支付宝","您使用付款码支付了15.25元，余额120元")?.cents)
        assertEquals(3000L,PaymentParser.parse(ALIPAY,"付款码支付成功","订单金额 36元，实付30元，已优惠6元")?.cents)
    }
    @Test fun codePage() {
        for(pkg in listOf(WECHAT,ALIPAY)) {
            assertEquals(1005L,PaymentParser.parse(pkg,"付款码支付成功","￥\n10\n.05\n完成",true)?.cents)
            assertEquals(2366L,PaymentParser.parse(pkg,"付款成功","23.66\n付款方式\n付款码",true)?.cents)
            assertNull(PaymentParser.parse(pkg,"付款码","￥99.99\n上次支付成功",true))
        }
    }
    @Test fun merchantAfterMethod() {
        val p=PaymentParser.parse(ALIPAY,"付款成功","付款方式\n付款码\n商户：模拟咖啡店\n￥\n8\n.82\n完成",true)
        assertEquals("模拟咖啡店",p?.merchant)
        assertEquals("",PaymentParser.parse(WECHAT,"付款成功","付款方式\n付款码\n￥10.00",true)?.merchant)
    }
    @Test fun noFalseCharge() {
        for(s in listOf("出示付款码 23元","付款码支付 23元","请使用付款码支付 23元","付款码扣款中 20元","付款码付款未成功 20元",
            "付款码待支付 支出金额 99元","付款码支付成功后可获 1元","付款码支付成功，已退款 12元","请出示付款码 上笔支付成功 12元",
            "付款码支付成功 18元 29元","付款码支付失败 1元","付款码支付成功，优惠 2元","付款码支付成功，余额300元","付款码收款成功 8元")) {
            assertNull(s,PaymentParser.parse(ALIPAY,"支付宝",s))
            assertNull(s,PaymentParser.parse(WECHAT,"微信支付",s))
        }
        assertNull(PaymentParser.parse(WECHAT,"朋友","付款码支付成功 18元"))
    }
    @Test fun voiceLunch() {
        val now=LocalDateTime.of(2026,1,1,10,10)
        for(text in listOf("今天午饭花了15","今天 午饭 花 了 十 五","今天午饭花了十五块钱。")) {
            val e=SmartParser.voice(text,now)!!
            assertEquals(listOf(1500L),e.amounts)
            assertEquals("餐饮",e.category)
            assertEquals(false,e.income)
            assertEquals(now.stamp(),e.time)
            assertEquals("午饭",e.note)
        }
    }
    @Test fun voiceUnits() {
        val now=LocalDateTime.of(2026,1,1,10,10)
        val s=SmartParser.voice("昨天支付宝打车二十块五",now)!!
        assertEquals("交通",s.category)
        assertEquals("支付宝",s.account)
        assertEquals(now.minusDays(1).stamp(),s.time)
        assertEquals(2050L,s.amounts.single())
        assertEquals(315L,SmartParser.voice("买水三元一角五分")?.amounts?.single())
        assertEquals(2800L,SmartParser.voice("昨天晚饭二十八元")?.amounts?.single())
        assertEquals(20005L,SmartParser.voice("买鞋两百点零五")?.amounts?.single())
        assertEquals(true,SmartParser.voice("收到工资五千元")?.income)
        assertEquals(1250L,SmartParser.voice("午饭12.5元")?.amounts?.single())
    }
    @Test fun voiceUnclear() {
        for(s in listOf("今天午饭","午饭十元打车二十元","今晚零块","两杯奶茶","花了15.999元"))
            assertNull(s,SmartParser.voice(s))
    }
    @Test fun everydayVoiceAmounts() {
        for((text,n) in mapOf("早餐八块半" to 850L, "一杯奶茶十五块钱五毛" to 1550L,
            "矿泉水一块零五" to 105L,"地铁五毛" to 50L,"买菜六角五分" to 65L,
            "购物花了两百五" to 25000L,"房租三千二" to 320000L,"昨天买药一百零五元" to 10500L,
            "早餐八快五" to 850L,"买水三原" to 300L,"超市购物一百二十三块四毛五分" to 12345L,
            "停车费五元五分" to 505L,"今天午饭花了十五." to 1500L)) {
            assertEquals(text,n,SmartParser.voice(text)?.amounts?.single())
        }
    }
    @Test fun amountsAndQuantities() {
        assertEquals(2600L,SmartParser.voice("买了两杯奶茶，一共二十六块钱")?.amounts?.single())
        assertEquals("餐饮",SmartParser.voice("用微信买菜，三十二块六")?.category)
        assertEquals("学习",SmartParser.voice("买书二十")?.category)
        val paid=SmartParser.voice("支付宝收到退款二十块")
        assertEquals(true,paid?.income)
        assertEquals("退款",paid?.category)
        assertEquals("支付宝",paid?.account)
        assertEquals("医疗",SmartParser.voice("挂号三十")?.category)
        for(text in listOf("三分钟后","午饭十五元打车二十元","三盒牛奶","商场买了一件衣服","早餐十五点六元五角"))
            assertNull(text,SmartParser.voice(text))
    }
    @Test fun receipt() {
        assertEquals(listOf(1250L),SmartParser.photo(listOf("青禾超市","奶茶 8.00","合计 17.50","优惠 5.00","实付金额 ￥12.50","余额 232.15"))?.amounts)
        assertEquals(listOf(1499L),SmartParser.photo(listOf("2026-08-17 18:44:11","牛奶 9.99","合计","14.99","实收 20.00","找零 5.01"))?.amounts)
    }
    @Test fun screenshot() {
        assertEquals(listOf(12750L),SmartParser.photo(listOf("微信支付","付款成功","￥ 127.50","优惠 -2.00","余额 302.44"))?.amounts)
        assertEquals(listOf(1866L),SmartParser.photo(listOf("支付宝","交易详情","-18.66","支付时间 2026-03-10 12:15"))?.amounts)
        assertEquals(listOf(128800L),SmartParser.photo(listOf("应付 1,288.00 元"))?.amounts)
    }
    @Test fun multiple() {
        assertEquals(listOf(1800L,2950L),SmartParser.photo(listOf("实付 18.00","实付 29.50"))?.amounts)
        assertNull(SmartParser.photo(listOf("订单编号 238726341","优惠 30.00","交易时间 12:00:15")))
    }
}
