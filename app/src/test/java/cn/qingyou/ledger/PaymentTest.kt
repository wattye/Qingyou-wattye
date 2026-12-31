package cn.qingyou.ledger

import org.junit.Test
import org.junit.Assert.*

class PaymentTest {
    private fun wx(s: String) = PaymentParser.parse(WECHAT,"微信支付",s)
    private fun ali(s: String) = PaymentParser.parse(ALIPAY,"支付宝",s)

    @Test fun wechatPayment() {
        assertEquals(Receipt(1680,false,"瑞幸咖啡","微信"),wx("向瑞幸咖啡付款 16.80元，支付成功"))
        assertEquals("餐饮",categoryFor("瑞幸咖啡",false))
        assertEquals("交通",categoryFor("地铁乘车",false))
    }
    @Test fun alipay() {
        assertEquals(Receipt(129900,false,"云朵超市","支付宝"),ali("支付成功，商户：云朵超市，金额￥1,299.00"))
    }
    @Test fun receiptAndTitleOnly() {
        assertEquals(3000L,PaymentParser.parse(ALIPAY,"支付宝到账30.00元","")?.cents)
        assertEquals(598L,wx("微信支付凭证\n收款方：地铁乘车\n￥5.98")?.cents)
        assertEquals(700L,wx("微信支付凭证\n收款成功 7.00元")?.cents)
        assertNull(ali("付款成功后，可领取7元福利"))
    }
    @Test fun realPaid() {
        assertEquals(820L,wx("支付成功，订单金额 10.20元，立减 2元，实付 8.20元")?.cents)
        assertEquals(360L,ali("付款成功3.60元，余额为826.75元")?.cents)
    }
    @Test fun bank() {
        assertEquals(900L,PaymentParser.parse("com.icbc","工行信使","您尾号1234卡消费人民币9.00元，余额1234.00元")?.cents)
    }
    @Test fun income() {
        assertTrue(ali("支付宝到账 600元")?.income == true)
        assertTrue(wx("收款成功，顾客向您付款 17.80元")?.income == true)
        assertTrue(wx("微信收款 39元")?.income == true)
    }
    @Test fun refund() {
        assertEquals(Receipt(3300,true,"","支付宝",true),ali("退款已到账，退款金额33.00元"))
        assertNull(ali("已申请退款 33.00元"))
    }
    @Test fun rejectFailures() {
        listOf("支付失败","待支付","转账处理中","未付款","支付成功后可领取","支付成功 预计返还","支付成功 验证码","已取消","请付款","支付中","未支付成功").forEach {
            assertNull(it,wx("$it 4元"))
        }
    }
    @Test fun rejectAmbiguity() {
        assertNull(wx("支付成功 19.00元，另一笔 12.00元"))
        assertNull(ali("支付成功，金额为***"))
        assertNull(ali("支付成功，积分奖励10元"))
        assertNull(ali("支付成功，余额300元"))
        assertNull(wx("支付成功，交易金额1.123元"))
    }
    @Test fun rejectOtherSources() {
        assertNull(PaymentParser.parse("another.app","微信支付","支付成功 20元"))
        assertNull(PaymentParser.parse(WECHAT,"小张","支付成功 20元"))
        assertNull(PaymentParser.parse(WECHAT,"微信","支付成功 20元"))
    }
    @Test fun screen() {
        assertEquals(Receipt(1600,false,"地铁乘车","微信"), PaymentParser.parse(WECHAT,"支付成功","地铁乘车\n¥\n16.00\n完成",true))
        assertNull(PaymentParser.parse(ALIPAY,"交易详情","支付成功 20元",true))
        assertNull(PaymentParser.parse(WECHAT,"支付成功","订单号 12345678",true))
    }
    @Test fun score() {
        assertEquals(1L,cents("0.01"))
        assertEquals(123456789L,cents("1234567.89"))
        listOf("0","-5","-0.10","10.000",".","1e5","1000000000").forEach {assertNull(cents(it))}
        val list=listOf(Bill(amount=1201),Bill(amount=360,income=true),Bill(amount=100,pending=true))
        assertEquals(1201L,list.total(false))
        assertEquals(360L,list.total(true))
    }
}
