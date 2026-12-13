package com.aura.aura_ui.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.aura.aura_ui.data.database.entities.SttCorrectionEntity

@Dao
interface SttCorrectionDao {

    @Query("""
        SELECT * FROM stt_corrections
        WHERE sttHeard = :sttHeard AND resolvedContactId = :contactId
        LIMIT 1
    """)
    suspend fun find(sttHeard: String, contactId: String): SttCorrectionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(correction: SttCorrectionEntity): Long

    @Query("""
        UPDATE stt_corrections
        SET correctionCount = correctionCount + 1,
            lastCorrectedAt = :timestamp
        WHERE sttHeard = :sttHeard AND resolvedContactId = :contactId
    """)
    suspend fun increment(sttHeard: String, contactId: String, timestamp: Long = System.currentTimeMillis())

    /**
     * Atomic insert-or-increment in one transaction: the old
     * find→insert/increment sequence raced when two corrections landed
     * together (unique-index conflict or a lost increment). Written with
     * IGNORE+increment instead of SQL UPSERT, which needs SQLite 3.24+
     * (not guaranteed at minSdk 26).
     */
    @Transaction
    suspend fun recordCorrection(
        sttHeard: String,
        contactId: String,
        timestamp: Long = System.currentTimeMillis(),
    ) {
        val rowId = insert(
            SttCorrectionEntity(
                sttHeard = sttHeard,
                resolvedContactId = contactId,
                correctionCount = 1,
                lastCorrectedAt = timestamp,
            ),
        )
        if (rowId == -1L) increment(sttHeard, contactId, timestamp)
    }

    /** Returns all corrections that have reached the alias promotion threshold. */
    @Query("""
        SELECT * FROM stt_corrections
        WHERE correctionCount >= ${SttCorrectionEntity.ALIAS_THRESHOLD}
    """)
    suspend fun getReadyForPromotion(): List<SttCorrectionEntity>
}
