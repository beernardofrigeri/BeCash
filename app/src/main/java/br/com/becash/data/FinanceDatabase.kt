package br.com.becash.data

import android.content.Context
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
            description = :description, date = :date, note = :note WHERE id = :id""",
    )
    suspend fun updateMovement(
        id: String,
        type: String,
        modality: String,
        amountCents: Long,
        description: String,
        date: String,
        note: String,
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
}

@Database(
    entities = [
        MovementEntity::class, GoalEntity::class, ReservationChangeEntity::class,
        CreditEntryEntity::class, CreditClosingEntity::class,
        InitialSetupEntity::class,
    ],
    version = 3,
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

        fun get(context: Context): FinanceDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                FinanceDatabase::class.java,
                "becash.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }
    }
}
