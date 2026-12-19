package com.hisaab.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [Txn::class, Account::class, Category::class, Rule::class, Source::class, Attachment::class],
    version = 7,
    exportSchema = false,
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): HisaabDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(ctx: Context): AppDb = instance ?: synchronized(this) {
            instance ?: run {
                val app = ctx.applicationContext
                val isTest = android.os.Build.FINGERPRINT == "robolectric"
                val builder = Room.databaseBuilder(app, AppDb::class.java, "hisaab.db")
                if (!isTest) {
                    System.loadLibrary("sqlcipher")
                    builder.openHelperFactory(SupportOpenHelperFactory(KeyManager.dbPassphrase(app)))
                }
                builder
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration()
                    // Seed on open (runs after tables exist, including after a destructive migration).
                    .addCallback(object : Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) = seedIfEmpty(db)
                    })
                    .build()
                    .also { instance = it }
            }
        }

        /** Adds transfer support without losing anyone's data. */
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE txns ADD COLUMN toAccountId INTEGER")
                db.execSQL("ALTER TABLE txns ADD COLUMN pairId INTEGER")
            }
        }

        /** Cash withdrawals become income (bank → Cash), as the user counts them. */
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE txns SET type = 'INCOME', category = 'Cash withdrawal', toAccountId = NULL " +
                    "WHERE type = 'TRANSFER' AND merchant = 'Cash withdrawal'")
            }
        }

        /** "Don't count" flags for categories and individual transactions. */
        /** 1.7.0: receipt photos. */
        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `attachments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `txnId` INTEGER NOT NULL, `fileName` TEXT NOT NULL, `addedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_txnId` ON `attachments` (`txnId`)")
            }
        }
        /** 1.10.0: which accounts your income arrives in. Everything starts as "yes", so nothing changes until you choose. */
        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN countsIncome INTEGER NOT NULL DEFAULT 1")
            }
        }
        private val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE txns ADD COLUMN excluded INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE categories ADD COLUMN excluded INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Puts back the starter categories and the Cash account (after "Delete everything"). */
        fun reseed(db: AppDb) = seedIfEmpty(db.openHelper.writableDatabase)

        private fun count(db: SupportSQLiteDatabase, table: String): Long =
            db.query("SELECT COUNT(*) FROM $table").use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

        private fun seedIfEmpty(db: SupportSQLiteDatabase) {
            if (count(db, "categories") == 0L) Defaults.categories.forEach { c ->
                db.execSQL(
                    "INSERT OR IGNORE INTO categories(name, emoji, color, isIncome) VALUES (?, ?, ?, ?)",
                    arrayOf<Any>(c.name, c.emoji, c.color, if (c.isIncome) 1 else 0)
                )
            }
            db.execSQL("INSERT OR IGNORE INTO categories(name, emoji, color, isIncome) VALUES ('Cash withdrawal', '🏧', ?, 1)",
                arrayOf<Any>(0xFF4D96FF))
            // Money sent to other people (Raast, IBFT…) is spending, so it gets its own category
            db.execSQL("INSERT OR IGNORE INTO categories(name, emoji, color, isIncome) VALUES ('Sent to people', '👥', ?, 0)",
                arrayOf<Any>(0xFF8E7DBE))
            if (count(db, "accounts") == 0L)
                db.execSQL("INSERT INTO accounts(name, kind, last4, openingMinor) VALUES ('Cash', 'Cash', NULL, 0)")
        }
    }
}

object Defaults {
    private val palette = longArrayOf(
        0xFFE76F51, 0xFF2A9D8F, 0xFFE9C46A, 0xFF8E7DBE, 0xFF4D96FF, 0xFFF4A261,
        0xFF6BCB77, 0xFFD65DB1, 0xFF00A6A6, 0xFFB5838D, 0xFF9C6644, 0xFF7F8C8D,
    )
    fun colorFor(name: String) = palette[(name.hashCode() and 0x7fffffff) % palette.size]

    val categories = listOf(
        "Food" to "🍔", "Groceries" to "🛒", "Transport" to "🚗", "Fuel" to "⛽", "Bills" to "💡",
        "Shopping" to "🛍️", "Health" to "💊", "Education" to "🎓", "Family" to "👪",
        "Entertainment" to "🎬", "Sent to people" to "👥", "Other" to "📦",
    ).map { Category(it.first, it.second, colorFor(it.first), false) } + listOf(
        "Salary" to "💼", "Business" to "🏢", "Received" to "📥", "Other Income" to "➕",
    ).map { Category(it.first, it.second, colorFor(it.first), true) }

    val skipKeywords = listOf("otp", "verification code", "promo", "offer", "win", "loan offer")
}
