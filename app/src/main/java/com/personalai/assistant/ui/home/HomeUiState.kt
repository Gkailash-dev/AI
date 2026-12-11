package com.personalai.assistant.ui.home

import com.personalai.assistant.domain.model.AssistantStatus
import com.personalai.assistant.domain.model.ChatMessage

data class HomeUiState(
    val status: AssistantStatus = AssistantStatus.Ready,
    val messages: List<ChatMessage> = emptyList(),
)
