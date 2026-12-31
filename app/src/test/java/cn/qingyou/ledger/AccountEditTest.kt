package cn.qingyou.ledger

import org.junit.Assert.*
import org.junit.Test

class AccountEditTest {
    private val book=DEFAULT_BOOK
    private val kind=ItemKind.ACCOUNT
    @Test fun balancesAcceptZeroAndDebtAndRejectInvalidPrecision() {
        assertEquals(0L,balanceCents("0.00"))
        assertEquals(-12345L,balanceCents("-123.45"))
        assertEquals(42395L,balanceCents("423.95"))
        for(s in listOf("","-","--1","1.005","1000000000","NaN")) assertNull(balanceCents(s))
    }

    @Test fun renamedAndDeletedChannelsUpdateVoiceAndPickerByBook() {
        val ledger=Ledger(items=listOf(CustomItem(book,kind,"零钱","微信"),
            CustomItem(book,kind,"支付宝","支付宝",true),CustomItem(book,kind,"饭卡")))
        val list=ledger.accounts(book)
        assertEquals("零钱",list.first)
        assertEquals("微信",list.icon("零钱"))
        assertEquals(listOf("零钱","银行卡","现金","信用卡","其他","饭卡"),list.options)
        assertEquals("零钱",SmartParser.voice("微信打车花了三十元")?.withCategories(ledger,book)?.account)
        assertEquals("",SmartParser.voice("支付宝打车花了三十元")?.withCategories(ledger,book)?.account)
        assertEquals(accounts,ledger.accounts("另一本").options)
    }

    @Test fun removingLastAccountKeepsPostedTotalsAndRequiresSelection() {
        val ledger=Ledger(items=accounts.map { CustomItem(book,kind,it,it,true) },
            bills=listOf(Bill(amount=2350),Bill(amount=500,pending=true)),
            openings=mapOf(key(book,"微信") to 6700))
        assertTrue(ledger.accounts(book).options.isEmpty())
        assertEquals("",ledger.accounts(book).first)
        assertTrue(ledger.balances(book).isEmpty())
        assertEquals(2350L,ledger.bills.total(false))
    }
}
