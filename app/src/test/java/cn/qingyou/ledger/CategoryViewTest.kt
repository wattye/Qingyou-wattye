package cn.qingyou.ledger

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class CategoryViewTest {
    @Test fun detailMatchesDirectionPeriodBookAndPostedStatus() {
        val month=YearMonth.of(2026,12)
        val bill=Bill(category="餐饮",time=month.atEndOfMonth().atTime(23,59).stamp(),amount=7550)
        val previous=bill.copy(time=month.minusMonths(1).atDay(1).atStartOfDay().stamp())
        val income=bill.copy(income=true,amount=3310)
        val data=Ledger(bills=listOf(bill,previous,income,bill.copy(pending=true),
            bill.copy(category="购物"),bill.copy(book="别的账本"),
            bill.copy(time=month.plusMonths(1).atDay(1).atStartOfDay().stamp())))
        val view=CategoryView(DEFAULT_BOOK,"餐饮",false,month,false)
        assertEquals(listOf(bill),view.records(data))
        assertEquals(listOf(bill,previous),view.copy(yearly=true).records(data))
        assertEquals(listOf(income),view.copy(income=true).records(data))
        assertTrue(view.copy(name="没有").records(data).isEmpty())
    }

    @Test fun renamedCategoriesKeepOrderAndHiddenNamesDontReappear() {
        val items=listOf(CustomItem(DEFAULT_BOOK,ItemKind.EXPENSE,"通勤","交通"),
            CustomItem(DEFAULT_BOOK,ItemKind.EXPENSE,"餐饮","餐饮",true),
            CustomItem(DEFAULT_BOOK,ItemKind.EXPENSE,"咖啡"))
        val data=Ledger(items=items)
        val cats=data.categories(DEFAULT_BOOK,false)
        assertEquals("购物",cats.first)
        assertEquals("通勤",cats.builtIns[1].name)
        assertEquals("交通",cats.icon("通勤"))
        assertEquals(listOf("咖啡"),cats.custom)
        assertTrue(cats.builtIns.none { it.name=="其他" })
        assertEquals("其他",cats.resolve("餐饮"))
        assertEquals("通勤",SmartParser.voice("打车花了三十元")?.withCategories(data,DEFAULT_BOOK)?.category)
        assertEquals("交通",data.categories("另一本",false).resolve("交通"))
        assertEquals("工资",data.categories(DEFAULT_BOOK,true).first)
    }
}
