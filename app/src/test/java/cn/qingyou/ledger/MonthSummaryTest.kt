package cn.qingyou.ledger

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class MonthSummaryTest {
    private val month = YearMonth.of(2027, 1)
    private fun start(m: YearMonth) = m.atDay(1).atStartOfDay().stamp()
    private val jan = start(month)
    private val feb = start(month.plusMonths(1))

    @Test fun monthTotalsExcludeOpeningBalancesAndOtherMonths() {
        val opening = mapOf(key(DEFAULT_BOOK, "现金") to 10000L, key(DEFAULT_BOOK, "信用卡") to -3000L)
        val first = Bill(time=jan, amount=2000, income=true)
        val last = Bill(time=feb-1, amount=1234)
        val ledger = Ledger(openings=opening, bills=listOf(
            Bill(time=feb, amount=9000), last, first, Bill(time=jan-1, amount=555),
            Bill(time=start(month.minusMonths(5)), amount=1000, income=true)
        ))
        val bills = AccountView("微信", month).records(ledger, DEFAULT_BOOK)
        assertEquals(listOf(last, first), bills)
        assertEquals(2000L, bills.total(true))
        assertEquals(1234L, bills.total(false))
        assertEquals(766L, bills.total(true) - bills.total(false))
        assertEquals(555L, AccountView("微信", month.minusMonths(1)).records(ledger, DEFAULT_BOOK).total(false))
        assertEquals(9000L, AccountView("微信", month.plusMonths(1)).records(ledger, DEFAULT_BOOK).total(false))
    }

    @Test fun excludesPendingEntriesAndOtherBooksIncludingTheirOpenings() {
        val ledger = Ledger(openings=mapOf(key("旅行","现金") to 9900L), bills=listOf(
            Bill(book="旅行", time=jan-1, amount=100),
            Bill(book="旅行", time=jan, amount=150),
            Bill(pending=true, time=jan-1, amount=300, income=true),
            Bill(pending=true, time=jan, amount=200)
        ))
        val view = AccountView("微信", month)
        assertTrue(view.records(ledger, DEFAULT_BOOK).isEmpty())
        assertEquals(150L, view.records(ledger, "旅行").total(false))
        assertEquals(9650L, ledger.balances("旅行").values.sum())
    }

    @Test fun emptyMonthHasZeroTotalsEvenWhenAccountHasDebt() {
        val old = Bill(time=start(month.minusMonths(3)), amount=805)
        val ledger = Ledger(bills=listOf(old))
        val bills = AccountView("微信", month).records(ledger, DEFAULT_BOOK)
        assertEquals(0L, bills.total(true))
        assertEquals(0L, bills.total(false))
        assertEquals(-805L, ledger.balances(DEFAULT_BOOK).getValue("微信"))
    }
}
