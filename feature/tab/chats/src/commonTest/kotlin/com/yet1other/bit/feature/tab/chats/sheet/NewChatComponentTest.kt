package com.yet1other.bit.feature.tab.chats.sheet

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.name.PreviewGroupNameComponent
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.people.PreviewGroupPeopleComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.sheet.newchat.DefaultNewChatComponentFactory
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Step
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.PreviewNewMessageComponent
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class NewChatComponentTest {

    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()
    private var keeper = StateKeeperDispatcher()

    private lateinit var message: (NewMessageComponent.Output) -> Unit
    private lateinit var people: (GroupPeopleComponent.Output) -> Unit
    private lateinit var name: (GroupNameComponent.Output) -> Unit
    private lateinit var avatar: (AvatarPickerComponent.Output) -> Unit
    private lateinit var scan: (ScanCodeComponent.Output) -> Unit

    /** The step takes Back and Close and does nothing yet. */
    private var holdsName = false

    /** What each step was made with. */
    private val made = mutableListOf<String>()
    private var starts = mutableListOf<AvatarPickerComponent.Start>()

    private val lifecycle = LifecycleRegistry()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun sheet(before: StateKeeperDispatcher? = null): NewChatComponent {
        keeper = StateKeeperDispatcher(before?.save())
        return DefaultNewChatComponentFactory(
            message = { _, _, onOutput ->
                message = onOutput
                PreviewNewMessageComponent()
            },
            people = { _, group, chosen, onOutput ->
                made += "people $group ${chosen.map { it.code }}"
                people = onOutput
                PreviewGroupPeopleComponent()
            },
            name = { _, chosen, text, picture, onOutput ->
                made += "name ${chosen.map { it.code }} $text $picture"
                name = onOutput
                PreviewGroupNameComponent(text, onOutput = { if (!holdsName) onOutput(it) })
            },
            avatarPicker = { _, start, onOutput ->
                starts += start
                avatar = onOutput
                PreviewAvatarPickerComponent()
            },
            scan = { _, _, onOutput ->
                scan = onOutput
                PreviewScanCodeComponent()
            },
            randomAvatar = { FIRST },
        )(DefaultComponentContext(lifecycle, keeper, backHandler = back), MutableValue(Bluetooth.On)) {
            outputs += it
        }
    }

    private fun NewChatComponent.steps() = stack.value.items.map { it.instance::class.simpleName }

    private fun toAvatar() {
        message(NewMessageComponent.Output.NewGroup)
        people(GroupPeopleComponent.Output.ChosenChanged(setOf(SAM)))
        people(GroupPeopleComponent.Output.Next)
        name(GroupNameComponent.Output.NameChanged("Camp B"))
        name(GroupNameComponent.Output.ChooseAvatar)
    }

    @Test
    fun backGoesOneStepAndTheFirstStepLeavesItToTheSheet() {
        val sheet = sheet()
        toAvatar()
        assertEquals(listOf<String?>("Message", "People", "Name", "Avatar"), sheet.steps())
        assertTrue(back.back())
        assertEquals(listOf<String?>("Message", "People", "Name"), sheet.steps())
        sheet.onBackClicked()
        assertEquals(listOf<String?>("Message", "People"), sheet.steps())
        people(GroupPeopleComponent.Output.Closed)
        assertEquals(listOf<String?>("Message"), sheet.steps())
        assertEquals(false, back.back())
        assertEquals(emptyList(), outputs)
        sheet.onBackClicked()
        assertEquals(listOf<Output>(Output.Close), outputs)
    }

    /** The leaving step stands there for a moment longer. */
    @Test
    fun aSecondTapOnTheArrowDoesNotGoTwoSteps() {
        val sheet = sheet()
        toAvatar()
        repeat(2) { avatar(AvatarPickerComponent.Output.Dismissed) }
        assertEquals(listOf<String?>("Message", "People", "Name"), sheet.steps())
        repeat(2) { name(GroupNameComponent.Output.Back) }
        assertEquals(listOf<String?>("Message", "People"), sheet.steps())
        repeat(2) { people(GroupPeopleComponent.Output.Closed) }
        assertEquals(listOf<String?>("Message"), sheet.steps())
    }

    @Test
    fun theCameraIsOneStepAndBothVerifiedOpensTheChat() {
        val sheet = sheet()
        message(NewMessageComponent.Output.ScanCode)
        assertEquals(listOf<String?>("Message", "Scan"), sheet.steps())
        assertTrue(back.back())
        assertEquals(listOf<String?>("Message"), sheet.steps())
        message(NewMessageComponent.Output.ScanCode)
        scan(ScanCodeComponent.Output.Back)
        assertEquals(listOf<String?>("Message"), sheet.steps())
        message(NewMessageComponent.Output.ScanCode)
        assertEquals(listOf<String?>("Message", "Scan"), sheet(before = keeper).steps())
        scan(ScanCodeComponent.Output.OpenChat(ChatId(7)))
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(7))), outputs)
    }

    /** The scrim and a drag down. */
    @Test
    fun closeEndsItFromEveryStep() {
        val sheet = sheet()
        toAvatar()
        sheet.onCloseClicked()
        assertEquals(listOf<Output>(Output.Close), outputs)
    }

    /** It knows whether the group is being made. */
    @Test
    fun theLastStepDecidesAboutBackAndClose() {
        val sheet = sheet()
        toAvatar()
        avatar(AvatarPickerComponent.Output.Dismissed)
        holdsName = true
        sheet.onBackClicked()
        sheet.onCloseClicked()
        assertEquals(listOf<String?>("Message", "People", "Name"), sheet.steps())
        assertEquals(emptyList(), outputs)
        name(GroupNameComponent.Output.NotMade)
        assertEquals(listOf<Output>(Output.NotSaved), outputs)
        holdsName = false
        sheet.onCloseClicked()
        assertEquals(listOf(Output.NotSaved, Output.Close), outputs)
    }

    @Test
    fun whatWasChosenStaysOnTheWayBackToTheFirstStep() {
        val sheet = sheet()
        toAvatar()
        avatar(AvatarPickerComponent.Output.Chosen(CHOSEN))
        val step = sheet.stack.value.active.instance as Step.Name
        assertEquals(CHOSEN, step.component.model.value.avatar)
        repeat(2) { sheet.onBackClicked() }
        message(NewMessageComponent.Output.NewGroup)
        people(GroupPeopleComponent.Output.Next)
        assertEquals("people null [7C41]", made[made.size - 2])
        assertEquals("name [7C41] Camp B $CHOSEN", made.last())
    }

    @Test
    fun itOutlivesTheProcessOnTheSameStep() {
        sheet()
        toAvatar()
        avatar(AvatarPickerComponent.Output.Chosen(CHOSEN))
        name(GroupNameComponent.Output.ChooseAvatar)
        val again = sheet(before = keeper)
        assertEquals(listOf<String?>("Message", "People", "Name", "Avatar"), again.steps())
        assertEquals(
            AvatarPickerComponent.Start("Camp B", CHOSEN, default = FIRST, AvatarPickerComponent.Owner.NewGroup),
            starts.last(),
        )
        assertTrue("name [7C41] Camp B $CHOSEN" in made.takeLast(2))
    }

    @Test
    fun aPersonAndTheNewGroupOpenTheirChat() {
        sheet()
        message(NewMessageComponent.Output.OpenChat(ChatId(4)))
        message(NewMessageComponent.Output.FixBluetooth)
        toAvatar()
        avatar(AvatarPickerComponent.Output.Dismissed)
        name(GroupNameComponent.Output.Created(ChatId(9)))
        assertEquals(listOf(Output.OpenChat(ChatId(4)), Output.FixBluetooth, Output.OpenChat(ChatId(9))), outputs)
    }

    private companion object {
        val SAM = PeerId(0x7C41L shl 48)
        val FIRST = Avatar.Shape(1, 2)
        val CHOSEN = Avatar.Emoji(5, 6)
    }
}
