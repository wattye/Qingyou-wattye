package cn.qingyou.ledger

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.time.YearMonth
import java.util.UUID
import android.database.DatabaseUtils

data class MerchantRule(val book:String, val merchant:String, val income:Boolean, val category:String) {
    val direction get()=if(income) "收入" else "支出"
}

data class Ledger(val books: List<String> = listOf(DEFAULT_BOOK), val bills: List<Bill> = emptyList(),
    val budgets: Map<String,Long> = emptyMap(), val openings: Map<String,Long> = emptyMap(),
    val items: List<CustomItem> = emptyList()) {
    fun categories(book:String, income:Boolean) = BookItems(book,categoryKind(income),items)
    fun accounts(book:String) = BookItems(book,ItemKind.ACCOUNT,items)
    fun options(book:String,kind:ItemKind) = BookItems(book,kind,items).options
    fun balances(book: String): Map<String,Long> {
        val result = options(book,ItemKind.ACCOUNT).associateWith { opening(book,it) }.toMutableMap()
        for (bill in bills) if (bill.book==book && !bill.pending && bill.account in result)
            result[bill.account] = result.getValue(bill.account) + bill.signed
        return result
    }
    fun budget(book: String, month: YearMonth, category: String = "") = budgets[key(book, month.toString(), category)] ?: 0L
    fun opening(book: String, account: String) = openings[key(book,account)] ?: 0L
}
fun key(vararg parts: String) = parts.joinToString("\u001f")
private inline fun <T> Cursor.rows(read: Cursor.() -> T) = use { buildList { while (it.moveToNext()) add(it.read()) } }
private inline fun <T> SQLiteDatabase.atomic(work: SQLiteDatabase.() -> T): T {
    beginTransaction()
    try {
        val value = work()
        setTransactionSuccessful()
        return value
    } finally { endTransaction() }
}
private fun Cursor.bill() = Bill(getLong(0),getString(1),getLong(2),getInt(3)==1,getString(4),getString(5),getString(6),getString(7),getLong(8),getString(9),getInt(10)==1)
private fun Bill.values() = ContentValues().apply {
    put("book",book); put("amount",amount); put("income",income); put("category",category); put("merchant",merchant)
    put("note",note); put("account",account); put("time",time); put("source",source); put("pending",pending)
}
private fun SQLiteDatabase.hasItem(book:String, kind:ItemKind, name:String):Boolean =
    name in kind.defaults || DatabaseUtils.queryNumEntries(this,"custom_items",
        "book=? AND kind=? AND name=?",arrayOf(book,kind.name,name))==1L
private fun SQLiteDatabase.validate(b: Bill) = with(b) {
    val archived=account.startsWith(ARCHIVED_ACCOUNT_PREFIX) && accountName.validItemName()
    require(amount in 1..LIMIT && (archived || hasItem(book,ItemKind.ACCOUNT,account)) && hasItem(book,categoryKind(income),category))
    require(book.validBook() && merchant.length <= 48 && note.length <= 200 && time in 0L..4102444799999L)
    require(source in listOf("手动","通知","支付页"))
}
fun String.validBook() = isNotBlank() && length <= 16 && none { it.isISOControl() }
private const val SELECT = "SELECT id,book,amount,income,category,merchant,note,account,time,source,pending,uid FROM bills"

class LedgerDb private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "qingyou.db", null, 3) {
    val revision = MutableStateFlow(0)
    val prefs = ctx.getSharedPreferences("settings",Context.MODE_PRIVATE)
    var currentBook: String
        get() {
            val selected=prefs.getString("book", DEFAULT_BOOK) ?: DEFAULT_BOOK
            return if (readableDatabase.hasBook(selected)) selected else
                DatabaseUtils.stringForQuery(readableDatabase,"SELECT name FROM books ORDER BY rowid LIMIT 1",null)
        }
        @Synchronized set(value) {
            require(readableDatabase.hasBook(value))
            prefs.edit().putString("book",value).apply()
            changed()
        }
    private fun SQLiteDatabase.hasBook(name:String) =
        DatabaseUtils.queryNumEntries(this,"books","name=?",arrayOf(name)) == 1L
    private fun changed() {
        revision.update { it + 1 }
        SummaryWidget.updateAll(ctx)
    }
    companion object {
        @Volatile private var instance: LedgerDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: LedgerDb(ctx.applicationContext).also { instance = it }
        }
    }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE books(name TEXT PRIMARY KEY)")
        db.execSQL("INSERT INTO books VALUES(?)",arrayOf<Any>(DEFAULT_BOOK))
        db.execSQL("CREATE TABLE bills(id INTEGER PRIMARY KEY AUTOINCREMENT,book TEXT,amount INTEGER,income INTEGER,category TEXT,merchant TEXT,note TEXT,account TEXT,time INTEGER,source TEXT,pending INTEGER,uid TEXT UNIQUE)")
        db.execSQL("CREATE INDEX by_time ON bills(time)")
        db.execSQL("CREATE TABLE limits(book TEXT,month TEXT,category TEXT,num INTEGER,PRIMARY KEY(book,month,category))")
        db.execSQL("CREATE TABLE openings(book TEXT,account TEXT,num INTEGER,PRIMARY KEY(book,account))")
        createItems(db)
        addCategoryFields(db)
        db.execSQL("CREATE TABLE seen(time INTEGER,origin TEXT,token TEXT,amount INTEGER,income INTEGER,account TEXT,merchant TEXT)")
    }
    private fun createItems(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE custom_items(book TEXT,kind TEXT,name TEXT,PRIMARY KEY(book,kind,name))")
        db.execSQL("CREATE TABLE learned(book TEXT,merchant TEXT,income INTEGER,category TEXT,PRIMARY KEY(book,merchant,income))")
    }
    private fun addCategoryFields(db:SQLiteDatabase) {
        db.execSQL("ALTER TABLE custom_items ADD COLUMN original TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE custom_items ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE UNIQUE INDEX category_origin ON custom_items(book,kind,original) WHERE original<>''")
    }
    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
        if(from<2) {
            db.execSQL("ALTER TABLE learned RENAME TO learned_v1")
            createItems(db)
            // Existing rules use built-in categories and serve as a fallback for every book.
            db.execSQL("INSERT INTO learned SELECT '',merchant,income,category FROM learned_v1")
            db.execSQL("DROP TABLE learned_v1")
        }
        if(from<3) addCategoryFields(db)
    }

    private fun SQLiteDatabase.readItems(book:String?=null) = rawQuery(
        "SELECT book,kind,name,original,hidden FROM custom_items"+
            (if(book==null) "" else " WHERE book=?")+" ORDER BY rowid",book?.let { arrayOf(it) }
    ).rows { CustomItem(getString(0),ItemKind.valueOf(getString(1)),getString(2),getString(3),getInt(4)!=0,getInt(4)==2) }

    fun read() = readableDatabase.run {
        val books = rawQuery("SELECT name FROM books ORDER BY rowid", null).rows { getString(0) }
        val bills = rawQuery("$SELECT ORDER BY time DESC,id DESC",null).rows { bill() }
        val limits = rawQuery("SELECT * FROM limits",null).rows { key(getString(0),getString(1),getString(2)) to getLong(3) }.toMap()
        val openings = rawQuery("SELECT * FROM openings",null).rows { key(getString(0),getString(1)) to getLong(2) }.toMap()
        Ledger(books,bills,limits,openings,readItems())
    }
    @Synchronized fun createBook(name: String) {
        require(name.validBook())
        writableDatabase.execSQL("INSERT OR IGNORE INTO books VALUES(?)",arrayOf<Any>(name))
        currentBook = name
    }
    @Synchronized fun renameBook(old:String, name:String) {
        require(name.validBook() && name==name.trim())
        val selected=currentBook
        writableDatabase.atomic {
            require(hasBook(old) && !hasBook(name))
            execSQL("UPDATE books SET name=? WHERE name=?",arrayOf(name,old))
            for(table in listOf("bills","limits","openings","custom_items","learned"))
                execSQL("UPDATE $table SET book=? WHERE book=?",arrayOf(name,old))
        }
        if(selected==old) currentBook=name else changed()
    }
    private fun SQLiteDatabase.addItem(item:CustomItem,keepLocal:Boolean=false) = with(item) {
        require(name.validItemName() && (name !in kind.defaults || name==original))
        require(original.isEmpty() || (original in kind.defaults && (kind==ItemKind.ACCOUNT || original!="其他")))
        require(!purged || (hidden && original==name))
        if(keepLocal) return@with
        execSQL("INSERT OR IGNORE INTO custom_items(book,kind,name,original,hidden) VALUES(?,?,?,?,?)",
            arrayOf<Any>(book,kind.name,name,original,if(purged) 2 else if(hidden) 1 else 0))
    }
    data class BalanceChange(val before:Long,val after:Long)
    class StaleBalance : IllegalStateException()
    class OpeningOutOfRange : IllegalArgumentException()
    @Synchronized fun saveItem(item:CustomItem, oldName:String?=null, balance:BalanceChange?=null) {
        val (book,kind,name)=item
        writableDatabase.atomic {
            require(hasBook(book) && name.validItemName() && !item.hidden && !item.purged && item.original.isEmpty())
            val stored=readItems(book).filter { it.kind==kind }
            // Explicitly creating a purged default starts it with no history or settings.
            if(oldName==null && balance==null && stored.any { it.name==name && it.purged }) {
                check(delete("custom_items","book=? AND kind=? AND name=? AND hidden=2",arrayOf(book,kind.name,name))==1)
                return@atomic
            }
            val previous=stored.firstOrNull { it.name==oldName }
            require(stored.none { it.name!=oldName && it.name.normal()==name.normal() })
            require(name !in kind.defaults || previous?.original==name || name==oldName)
            // Change the opening and name together. A payment arriving during editing must not be cancelled out.
            if(balance!=null) {
                require(kind==ItemKind.ACCOUNT && oldName!=null && oldName in BookItems(book,kind,stored).options)
                val args=arrayOf(book,oldName)
                val net=DatabaseUtils.longForQuery(this,
                    "SELECT COALESCE(SUM(CASE WHEN income=1 THEN amount ELSE -amount END),0) FROM bills WHERE book=? AND account=? AND pending=0",args)
                val initial=DatabaseUtils.longForQuery(this,
                    "SELECT COALESCE(SUM(num),0) FROM openings WHERE book=? AND account=?",args)
                if(initial+net!=balance.before) throw StaleBalance()
                val next=balance.after-net
                if(next !in -LIMIT..LIMIT) throw OpeningOutOfRange()
                execSQL("INSERT OR REPLACE INTO openings VALUES(?,?,?)",arrayOf<Any>(book,oldName,next))
                if(name==oldName) return@atomic
            }
            if(oldName==null) {
                addItem(item)
            } else {
                require(oldName!=name && previous?.hidden!=true)
                val args=arrayOf(book,kind.name,oldName)
                if(previous==null) {
                    require(oldName in kind.defaults && (kind==ItemKind.ACCOUNT || oldName!="其他") && stored.none { it.original==oldName })
                    addItem(item.copy(original=oldName))
                } else {
                    check(update("custom_items",ContentValues().apply { put("name",name) },
                        "book=? AND kind=? AND name=?",args)==1)
                }
                if(kind==ItemKind.ACCOUNT) {
                    execSQL("UPDATE bills SET account=? WHERE book=? AND account=?",arrayOf(name,book,oldName))
                    execSQL("UPDATE openings SET account=? WHERE book=? AND account=?",arrayOf(name,book,oldName))
                } else {
                    val income=if(kind==ItemKind.INCOME) 1 else 0
                    for(table in listOf("bills","learned")) execSQL(
                        "UPDATE $table SET category=? WHERE book=? AND income=? AND category=?",arrayOf<Any>(name,book,income,oldName))
                    if(kind==ItemKind.EXPENSE)
                        execSQL("UPDATE limits SET category=? WHERE book=? AND category=?",arrayOf(name,book,oldName))
                }
            }
        }
        changed()
    }
    // A deleted account or category can be restored with its history and opening or budget.
    @Synchronized fun hideItem(book:String,kind:ItemKind,name:String,hide:Boolean) {
        require(kind==ItemKind.ACCOUNT || name!="其他")
        writableDatabase.atomic {
            require(hasBook(book))
            val items=readItems(book).filter { it.kind==kind }
            val row=items.firstOrNull { it.name==name }
            if(row==null) {
                require(hide && name in kind.defaults && items.none { it.original==name })
                addItem(CustomItem(book,kind,name,name,true))
            } else {
                require(!row.purged)
                check(update("custom_items",ContentValues().apply { put("hidden",if(hide) 1 else 0) },
                    "book=? AND kind=? AND name=?",arrayOf(book,kind.name,name))==1)
            }
        }
        changed()
    }
    private fun SQLiteDatabase.detachItem(item:CustomItem) {
        val (book,kind,name)=item
        val args=arrayOf(book,name)
        if(kind==ItemKind.ACCOUNT) {
            execSQL("UPDATE bills SET account=? WHERE book=? AND account=?",arrayOf(ARCHIVED_ACCOUNT_PREFIX+name,book,name))
            delete("openings","book=? AND account=?",args)
        } else {
            val where="book=? AND category=? AND income=?"
            val catArgs=arrayOf(book,name,if(kind==ItemKind.INCOME)"1" else "0")
            update("bills",ContentValues().apply { put("category","其他") },where,catArgs)
            delete("learned",where,catArgs)
            if(kind==ItemKind.EXPENSE) delete("limits","book=? AND category=?",args)
        }
    }
    @Synchronized fun purgeItem(item:CustomItem):Boolean {
        val (book,kind,name)=item
        val removed=writableDatabase.atomic {
            if(!item.hidden || item.purged || item !in readItems(book)) return@atomic false
            detachItem(item)
            check(delete("custom_items","book=? AND kind=? AND name=? AND hidden=1",arrayOf(book,kind.name,name))==1)
            // Built-ins come from static defaults. Retain only a suppression flag for the original
            // key, never the renamed alias, to keep it out of both the picker and recovery list.
            if(item.original.isNotEmpty()) {
                val marker=item.copy(name=item.original,purged=true)
                if(marker.name!=name) detachItem(marker)
                addItem(marker)
            }
            true
        }
        if(removed) changed()
        return removed
    }
    @Synchronized fun removeItem(item:CustomItem):Boolean {
        val (book,kind,name)=item
        val removed=writableDatabase.atomic {
            require(name !in kind.defaults && hasItem(book,kind,name))
            val args=arrayOf(book,name)
            val byCategory="book=? AND category=? AND income=?"
            val catArgs=arrayOf(book,name,if(kind==ItemKind.INCOME) "1" else "0")
            if(kind==ItemKind.ACCOUNT) {
                val where="book=? AND account=?"
                if(DatabaseUtils.queryNumEntries(this,"bills",where,args)>0 ||
                    DatabaseUtils.queryNumEntries(this,"openings","$where AND num<>0",args)>0) return@atomic false
                delete("openings",where,args)
            } else {
                if(DatabaseUtils.queryNumEntries(this,"bills",byCategory,catArgs)>0) return@atomic false
                if(kind==ItemKind.EXPENSE) {
                    val where="book=? AND category=?"
                    if(DatabaseUtils.queryNumEntries(this,"limits","$where AND num<>0",args)>0) return@atomic false
                    delete("limits",where,args)
                }
                delete("learned",byCategory,catArgs)
            }
            delete("custom_items","book=? AND kind=? AND name=?",arrayOf(book,kind.name,name))==1
        }
        if(removed) changed()
        return removed
    }
    // Serialize the choice of destination with auto capture. Check the count from the confirmation dialog again.
    @Synchronized fun deleteBook(name:String, expectedCount:Int):Boolean {
        val next = writableDatabase.atomic {
            if (!hasBook(name) || DatabaseUtils.queryNumEntries(this,"bills","book=?",arrayOf(name)) != expectedCount.toLong())
                return@atomic null
            val keys=rawQuery("SELECT DISTINCT merchant,income FROM bills WHERE book=? AND merchant<>''",arrayOf(name))
                .rows { getString(0).normal() to getInt(1) }.toSet()
            for (table in listOf("bills","limits","openings","custom_items","learned")) delete(table,"book=?",arrayOf(name))
            delete("books","name=?",arrayOf(name))
            if (keys.isNotEmpty()) {
                val keep=rawQuery("SELECT DISTINCT merchant,income FROM bills WHERE merchant<>''",null)
                    .rows { getString(0).normal() to getInt(1) }.toSet()
                for ((merchant,inc) in keys-keep) delete("learned","book='' AND merchant=? AND income=?",arrayOf(merchant,inc.toString()))
            }
            if (DatabaseUtils.queryNumEntries(this,"books")==0L) execSQL("INSERT INTO books VALUES(?)",arrayOf<Any>(DEFAULT_BOOK))
            currentBook.takeIf { hasBook(it) } ?: DatabaseUtils.stringForQuery(this,"SELECT name FROM books ORDER BY rowid LIMIT 1",null)
        } ?: return false
        currentBook=next
        return true
    }
    @Synchronized fun budget(book: String, month: YearMonth, category: String, n: Long) {
        require(readableDatabase.hasBook(book))
        require(n in 0..LIMIT && (category.isEmpty() || readableDatabase.hasItem(book,ItemKind.EXPENSE,category)))
        if(n==0L) writableDatabase.delete("limits","book=? AND month=? AND category=?",arrayOf(book,month.toString(),category))
        else writableDatabase.execSQL("INSERT OR REPLACE INTO limits VALUES(?,?,?,?)",arrayOf<Any>(book,month.toString(),category,n))
        changed()
    }
    @Synchronized fun opening(book: String, account: String, n: Long) {
        require(readableDatabase.hasBook(book))
        require(n in -LIMIT..LIMIT && readableDatabase.hasItem(book,ItemKind.ACCOUNT,account))
        if(n==0L) writableDatabase.delete("openings","book=? AND account=?",arrayOf(book,account))
        else writableDatabase.execSQL("INSERT OR REPLACE INTO openings VALUES(?,?,?)",arrayOf<Any>(book,account,n))
        changed()
    }
    // Empty book names are the shared fallback from v1. Keep them separate from local rules.
    fun merchantRules(book:String) = readableDatabase.rawQuery(
        "SELECT book,merchant,income,category FROM learned WHERE book IN (?, '') ORDER BY book DESC,rowid DESC",
        arrayOf(book)
    ).rows { MerchantRule(getString(0),getString(1),getInt(2)==1,getString(3)) }

    fun changeRule(rule:MerchantRule, category:String?):Boolean {
        val ok=writableDatabase.atomic {
            val where="book=? AND merchant=? AND income=? AND category=?"
            val args=arrayOf(rule.book,rule.merchant,if(rule.income)"1" else "0",rule.category)
            if(category==null) delete("learned",where,args)==1
            else {
                val options=BookItems(rule.book,categoryKind(rule.income),readItems(rule.book)).options
                require(category in options)
                update("learned",ContentValues().apply { put("category",category) },where,args)==1
            }
        }
        if(ok) changed()
        return ok
    }
    fun clearRules(book:String, expected:List<MerchantRule>):Boolean {
        require(book.isNotEmpty() && expected.isNotEmpty() && expected.all { it.book==book })
        val ok=writableDatabase.atomic {
            if(merchantRules(book).filter { it.book==book }!=expected) return@atomic false
            delete("learned","book=?",arrayOf(book))==expected.size
        }
        if(ok) changed()
        return ok
    }
    private fun SQLiteDatabase.insertBill(b: Bill, uid: String = UUID.randomUUID().toString()): Long {
        validate(b)
        return insertOrThrow("bills",null,b.values().apply { put("uid",uid) })
    }
    fun save(b: Bill) {
        writableDatabase.atomic {
            require(hasBook(b.book))
            if(b.account !in BookItems(b.book,ItemKind.ACCOUNT,readItems(b.book)).options) {
                // Allow an existing posted bill to keep its archived account, never post a new one to it.
                require(b.id!=0L && DatabaseUtils.queryNumEntries(this,"bills",
                    "id=? AND book=? AND account=? AND pending=0",arrayOf(b.id.toString(),b.book,b.account))==1L)
            }
            if (b.id == 0L) insertBill(b) else {
                validate(b)
                check(update("bills",b.values(),"id=?", arrayOf(b.id.toString())) == 1)
            }
            if (b.merchant.isNotBlank() && !b.pending)
                execSQL("INSERT OR REPLACE INTO learned VALUES(?,?,?,?)",arrayOf<Any>(b.book,b.merchant.normal(),if(b.income) 1 else 0,b.category))
        }
        changed()
    }
    // A confirmed group either saves together or rolls back. OCR text must not train merchant rules.
    fun savePictures(items:List<Bill>) {
        require(items.isNotEmpty())
        val book=items.first().book
        writableDatabase.atomic {
            require(hasBook(book))
            val active=BookItems(book,ItemKind.ACCOUNT,readItems(book)).options
            for(b in items.asReversed()) {
                require(b.id==0L && b.book==book && !b.pending && b.source=="手动" && b.account in active)
                insertBill(b)
            }
        }
        changed()
    }
    fun remove(id: Long) {
        writableDatabase.delete("bills","id=?", arrayOf(id.toString()))
        changed()
    }

    // Seen events survive deletion or edits briefly so re-posts cannot recreate a discarded bill.
    @Synchronized fun receive(r: Receipt, source: String, token: String, time: Long): Bill? {
        val result = writableDatabase.atomic {
            val direction = if (r.income) "1" else "0"
            delete("seen","time < ? OR time > ?",arrayOf((time-120000L).toString(), (time+10000L).toString()))
            var suspect = false
            rawQuery("SELECT time,origin,token,account,merchant FROM seen WHERE amount=? AND income=?",
                arrayOf(r.cents.toString(),direction)).use { c ->
                while (c.moveToNext()) {
                    val gap = kotlin.math.abs(time - c.getLong(0))
                    val sameAccount = c.getString(3) == r.account
                    val sameName = r.merchant.isBlank() || c.getString(4).isBlank() || c.getString(4) == r.merchant.normal()
                    if (sameAccount && sameName && c.getString(1) == source && c.getString(2) == token && gap < 10000L) return@atomic null
                    if (sameAccount && sameName && c.getString(1) != source && gap < 45000L) return@atomic null
                    if (gap < 90000L && ((sameAccount && (sameName || c.getString(1) != source || c.getString(2) == token)) ||
                                (!sameAccount && "银行卡" in listOf(c.getString(3),r.account)))) suspect = true
                }
            }
            val book = currentBook
            val manual = rawQuery("SELECT id FROM bills WHERE book=? AND amount=? AND income=? AND time BETWEEN ? AND ? AND source='手动' LIMIT 1",
                arrayOf(book,r.cents.toString(),direction,(time-60000).toString(),(time+60000).toString())).use { it.moveToFirst() }
            val learned = rawQuery("SELECT category FROM learned WHERE book IN (?, '') AND merchant=? AND income=? ORDER BY book DESC LIMIT 1",arrayOf(book,r.merchant.normal(),direction))
                .use { if(it.moveToFirst()) it.getString(0) else null }
            val detected = if(r.refund) "退款" else learned ?: categoryFor(r.merchant,r.income)
            val items=readItems(book)
            val category = BookItems(book,categoryKind(r.income),items).resolve(detected)
            val accounts=BookItems(book,ItemKind.ACCOUNT,items)
            val account=if(accounts.isPurged(r.account)) ARCHIVED_ACCOUNT_PREFIX+r.account else accounts.mappedName(r.account)
            val deleted=account !in accounts.options
            val queued = deleted || suspect || manual || prefs.getBoolean("review",false)
            val b = Bill(book=book,amount=r.cents,income=r.income,category=category,merchant=r.merchant,
                note=if(suspect || manual) "可能重复，请核对" else "",account=account,time=time,source=source,pending=queued)
            execSQL("INSERT INTO seen VALUES(?,?,?,?,?,?,?)",arrayOf<Any>(time,source,token,r.cents,direction,r.account,r.merchant.normal()))
            b.copy(id=insertBill(b))
        }
        if (result != null) changed()
        return result
    }

    fun backup(): String = readableDatabase.atomic {
        val json = JSONObject().put("qingyou",1)
        mapOf("books" to "SELECT name FROM books","bills" to "$SELECT ORDER BY id",
            "limits" to "SELECT * FROM limits","openings" to "SELECT * FROM openings",
            "custom_items" to "SELECT * FROM custom_items ORDER BY rowid","learned" to "SELECT * FROM learned").forEach { (table,sql) ->
            val rows = JSONArray()
            rawQuery(sql,null).use { c ->
                while (c.moveToNext()) {
                    val item = JSONObject()
                    c.columnNames.forEachIndexed { i, col -> if(col!="id") item.put(col,c.getString(i)) }
                    rows.put(item)
                }
            }
            json.put(table,rows)
        }
        json.toString()
    }
    fun restore(text: String): Int {
        val json = JSONObject(text)
        require(json.getInt("qingyou")==1)
        val added = writableDatabase.atomic {
            var count = 0
            fun each(table: String, action:(JSONObject)->Unit) {
                val arr = json.getJSONArray(table)
                for (i in 0 until arr.length()) action(arr.getJSONObject(i))
            }
            val names = mutableSetOf<String>()
            each("books") {
                val name = it.getString("name")
                require(name.validBook())
                names.add(name)
                execSQL("INSERT OR IGNORE INTO books VALUES(?)",arrayOf<Any>(name))
            }
            // Old backups may still use the original payment channel or a different local alias.
            val aliases=mutableMapOf<Pair<String,String>,String>()
            val inUse=rawQuery("SELECT book,account FROM bills UNION SELECT book,account FROM openings",null)
                .rows { getString(0) to getString(1) }.toSet()
            if(json.has("custom_items")) each("custom_items") {
                val state=it.optInt("hidden",0)
                require(state in 0..2)
                val item = CustomItem(it.getString("book"),ItemKind.valueOf(it.getString("kind")),it.getString("name"),
                    it.optString("original",""),state!=0,state==2)
                require(item.book in names)
                if(item.purged && item.kind!=ItemKind.ACCOUNT) {
                    // Importing a backup must never purge a default category in local use.
                    val args=arrayOf(item.book,item.name,if(item.kind==ItemKind.INCOME)"1" else "0")
                    if(listOf("bills","learned").any { table ->
                            DatabaseUtils.queryNumEntries(this,table,"book=? AND category=? AND income=?",args)>0
                        } || (item.kind==ItemKind.EXPENSE && DatabaseUtils.queryNumEntries(this,"limits",
                            "book=? AND category=?",arrayOf(item.book,item.name))>0)) return@each
                }
                if(item.kind==ItemKind.ACCOUNT && item.original.isNotEmpty()) {
                    // A default account in use may not have an explicit custom_items row yet.
                    addItem(item,keepLocal=(item.book to item.original) in inUse)
                    aliases[item.book to item.name]=item.original
                    return@each
                }
                addItem(item)
                // A different local alias wins on merge. Keep imported history under its own name.
                if(!hasItem(item.book,item.kind,item.name)) addItem(item.copy(original="",hidden=true))
            }
            val localAccounts=readItems().filter { it.kind==ItemKind.ACCOUNT && it.original.isNotEmpty() }
                .associate { (it.book to it.original) to it.name }
            fun JSONObject.accountName():String {
                val book=getString("book")
                val name=getString("account")
                val channel=aliases[book to name] ?: name
                return localAccounts[book to channel] ?: channel
            }
            each("bills") {
                val uid = UUID.fromString(it.getString("uid")).toString()
                val b = Bill(0,it.getString("book"),it.getLong("amount"),it.getInt("income")==1,it.getString("category"),
                    it.getString("merchant"),it.getString("note"),it.accountName(),it.getLong("time"),
                    it.getString("source"),it.getInt("pending")==1)
                require(b.book in names)
                if(!rawQuery("SELECT id FROM bills WHERE uid=?",arrayOf(uid)).use { c -> c.moveToFirst() }) {
                    insertBill(b,uid)
                    count++
                }
            }
            each("limits") {
                val n = it.getLong("num")
                val cat = it.getString("category")
                require(it.getString("book") in names && n in 0..LIMIT &&
                    (cat.isEmpty() || hasItem(it.getString("book"),ItemKind.EXPENSE,cat)))
                execSQL("INSERT OR IGNORE INTO limits VALUES(?,?,?,?)",arrayOf<Any>(it.getString("book"),YearMonth.parse(it.getString("month")).toString(),cat,n))
            }
            each("openings") {
                val account = it.accountName()
                val n = it.getLong("num")
                require(it.getString("book") in names && hasItem(it.getString("book"),ItemKind.ACCOUNT,account) && n in -LIMIT..LIMIT)
                execSQL("INSERT OR IGNORE INTO openings VALUES(?,?,?)",arrayOf<Any>(it.getString("book"),account,n))
            }
            each("learned") {
                val income = it.getInt("income")
                val cat = it.getString("category")
                val book = it.optString("book","")
                require((book.isEmpty() || book in names) && income in 0..1 &&
                    hasItem(book,categoryKind(income==1),cat) && it.getString("merchant").length<=64)
                execSQL("INSERT OR IGNORE INTO learned VALUES(?,?,?,?)",arrayOf<Any>(book,it.getString("merchant"),income,cat))
            }
            // A merged older backup may reference a default permanently removed in this book.
            readItems().filter { it.book in names && it.purged }.forEach { detachItem(it) }
            count
        }
        changed()
        return added
    }
    fun csv() = buildString {
        append("\uFEFF账本,时间,收支,金额,分类,账户,商家,备注,来源\r\n")
        read().bills.filterNot { it.pending }.forEach { b ->
            val row = listOf(b.book,b.time.local().fmt("yyyy-MM-dd HH:mm:ss"),if(b.income) "收入" else "支出",
                decimal(b.amount),b.category,b.accountLabel,b.merchant,b.note,b.source)
            append(row.joinToString(",") {
                val prefix = if (it.trimStart().firstOrNull() in listOf('=','+','-','@')) "'" else ""
                "\"" + prefix + it.replace("\"","\"\"") + "\""
            }).append("\r\n")
        }
    }
}
