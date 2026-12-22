package com.yet1other.bit.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.yet1other.bit.feature.groupchat.GroupComponent
import com.yet1other.bit.feature.groupchat.PreviewGroupComponent
import com.yet1other.bit.feature.profile.PreviewProfileComponent
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.common.LocalTwoPanes
import com.yet1other.bit.ui.screens.groupchat.GroupContent
import com.yet1other.bit.ui.screens.profile.ProfileContent
import com.yet1other.bit.ui.screens.tab.chats.ChatsContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** W0b: Archived, Verify and the group's members, pages in a slot, move like the pages of the panels. */
@OptIn(ExperimentalTestApi::class)
class PageSlotTransitionTest {

    /** [under] and [page]: a node of the content and of the page over it. */
    private class Case(
        val under: SemanticsMatcher,
        val page: SemanticsMatcher,
        val back: BackDispatcher,
        val open: () -> Unit,
        val close: () -> Unit,
        val content: @Composable () -> Unit,
    )

    private fun archived(): Case {
        val chats = PreviewChatsComponent(PreviewChatsComponent.State.MutedArchive)
        return Case(
            under = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Chats"),
            page = hasContentDescriptionExactly("Back to chats"),
            back = chats.backHandler,
            open = chats::onArchivedClicked,
            close = { (chats.pageSlot.value.child?.instance as? ChatsComponent.Page.Archive)?.component?.onBackClicked() },
            content = { ChatsContent(chats) },
        )
    }

    private fun verify(): Case {
        val profile = PreviewProfileComponent()
        return Case(
            under = hasContentDescriptionExactly("Back"),
            page = hasContentDescriptionExactly("Close"),
            back = profile.backHandler,
            open = { profile.onActionClicked(ProfileComponent.ProfileAction.Verify) },
            close = { (profile.pageSlot.value.child?.instance as? ProfileComponent.Page.Verify)?.component?.onCloseClicked() },
            content = { ProfileContent(profile) },
        )
    }

    private fun members(): Case {
        val group = PreviewGroupComponent()
        return Case(
            under = hasContentDescriptionExactly("Back to chats"),
            page = hasContentDescription("Back to Camp B"),
            back = group.backHandler,
            open = group::onHeaderClicked,
            close = { (group.pageSlot.value.child?.instance as? GroupComponent.Page.Members)?.component?.onBackClicked() },
            content = { GroupContent(group) },
        )
    }

    @Test
    fun archivedSlidesInAndOut() = slides(archived())

    @Test
    fun verifySlidesInAndOut() = slides(verify())

    @Test
    fun membersSlideInAndOut() = slides(members())

    @Test
    fun archivedFollowsTheGesture() = followsGesture(archived())

    @Test
    fun verifyFollowsTheGesture() = followsGesture(verify())

    @Test
    fun membersFollowTheGesture() = followsGesture(members())

    @Test
    fun reduceMotionDoesNotSlideArchived() = run(archived(), reduceMotion = true) { case ->
        val under = x(case.under)
        case.open()
        frames(4)
        val opening = x(case.page)
        assertEquals(under, x(case.under))
        frames(60)
        assertEquals(x(case.page), opening)

        case.gesture(0.5f, this)
        assertEquals(opening, x(case.page))
        case.back.back()
        frames(60)
        assertEquals(0, count(case.page))
        assertEquals(under, x(case.under))
    }

    @Test
    fun onTwoPanesArchivedChangesAtOnce() = run(archived(), twoPanes = true) { case ->
        val under = x(case.under)
        case.open()
        frames(3)
        val opening = x(case.page)
        assertEquals(0, count(case.under))
        frames(60)
        assertEquals(x(case.page), opening)
        case.close()
        frames(3)
        assertEquals(under, x(case.under))
        assertEquals(0, count(case.page))
    }

    private fun slides(new: Case) = run(new) { case ->
        val under = x(case.under)
        case.open()
        frames(MID)
        val opening = x(case.page)
        assertTrue(x(case.under) < under, "the content under the page stays")
        frames(60)
        assertTrue(opening > x(case.page), "the page does not slide in")
        assertEquals(0, count(case.under))

        case.close()
        frames(MID)
        assertTrue(x(case.under) < under, "the content does not come back from the side")
        frames(60)
        assertEquals(under, x(case.under))
        assertEquals(0, count(case.page))
    }

    private fun followsGesture(new: Case) = run(new) { case ->
        val under = x(case.under)
        case.open()
        frames(60)
        val atRest = x(case.page)

        case.gesture(0.4f, this)
        assertEquals(atRest + 0.4f * width(), x(case.page), absoluteTolerance = 1f)
        case.back.cancelPredictiveBack()
        frames(60)
        assertEquals(atRest, x(case.page))
        assertEquals(0, count(case.under))

        case.gesture(0.5f, this)
        case.back.back()
        frames(60)
        assertEquals(0, count(case.page))
        assertEquals(under, x(case.under))
    }

    private fun Case.gesture(progress: Float, test: ComposeUiTest) {
        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = progress))
        test.frames(2)
    }

    private fun run(case: Case, reduceMotion: Boolean = false, twoPanes: Boolean = false, test: ComposeUiTest.(Case) -> Unit) =
        runComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                AppTheme(darkTheme = false, reduceMotion = reduceMotion) {
                    CompositionLocalProvider(LocalTwoPanes provides twoPanes, content = case.content)
                }
            }
            frames(60)
            test(case)
        }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    private fun ComposeUiTest.x(node: SemanticsMatcher): Float = onNode(node).fetchSemanticsNode().positionInRoot.x

    private fun ComposeUiTest.count(node: SemanticsMatcher): Int = onAllNodes(node).fetchSemanticsNodes().size

    private fun ComposeUiTest.width(): Int = onRoot().fetchSemanticsNode().size.width

    private companion object {
        const val MID = 5
    }
}
