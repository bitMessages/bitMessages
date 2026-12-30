package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent
import com.yet1other.bit.feature.onboarding.PreviewOnboardingComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.PreviewArchiveComponent
import com.yet1other.bit.feature.tab.settings.main.PreviewSettingsComponent
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent
import com.yet1other.bit.feature.tab.settings.page.appearance.AppearanceComponent
import com.yet1other.bit.feature.tab.settings.page.appearance.PreviewAppearanceComponent
import com.yet1other.bit.feature.tab.settings.page.backgrounds.ChatBackgroundsComponent
import com.yet1other.bit.feature.tab.settings.page.backgrounds.PreviewChatBackgroundsComponent
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.PreviewDataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.NotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.notifications.PreviewNotificationsComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PreviewPrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.PreviewVerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.VerifiedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.profile.PreviewEditProfileComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.ui.screens.chat.main.ChatContent
import com.yet1other.bit.ui.screens.onboarding.OnboardingContent
import com.yet1other.bit.ui.screens.tab.chats.main.ChatsContent
import com.yet1other.bit.ui.screens.tab.chats.page.archive.ArchiveContent
import com.yet1other.bit.ui.screens.tab.settings.main.SettingsContent
import com.yet1other.bit.ui.screens.tab.settings.page.appearance.AppearanceContent
import com.yet1other.bit.ui.screens.tab.settings.page.backgrounds.ChatBackgroundsContent
import com.yet1other.bit.ui.screens.tab.settings.page.data.DataStorageContent
import com.yet1other.bit.ui.screens.tab.settings.page.notifications.NotificationsContent
import com.yet1other.bit.ui.screens.tab.settings.page.privacy.PrivacyContent
import com.yet1other.bit.ui.screens.tab.settings.page.privacy.verified.VerifiedPeersContent
import com.yet1other.bit.ui.screens.tab.settings.page.profile.EditProfileContent
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/** Every screen that stores something says "Not saved" when the phone could not. */
@OptIn(ExperimentalTestApi::class)
class NotSavedTest {

    private val words = runBlocking { getString(Res.string.common_not_saved) }

    /** With room for one, so the test need not wait for the screen on the thread the screen runs on. */
    private val failed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Nothing before the write fails, the words after it. */
    private fun check(content: @Composable () -> Unit) = runComposeUiTest {
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { content() } }
        waitForIdle()
        onAllNodesWithText(words).assertCountEquals(0)

        // Stopped, so the snackbar does not leave before the check.
        mainClock.autoAdvance = false
        assertTrue(failed.tryEmit(Unit))
        said()
    }

    private fun ComposeUiTest.said() {
        repeat(30) { mainClock.advanceTimeByFrame() }
        onNodeWithText(words).assertExists()
    }

    @Test
    fun theSettingsList() = check {
        SettingsContent(
            object : SettingsComponent by PreviewSettingsComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun privacy() = check {
        PrivacyContent(
            object : PrivacyComponent by PreviewPrivacyComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun verifiedPeople() = check {
        VerifiedPeersContent(
            object : VerifiedPeersComponent by PreviewVerifiedPeersComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun notifications() = check {
        NotificationsContent(
            object : NotificationsComponent by PreviewNotificationsComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun dataStorage() = check {
        DataStorageContent(
            object : DataStorageComponent by PreviewDataStorageComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun appearance() = check {
        AppearanceContent(
            object : AppearanceComponent by PreviewAppearanceComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun chatBackgrounds() = check {
        ChatBackgroundsContent(
            object : ChatBackgroundsComponent by PreviewChatBackgroundsComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun onboarding() = check {
        OnboardingContent(
            object : OnboardingComponent by PreviewOnboardingComponent(OnboardingComponent.Step.Identity) {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun chats() = check {
        ChatsContent(
            object : ChatsComponent by PreviewChatsComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun theArchive() = check {
        ArchiveContent(
            object : ArchiveComponent by PreviewArchiveComponent() {
                override val notSaved = failed
            },
        )
    }

    @Test
    fun aChat() = runComposeUiTest {
        val chat =
            object : ChatComponent by PreviewChatComponent() {
                override val notices: Flow<ChatComponent.Notice> = flowOf(ChatComponent.Notice.NotSaved)
            }
        mainClock.autoAdvance = false
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) } }
        said()
    }

    @Test
    fun aProfileKeepsTheText() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) {
                EditProfileContent(PreviewEditProfileComponent("Sam", notSaved = EditProfileComponent.NotSaved.Name))
            }
        }
        waitForIdle()
        onNodeWithText(words, useUnmergedTree = true).assertExists()
        // The line about the code has the name too.
        onNode(hasSetTextAction() and hasText("Sam")).assertExists()
    }
}
