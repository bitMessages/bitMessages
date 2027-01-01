package com.yet1other.bit.ui.screens.tab.main

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.tab.outbox.PreviewOutboxComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.outbox_failed
import com.yet1other.bit.resources.tab_outbox
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** The number of failed messages on the Outbox tab, as a screen reader hears it on the bar and on both rails. */
@OptIn(ExperimentalTestApi::class)
class OutboxBadgeTest {

    private val name = runBlocking { getString(Res.string.tab_outbox) }

    private fun failed(count: Int) = runBlocking { getPluralString(Res.plurals.outbox_failed, count, count) }

    @Test fun theBarSaysHowManyFailed() = check(Size(412f, 892f))

    @Test fun theRailSaysHowManyFailed() = check(Size(700f, 900f))

    @Test fun theWideRailSaysHowManyFailed() = check(Size(1300f, 900f))

    private fun check(size: Size) =
        runSkikoComposeUiTest(size = size) {
            val tabs = Tabs()
            setContent { AppTheme(darkTheme = false, reduceMotion = true) { MainTabContent(tabs) } }
            waitForIdle()
            assertEquals(setOf(name), outboxWords(), "0 shows nothing")

            tabs.model.value = TabComponent.Model(outboxFailed = 2)
            waitForIdle()
            assertEquals(setOf(name, failed(2)), outboxWords())

            tabs.model.value = TabComponent.Model(outboxFailed = 0)
            waitForIdle()
            assertEquals(setOf(name), outboxWords())
        }

    /** Everything the Outbox tab says: its description and its texts, each once. */
    private fun ComposeUiTest.outboxWords(): Set<String> {
        val tab =
            onAllNodes(isSelectable())
                .fetchSemanticsNodes()
                .map { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().flatMap { it.split(", ") } +
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                }
                .single { name in it }
        assertEquals(tab.distinct(), tab, "nothing is said twice")
        return tab.toSet()
    }

    private class Tabs : TabComponent {
        override val childStack =
            MutableValue(
                ChildStack<Any, TabComponent.MainChild>(
                    Child.Created("outbox", TabComponent.MainChild.OutboxChild(PreviewOutboxComponent())),
                ),
            )
        override val barSearch = MutableValue(TabComponent.BarSearch(search = null))
        override val model = MutableValue(TabComponent.Model(outboxFailed = 0))

        override fun openChats() = Unit

        override fun openPeople() = Unit

        override fun openOutbox() = Unit

        override fun openSettings() = Unit

        override fun openChat(id: ChatId, invited: Boolean) = Unit

        override fun openRecorder(id: ChatId) = Unit

        override fun setPanelsMode(mode: ChildPanelsMode) = Unit
    }
}
