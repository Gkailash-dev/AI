package com.personalai.assistant.ui.home

import com.personalai.assistant.data.ConversationRepository
import com.personalai.assistant.domain.model.AssistantStatus
import com.personalai.assistant.domain.model.Sender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun initialState_showsWelcomeMessageFromAssistantAndReadyStatus() = runTest {
        val viewModel = HomeViewModel(ConversationRepository())
        // stateIn(WhileSubscribed) only runs while collected.
        viewModel.uiState.onEach { }.launchIn(backgroundScope)
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(AssistantStatus.Ready, state.status)
        assertEquals(1, state.messages.size)
        assertEquals(Sender.Assistant, state.messages.single().sender)
        assertEquals(ConversationRepository.WELCOME_MESSAGE, state.messages.single().text)
    }
}
