package com.personalai.assistant.data

import com.personalai.assistant.domain.model.ChatMessage
import com.personalai.assistant.domain.model.Sender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory conversation holder. Phase 1 only seeds a welcome message;
 * persistence (history/memory) is a later phase and will replace the storage here.
 */
@Singleton
class ConversationRepository @Inject constructor() {

    private val _messages = MutableStateFlow(
        listOf(ChatMessage(id = 0, sender = Sender.Assistant, text = WELCOME_MESSAGE)),
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    companion object {
        const val WELCOME_MESSAGE =
            "Hi! I'm your personal assistant. Voice commands are coming soon — " +
                "for now, this is where our conversation will appear."
    }
}
