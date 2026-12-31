package cn.qingyou.ledger

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class PhotoTest {
    private val now=LocalDateTime.of(2026,12,30,9,20)
    private fun parse(vararg rows:String)=PhotoParser.parse(rows.toList(),now)
    @Test fun positiveAndNegativeSigns() {
        for(s in listOf("+88.00","＋￥88.00","¥ + 88.00","+ 88","＋ 88 元","+\n88.00")) {
            val r=PhotoParser.parse(s.lines(),now)!!
            assertEquals(s,listOf(8800L),r.amounts)
            assertEquals(s,true,r.income)
        }
        for(s in listOf("-88.00","− 88.00","－￥88.00","¥-88.00","– 88.00","—88.00"))
            assertEquals(s,false,parse(s)?.income)
    }
    @Test fun whosePayment() {
        for(s in listOf("转账收款","收到转账","已存入零钱","转账收入","向你付款","二维码收款","收款到账","已收款","收款成功","零钱已到账","转账给你","工资到账","转账-来自好友","支付宝到账","收款方式 零钱"))
            assertEquals(s,true,parse("微信支付",s,"¥12.80")?.income)
        for(s in listOf("对方已收款","转账给好友","对方已接收","转出","向商家付款","已付款","支付成功","付款成功","扫码付款"))
            assertEquals(s,false,parse("微信支付",s,"¥12.80")?.income)
        assertEquals(false,parse("转账给好友","-66.00","对方已收款")?.income)
        assertEquals(true,parse("支付宝","交易成功","+34.50","付款方 好友")?.income)
        assertEquals(false,parse("微信支付","-88.00","收款方 青禾店")?.income)
    }
    @Test fun unknownDoesNotDefaultToSpending() {
        for(s in listOf("交易成功","转账","转账成功","收款人 小李","收款方 奶茶店","微信支付","收付款","支付宝"))
            assertNull(s,parse(s,"¥36.00")!!.income)
        assertNull(parse("付款成功","+88.00")!!.income)
        assertNull(parse("收款成功","-88.00")!!.income)
        assertNull(parse("待收款 28.00"))
        assertNull(parse("交易时间 2026-12-30 12:31","优惠 -5.00","余额 98.00"))
    }
    @Test fun refundAndOriginal() {
        val r=parse("支付宝","退款成功","+21.40","原支付金额 68.00元","退款去向 余额")!!
        assertTrue(r.rows.isEmpty())
        assertEquals(listOf(2140L),r.amounts)
        assertEquals(true,r.income)
        assertEquals("退款",r.category)
    }
    @Test fun discountIsNotTransaction() {
        val r=parse("付款成功","-16.80","商品金额 21.80元","优惠金额 -5.00","余额 140.00")!!
        assertEquals(listOf(1680L),r.amounts)
        assertEquals(false,r.income)
        assertEquals(true,parse("到账金额 +49.00","手续费 -1.00")?.income)
        assertEquals(listOf(1800L),parse("购物小票","合计 23.00","优惠 5.00","微信支付 18.00")?.amounts)
        assertEquals(listOf(3200L),parse("商品合计 35.00","优惠金额 3.00","应付金额 32.00")?.amounts)
    }
    @Test fun mixedListKeepsRepeatedAmounts() {
        val r=parse("微信支付","全部账单","12月29日","本月收入 800.00 支出 200.00","奶茶店 -12.00","12月29日 10:30","好友转账 +88.00",
            "12月29日 09:30","地铁 -12.00","12月29日 08:50","退款 +2.50","交易关闭 -20.00","余额 1288.00")!!
        assertEquals(listOf(1200L,8800L,1200L,250L),r.amounts)
        assertEquals(listOf(false,true,false,true),r.rows.map{it.income})
        assertEquals(listOf("餐饮","收款","交通","退款"),r.rows.map{it.category})
        assertEquals(listOf("奶茶店","好友转账","地铁","退款"),r.rows.map{it.title})
        assertEquals(now.minusDays(1).withHour(10).withMinute(30).stamp(),r.rows.first().time)
        assertTrue(r.rows.all {it.account=="微信"})
    }
    @Test fun separateRowsAndUnknownDirection() {
        val r=parse("支付宝账单","今天","买菜 -18.90","转账 28.00","收款 +55.00")!!
        assertEquals(listOf(false,null,true),r.rows.map { it.income })
        val other=parse("微信支付","咖啡店","-12.00","好友转账","+12.00")!!
        assertEquals(listOf("咖啡店","好友转账"),other.rows.map {it.title})
        assertEquals(listOf(false,true),other.rows.map {it.income})
    }
    @Test fun signedReceiptAndSingleDetailStayTogether() {
        val paper=parse("青禾超市","购物小票","面包 12.00","果汁 8.00","合计 20.00","折扣 -1.00","实付 19.00","实收 30.00","找零 11.00")!!
        assertTrue(paper.rows.isEmpty())
        assertEquals(listOf(1900L),paper.amounts)
        assertEquals(false,paper.income)
        val r=parse("账单详情","-16.80","支付成功","支付金额 16.80","交易时间 2026-12-29 11:20")!!
        assertTrue(r.rows.isEmpty())
        assertEquals(listOf(1680L),r.amounts)
    }
    @Test fun sameAmountTwiceStaysSeparate() {
        val r=parse("地铁 -3.00","地铁 -3.00")!!
        assertEquals(2,r.rows.size)
        assertEquals(listOf(300L,300L),r.amounts)
    }
    @Test fun mixedRowsWithIncompleteStatus() {
        val r=parse("交易明细","小店 -35.00","当前状态 待付款","小吃 -18.00","好友 +32.00","交易关闭 -12.00")!!
        assertEquals(listOf(1800L,3200L),r.amounts)
        assertEquals(listOf(false,true),r.rows.map {it.income})
        assertNull(parse("等待收款","￥5.00"))
        assertNull(parse("商店","-15.00","当前状态 待付款"))
        assertEquals(false,parse("转账","收款方已收款","¥8.00")?.income)
    }
    @Test fun unlabelledRowBetweenSignedPaymentsIsReviewed() {
        val r=parse("小店 -18.00","好友转账 19.90","地铁 -3.00")!!
        assertEquals(listOf(false,null,false),r.rows.map {it.income})
    }
    @Test fun missingCurrencyAndNoisyAvatar() {
        val result=parse("07:39 00","微信支付","查看账单详情","昨天18:10","小满超市","|使用零钱支付","*10.00",
            "交易详情〉","留言 可给对方留高复购、咨询〉","BF 18:33","A四季零食店","使用零钱支付","¥4.20","账单详惰>","我的账单 支付服务 优惠")!!
        assertEquals(listOf(1000L,420L),result.amounts)
        assertEquals(listOf("小满超市","四季零食店"),result.rows.map {it.title})
        assertEquals(listOf("18:10","18:33"),result.rows.map {it.time!!.local().fmt("HH:mm")})
        assertTrue(result.rows.all { it.income==false && it.account=="微信" && it.time!!.local().toLocalDate()==now.minusDays(1).toLocalDate() })
        assertEquals(1420,result.rows.sumOf { it.amount })
    }
    @Test fun sameValueCardsAreNotCollapsedOrConfusedWithRefund() {
        val result=parse("微信支付","昨天 12:35","商店甲","使用零钱支付","¥12.00","交易详情","昨天 15:30","小店乙",
            "使用银行卡支付","12.00","账单详情","昨天 18:30","小店丙","退款成功","+12.00","账单详情")!!
        assertEquals(listOf(1200L,1200L,1200L),result.amounts)
        assertEquals(listOf(false,false,true),result.rows.map {it.income})
        assertEquals("退款",result.rows.last().category)
    }
    @Test fun cleanCurrencyAndNoisyMerchant() {
        val parsed=parse("全部账单","Y -4.00",")转账 -12.90","政务缴费 Y -800.00","微信红包Y -50.00","�杂|字 -52.00","ABC超市 -10.50")!!
        assertEquals(listOf("","转账","政务缴费","微信红包","","ABC超市"),parsed.rows.map {it.title})
        val first=parse("可乐店 -14.00","牛奶店 -3.00","咖啡店 -15.00")
        val second=parse("可乐店 -14.00","牛奶占 -3.00","咖啡店 -1500.00")
        val verified=PhotoParser.compare(first,second)!!
        assertEquals(listOf("可乐店","",""),verified.rows.map { it.title })
        assertEquals(listOf(false,false,true),verified.rows.map {it.checkAmount})
    }
    @Test fun receiptProductsCannotOutrankPayable() {
        for(t in listOf("合计","合计金额","总金额","总计","实付合计","应付合计","实付金额")) {
            val result=parse("购物小票","商品 A -10.00","商品 B -18.00","优惠 -3.00",t+" ¥25.00","实收 50.00","找零 25.00")!!
            assertTrue(t,result.oneBill)
            assertEquals(t,listOf(2500L),result.amounts)
            assertEquals(false,result.income)
        }
        val result=parse("青禾超市","果汁 11.50","糖果 20.00","原价 31.50","优惠 3.50","实付 28.00")!!
        assertEquals(listOf(2800L),result.amounts)
    }
    @Test fun unknownAmountsAreListedIndividually() {
        val result=parse("¥10.00","4.20","Y3.50","¥10.00")!!
        assertEquals(listOf(1000L,420L,350L,1000L),result.rows.map {it.amount})
        assertTrue(result.rows.all {it.income==null})
    }
    @Test fun splitCardMethodsAndNoisyBalances() {
        val v=parse("微信支付","昨天 18:10","小满超市","使用零线支付","*10.00","交易详情",
            "昨天 18:33","四季零食店","使用零线付","¥4.20","账单详情")!!
        assertEquals(listOf(false,false),v.rows.map {it.income})
        assertEquals(listOf("小满超市","四季零食店"),v.rows.map {it.title})
        assertEquals(listOf(2630L),parse("支付宝","付款成功","¥26.30","余颧 185.60")!!.amounts)
        assertEquals(listOf(2140L),parse("支付宝","退款成功","+21.40","原支忖金颉 68.00元")!!.amounts)
    }
}
