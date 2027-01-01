package br.com.becash.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "movements", indices = [Index("date")])
data class MovementEntity(
    @PrimaryKey val id: String,
    val type: String,
    val modality: String,
    val amountCents: Long,
    val description: String,
    val date: String,
    val note: String,
    @ColumnInfo(defaultValue = "''") val category: String = "",
)

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val targetCents: Long,
    val createdDate: String,
    val deadline: String?,
    val completed: Boolean = false,
    val archived: Boolean = false,
)

@Entity(
    tableName = "reservation_changes",
    foreignKeys = [
        ForeignKey(
            entity = GoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("goalId")],
)
data class ReservationChangeEntity(
    @PrimaryKey val id: String,
    val goalId: String,
    val amountCents: Long,
    val timestamp: Long,
)

@Entity(tableName = "credit_entries", indices = [Index("month")])
data class CreditEntryEntity(
    @PrimaryKey val id: String,
    val month: String,
    val kind: String,
    val amountCents: Long,
    val timestamp: Long,
)

@Entity(tableName = "credit_closings")
data class CreditClosingEntity(
    @PrimaryKey val month: String,
    val allowanceCents: Long,
    val adjustmentCents: Long,
    val extraCents: Long,
    val expenseCents: Long,
    val previousDebtCents: Long,
    val resultCents: Long,
    val closedAt: Long,
)

@Entity(tableName = "initial_setup")
data class InitialSetupEntity(
    @PrimaryKey val id: Int,
    val token: String,
    val configuredDate: String,
    /** Movimentação "Saldo inicial" criada na configuração; usada para corrigir o valor depois. */
    val movementId: String? = null,
)

@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,
    val modality: String,
    val amountCents: Long,
    val category: String,
    val kind: String,
    val startDate: String,
    val frequency: String,
    val endDate: String?,
    val note: String,
)

@Entity(tableName = "value_corrections")
data class CorrectionEntity(
    @PrimaryKey val id: String,
    val target: String,
    val targetKey: String,
    val previousCents: Long,
    val newCents: Long,
    val reason: String,
    val timestamp: Long,
    /** Uma linha por efeito: descrição, valor anterior e novo, separados por tabulação. */
    val details: String,
)

@Entity(tableName = "bank_transactions")
data class BankTransactionEntity(
    @PrimaryKey val externalId: String,
    val source: String,
    val date: String,
    val signedCents: Long,
    val description: String,
    val status: String,
    val movementId: String?,
    val importedAt: Long,
    val batchId: String,
)

@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val timestamp: Long,
    val fileName: String,
    val source: String,
    val total: Int,
    val added: Int,
    val duplicates: Int,
)

/** Cotações em texto decimal para não perder precisão. Não fazem parte do backup. */
@Entity(tableName = "exchange_rates", primaryKeys = ["currency", "date"])
data class RateEntity(
    val currency: String,
    val date: String,
    val buy: String,
    val sell: String,
    val quotedAt: String,
    val fetchedAt: Long,
)

@Dao
interface FinanceDao {
    // rowid segue a ordem de criação (o id é um UUID aleatório): no mesmo dia, o mais novo vem primeiro.
    @Query("SELECT * FROM movements ORDER BY date DESC, rowid DESC")
    fun observeMovements(): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements ORDER BY date DESC, rowid DESC")
    suspend fun movements(): List<MovementEntity>

    @Query("SELECT * FROM movements WHERE id = :id")
    suspend fun movement(id: String): MovementEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(movement: MovementEntity)

    @Query(
        """UPDATE movements SET type = :type, modality = :modality, amountCents = :amountCents,
            description = :description, date = :date, note = :note, category = :category WHERE id = :id""",
    )
    suspend fun updateMovement(
        id: String,
        type: String,
        modality: String,
        amountCents: Long,
        description: String,
        date: String,
        note: String,
        category: String,
    ): Int

    @Query("DELETE FROM movements WHERE id = :id")
    suspend fun deleteMovement(id: String): Int

    @Query("SELECT * FROM goals ORDER BY createdDate DESC, rowid DESC")
    fun observeGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals")
    suspend fun goals(): List<GoalEntity>

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun goal(id: String): GoalEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGoal(goal: GoalEntity)

    @Query(
        """UPDATE goals SET name = :name, description = :description, targetCents = :targetCents,
            deadline = :deadline WHERE id = :id AND archived = 0""",
    )
    suspend fun updateGoal(
        id: String,
        name: String,
        description: String,
        targetCents: Long,
        deadline: String?,
    ): Int

    @Query("UPDATE goals SET completed = :completed WHERE id = :id AND archived = 0")
    suspend fun setGoalCompleted(id: String, completed: Boolean): Int

    @Query("UPDATE goals SET archived = 1 WHERE id = :id AND archived = 0")
    suspend fun archiveGoal(id: String): Int

    @Query("SELECT * FROM reservation_changes ORDER BY timestamp DESC, id DESC")
    fun observeReservationChanges(): Flow<List<ReservationChangeEntity>>

    @Query("SELECT * FROM reservation_changes ORDER BY timestamp DESC, id DESC")
    suspend fun reservationChanges(): List<ReservationChangeEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReservationChange(change: ReservationChangeEntity)

    @Query("SELECT * FROM credit_entries ORDER BY month DESC, timestamp DESC, id DESC")
    fun observeCreditEntries(): Flow<List<CreditEntryEntity>>

    @Query("SELECT * FROM credit_entries")
    suspend fun creditEntries(): List<CreditEntryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCreditEntry(entry: CreditEntryEntity)

    @Query("SELECT * FROM credit_closings ORDER BY month DESC")
    fun observeCreditClosings(): Flow<List<CreditClosingEntity>>

    @Query("SELECT * FROM credit_closings ORDER BY month DESC")
    suspend fun creditClosings(): List<CreditClosingEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCreditClosing(closing: CreditClosingEntity)

    @Query("SELECT * FROM initial_setup WHERE id = 1")
    fun observeInitialSetup(): Flow<InitialSetupEntity?>

    @Query("SELECT * FROM initial_setup WHERE id = 1")
    suspend fun initialSetup(): InitialSetupEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInitialSetup(setup: InitialSetupEntity)

    @Update
    suspend fun updateInitialSetup(setup: InitialSetupEntity)

    @Update
    suspend fun updateCreditClosing(closing: CreditClosingEntity): Int

    @Update
    suspend fun updateGoalEntity(goal: GoalEntity): Int

    @Query("SELECT * FROM schedules ORDER BY startDate, title")
    fun observeSchedules(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules ORDER BY startDate, title")
    suspend fun schedules(): List<ScheduleEntity>

    @Upsert
    suspend fun saveSchedule(schedule: ScheduleEntity)

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun deleteSchedule(id: String): Int

    @Query("SELECT * FROM value_corrections ORDER BY timestamp DESC, rowid DESC")
    fun observeCorrections(): Flow<List<CorrectionEntity>>

    @Query("SELECT * FROM value_corrections ORDER BY timestamp DESC, rowid DESC")
    suspend fun corrections(): List<CorrectionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCorrection(correction: CorrectionEntity)

    @Query("SELECT * FROM bank_transactions ORDER BY date DESC, rowid DESC")
    fun observeBankTransactions(): Flow<List<BankTransactionEntity>>

    @Query("SELECT * FROM bank_transactions ORDER BY date DESC, rowid DESC")
    suspend fun bankTransactions(): List<BankTransactionEntity>

    @Query("SELECT * FROM bank_transactions WHERE externalId = :externalId")
    suspend fun bankTransaction(externalId: String): BankTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBankTransaction(transaction: BankTransactionEntity)

    @Update
    suspend fun updateBankTransaction(transaction: BankTransactionEntity): Int

    @Query("DELETE FROM bank_transactions WHERE status IN ('PENDING', 'IGNORED')")
    suspend fun deleteUnusedBankTransactions(): Int

    @Query("SELECT * FROM import_batches ORDER BY timestamp DESC, rowid DESC")
    fun observeImportBatches(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches ORDER BY timestamp DESC, rowid DESC")
    suspend fun importBatches(): List<ImportBatchEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertImportBatch(batch: ImportBatchEntity)

    @Query("SELECT * FROM exchange_rates ORDER BY currency, date")
    fun observeRates(): Flow<List<RateEntity>>

    @Upsert
    suspend fun saveRates(rates: List<RateEntity>)
}

@Database(
    entities = [
        MovementEntity::class, GoalEntity::class, ReservationChangeEntity::class,
        CreditEntryEntity::class, CreditClosingEntity::class,
        InitialSetupEntity::class, ScheduleEntity::class, CorrectionEntity::class,
        BankTransactionEntity::class, ImportBatchEntity::class, RateEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun financeDao(): FinanceDao

    companion object {
        @Volatile private var instance: FinanceDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS credit_entries (
                        id TEXT NOT NULL PRIMARY KEY, month TEXT NOT NULL, kind TEXT NOT NULL,
                        amountCents INTEGER NOT NULL, timestamp INTEGER NOT NULL
                    )""",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_credit_entries_month ON credit_entries (month)")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS credit_closings (
                        month TEXT NOT NULL PRIMARY KEY, allowanceCents INTEGER NOT NULL,
                        adjustmentCents INTEGER NOT NULL, extraCents INTEGER NOT NULL,
                        expenseCents INTEGER NOT NULL, previousDebtCents INTEGER NOT NULL,
                        resultCents INTEGER NOT NULL, closedAt INTEGER NOT NULL
                    )""",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS initial_setup (
                        id INTEGER NOT NULL PRIMARY KEY, token TEXT NOT NULL, configuredDate TEXT NOT NULL
                    )""",
                )
            }
        }

        // Só acrescenta colunas e tabelas: nenhum dado existente é alterado ou removido.
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE movements ADD COLUMN category TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE initial_setup ADD COLUMN movementId TEXT")
                db.execSQL(
                    """UPDATE initial_setup SET movementId = (
                        SELECT id FROM movements WHERE type = 'INCOME' AND modality = 'DEBIT'
                        AND description = 'Saldo inicial' AND date = initial_setup.configuredDate
                        ORDER BY rowid LIMIT 1
                    )""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS schedules (
                        id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, type TEXT NOT NULL,
                        modality TEXT NOT NULL, amountCents INTEGER NOT NULL, category TEXT NOT NULL,
                        kind TEXT NOT NULL, startDate TEXT NOT NULL, frequency TEXT NOT NULL,
                        endDate TEXT, note TEXT NOT NULL
                    )""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS value_corrections (
                        id TEXT NOT NULL PRIMARY KEY, target TEXT NOT NULL, targetKey TEXT NOT NULL,
                        previousCents INTEGER NOT NULL, newCents INTEGER NOT NULL, reason TEXT NOT NULL,
                        timestamp INTEGER NOT NULL, details TEXT NOT NULL
                    )""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS bank_transactions (
                        externalId TEXT NOT NULL PRIMARY KEY, source TEXT NOT NULL, date TEXT NOT NULL,
                        signedCents INTEGER NOT NULL, description TEXT NOT NULL, status TEXT NOT NULL,
                        movementId TEXT, importedAt INTEGER NOT NULL, batchId TEXT NOT NULL
                    )""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS import_batches (
                        id TEXT NOT NULL PRIMARY KEY, timestamp INTEGER NOT NULL, fileName TEXT NOT NULL,
                        source TEXT NOT NULL, total INTEGER NOT NULL, added INTEGER NOT NULL,
                        duplicates INTEGER NOT NULL
                    )""",
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS exchange_rates (
                        currency TEXT NOT NULL, date TEXT NOT NULL, buy TEXT NOT NULL, sell TEXT NOT NULL,
                        quotedAt TEXT NOT NULL, fetchedAt INTEGER NOT NULL, PRIMARY KEY (currency, date)
                    )""",
                )
            }
        }

        fun get(context: Context): FinanceDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                FinanceDatabase::class.java,
                "becash.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
