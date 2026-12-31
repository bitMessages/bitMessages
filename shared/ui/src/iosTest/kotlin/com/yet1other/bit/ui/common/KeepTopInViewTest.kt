package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class KeepTopInViewTest {

    @Test
    fun aCardThatComesAtTheTopIsSeenAndAScrolledListStays() = runComposeUiTest {
        val state = LazyListState()
        var card by mutableStateOf(false)
        setContent {
            KeepTopInView(state, above = card)
            LazyColumn(state = state, modifier = Modifier.height(200.dp)) {
                if (card) item(key = "card") { Box(Modifier.height(50.dp)) }
                items(20, key = { it }) { Box(Modifier.height(50.dp)) }
            }
        }

        card = true
        waitForIdle()
        assertEquals("card", state.layoutInfo.visibleItemsInfo.first().key)

        card = false
        waitForIdle()
        runOnIdle { state.requestScrollToItem(5) }
        waitForIdle()
        card = true
        waitForIdle()
        assertEquals(5, state.layoutInfo.visibleItemsInfo.first().key)
    }
}
