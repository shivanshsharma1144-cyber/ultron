package com.example.data.local

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest

class ConversationRepository(
    private val chatDao: ChatDao,
    private val settingsRepository: SettingsRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val activeMessages: Flow<List<ChatMessageEntity>> =
        settingsRepository.settingsFlow.flatMapLatest { settings ->
            chatDao.observeMessages(settings.activeSessionId)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeSessionMeta: Flow<SessionMetaEntity?> =
        settingsRepository.settingsFlow.flatMapLatest { settings ->
            chatDao.observeSessionMeta(settings.activeSessionId)
        }

    suspend fun addMessage(
        sender: MessageSender,
        text: String,
        actionSummary: String? = null
    ): Long {
        val sessionId = settingsRepository.current().activeSessionId
        return chatDao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                sender = sender.name,
                text = text,
                actionSummary = actionSummary
            )
        )
    }

    suspend fun updateMessageText(id: Long, newText: String) {
        chatDao.updateMessageText(id, newText)
    }

    suspend fun getContextWindow(maxCount: Int): Pair<String, List<ChatMessageEntity>> {
        val sessionId = settingsRepository.current().activeSessionId
        val summary = chatDao.getSessionMeta(sessionId)?.summaryText.orEmpty()
        val recent = chatDao.getUnsummarizedMessages(sessionId).takeLast(maxCount)
        return summary to recent
    }

    /**
     * Checks whether active unsummarized messages exceed contextLength and returns
     * the older batch to summarize while keeping the most recent messages verbatim.
     */
    suspend fun getOverflowBatchForSummary(maxContextLength: Int): List<ChatMessageEntity> {
        val sessionId = settingsRepository.current().activeSessionId
        val active = chatDao.getUnsummarizedMessages(sessionId)
        if (active.size <= maxContextLength) return emptyList()
        val keepRecent = (maxContextLength / 2).coerceAtLeast(4)
        val overflowCount = (active.size - keepRecent).coerceAtLeast(0)
        return active.take(overflowCount)
    }

    suspend fun commitSummary(summarizedMessages: List<ChatMessageEntity>, newSummary: String) {
        if (summarizedMessages.isEmpty()) return
        val sessionId = settingsRepository.current().activeSessionId
        chatDao.markSummarized(summarizedMessages.map { it.id })
        chatDao.upsertSessionMeta(
            SessionMetaEntity(
                sessionId = sessionId,
                summaryText = newSummary,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getExistingSummary(): String {
        val sessionId = settingsRepository.current().activeSessionId
        return chatDao.getSessionMeta(sessionId)?.summaryText.orEmpty()
    }

    suspend fun clearCurrentConversation() {
        val sessionId = settingsRepository.current().activeSessionId
        chatDao.clearSessionMessages(sessionId)
        chatDao.deleteSessionMeta(sessionId)
    }

    suspend fun startFreshSession(): String {
        return settingsRepository.rotateSessionId()
    }
}
