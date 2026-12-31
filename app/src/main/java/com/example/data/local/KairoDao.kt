package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface KairoDao {

    // --- HTTP History ---
    @Query("SELECT * FROM http_entries ORDER BY timestamp DESC")
    fun observeEntries(): Flow<List<HttpEntryEntity>>

    @Query("SELECT * FROM http_entries WHERE id = :id")
    suspend fun getEntryById(id: Long): HttpEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: HttpEntryEntity): Long

    @Query("UPDATE http_entries SET isFavorite = :favorite WHERE id = :id")
    suspend fun setEntryFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE http_entries SET note = :note WHERE id = :id")
    suspend fun setEntryNote(id: Long, note: String)

    @Query("DELETE FROM http_entries WHERE id = :id")
    suspend fun deleteEntryById(id: Long)

    @Query("DELETE FROM http_entries")
    suspend fun clearEntries()

    // --- Replay Tabs ---
    @Query("SELECT * FROM replay_tabs ORDER BY id ASC")
    fun observeReplayTabs(): Flow<List<ReplayTabEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplayTab(tab: ReplayTabEntity): Long

    @Update
    suspend fun updateReplayTab(tab: ReplayTabEntity)

    @Query("DELETE FROM replay_tabs WHERE id = :id")
    suspend fun deleteReplayTabById(id: Long)

    @Query("SELECT COUNT(*) FROM replay_tabs")
    suspend fun countReplayTabs(): Int

    // --- Findings ---
    @Query("SELECT * FROM findings ORDER BY createdAt DESC")
    fun observeFindings(): Flow<List<FindingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFinding(finding: FindingEntity): Long

    @Update
    suspend fun updateFinding(finding: FindingEntity)

    @Delete
    suspend fun deleteFinding(finding: FindingEntity)

    // --- Scope Rules ---
    @Query("SELECT * FROM scope_rules ORDER BY isInScope DESC, createdAt ASC")
    fun observeScopeRules(): Flow<List<ScopeRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScopeRule(rule: ScopeRuleEntity): Long

    @Update
    suspend fun updateScopeRule(rule: ScopeRuleEntity)

    @Delete
    suspend fun deleteScopeRule(rule: ScopeRuleEntity)

    // --- Saved HTTPQL Filters ---
    @Query("SELECT * FROM saved_filters ORDER BY createdAt DESC")
    fun observeSavedFilters(): Flow<List<SavedFilterEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedFilter(filter: SavedFilterEntity): Long

    @Delete
    suspend fun deleteSavedFilter(filter: SavedFilterEntity)

    @Query("SELECT COUNT(*) FROM http_entries WHERE source = :source")
    suspend fun countEntriesBySource(source: String): Int

    // --- Match & Replace ---
    @Query("SELECT * FROM match_replace_rules ORDER BY priority ASC, createdAt ASC")
    fun observeMatchReplaceRules(): Flow<List<MatchReplaceRuleEntity>>

    @Query("SELECT * FROM match_replace_rules WHERE isEnabled = 1 ORDER BY priority ASC, createdAt ASC")
    suspend fun getEnabledMatchReplaceRules(): List<MatchReplaceRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatchReplaceRule(rule: MatchReplaceRuleEntity): Long

    @Update
    suspend fun updateMatchReplaceRule(rule: MatchReplaceRuleEntity)

    @Delete
    suspend fun deleteMatchReplaceRule(rule: MatchReplaceRuleEntity)

    // --- Workflows ---
    @Query("SELECT * FROM workflow_rules ORDER BY createdAt ASC")
    fun observeWorkflowRules(): Flow<List<WorkflowRuleEntity>>

    @Query("SELECT * FROM workflow_rules WHERE isEnabled = 1 ORDER BY createdAt ASC")
    suspend fun getEnabledWorkflowRules(): List<WorkflowRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorkflowRule(rule: WorkflowRuleEntity): Long

    @Update
    suspend fun updateWorkflowRule(rule: WorkflowRuleEntity)

    @Query("UPDATE workflow_rules SET runCount = runCount + 1 WHERE id = :id")
    suspend fun incrementWorkflowRunCount(id: Long)

    @Delete
    suspend fun deleteWorkflowRule(rule: WorkflowRuleEntity)

    // --- WebSocket Sessions & Messages ---
    @Query("SELECT * FROM ws_sessions ORDER BY lastActivityAt DESC")
    fun observeWebSocketSessions(): Flow<List<WebSocketSessionEntity>>

    @Query("SELECT * FROM ws_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeWebSocketMessages(sessionId: Long): Flow<List<WebSocketMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWebSocketSession(session: WebSocketSessionEntity): Long

    @Query("UPDATE ws_sessions SET status = :status, lastActivityAt = :now WHERE id = :id")
    suspend fun updateWebSocketSessionStatus(id: Long, status: String, now: Long)

    @Query("UPDATE ws_sessions SET messageCount = messageCount + 1, lastActivityAt = :now WHERE id = :id")
    suspend fun incrementWebSocketMessageCount(id: Long, now: Long)

    @Query("DELETE FROM ws_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: Long)

    @Query("DELETE FROM ws_sessions WHERE id = :id")
    suspend fun deleteWebSocketSessionById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWebSocketMessage(message: WebSocketMessageEntity): Long

    // --- Local Accounts ---
    @Query("SELECT * FROM local_accounts WHERE emailHash = :emailHash LIMIT 1")
    suspend fun getAccountByEmailHash(emailHash: String): LocalAccountEntity?

    @Query("SELECT * FROM local_accounts")
    suspend fun getAllAccounts(): List<LocalAccountEntity>

    @Query("SELECT COUNT(*) FROM local_accounts")
    suspend fun countAccounts(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccount(account: LocalAccountEntity): Long

    @Update
    suspend fun updateAccount(account: LocalAccountEntity)
}
