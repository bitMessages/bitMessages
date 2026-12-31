package com.yet1other.bit.feature.tab.chats.sheet

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.PeopleRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.Person
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.DefaultNewMessageComponentFactory
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Empty
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.store.NewMessageStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class NewMessageComponentTest {

    private val everybody = MutableStateFlow<List<Person>>(emptyList())
    private val people =
        object : PeopleRepository {
            override val people = everybody
        }
    private val bluetooth = MutableValue(Bluetooth.On)
    private val outputs = mutableListOf<Output>()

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

    private fun step() =
        DefaultNewMessageComponentFactory(NewMessageStoreFactory(DefaultStoreFactory(), people))(
            DefaultComponentContext(lifecycle),
            bluetooth,
        ) {
            outputs += it
        }

    private fun person(
        code: Long,
        name: String,
        verified: Boolean = true,
        near: Boolean = false,
        blocked: Boolean = false,
    ) =
        Person(
            Peer(
                PeerId(code shl 48),
                name,
                Avatar.Letter(0),
                verified,
                favorite = false,
                blocked,
                lastSeen = null,
                known = true,
            ),
            ChatId(code),
            near,
        )

    private fun NewMessageComponent.names() =
        model.value.run { verified.map { it.name.nickname } to inArea.map { it.name.nickname } }

    @Test
    fun verifiedPeopleThenTheAreaAndNobodyWhoIsBlocked() {
        everybody.value =
            listOf(
                person(1, "Zura", near = true),
                person(2, "Ana"),
                person(3, "Nino", verified = false, near = true),
                person(4, "Far", verified = false),
                person(5, "Bad", near = true, blocked = true),
            )
        val step = step()
        assertEquals(listOf<String?>("Zura", "Ana") to listOf<String?>("Nino"), step.names())
        assertNull(step.model.value.empty)

        everybody.value = everybody.value.map { it.copy(nearby = false) }
        assertEquals(listOf<String?>("Nino"), step.names().second, "the row stays while the sheet is open")
        assertEquals(PersonReach.Seen(null), step.model.value.inArea.single().reach)

        step.onPersonClicked(ChatId(3))
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(3))), outputs)
    }

    @Test
    fun withoutBluetoothNobodyIsNearAndTheNoteSaysWhy() {
        everybody.value = listOf(person(1, "Zura", near = true), person(3, "Nino", verified = false, near = true))
        bluetooth.value = Bluetooth.NotAllowed
        val step = step()
        assertEquals(listOf<String?>("Zura") to emptyList(), step.names())
        assertEquals(PersonReach.Seen(null), step.model.value.verified.single().reach)
        assertEquals(Bluetooth.NotAllowed, step.model.value.bluetooth)
        step.onBluetoothClicked()
        assertEquals(listOf<Output>(Output.FixBluetooth), outputs)

        everybody.value = emptyList()
        assertNull(step.model.value.empty, "the note is enough")
        step.onQueryChanged("a")
        assertNull(step.model.value.bluetooth)

        step.onQueryChanged("")
        bluetooth.value = Bluetooth.On
        assertEquals(Empty.NoOne, step.model.value.empty)
    }

    @Test
    fun aSearchTakesNewGroupAwayAndTheWayBackFindsEverybody() {
        everybody.value = listOf(person(0x7C41, "Sam"), person(2, "Ana"))
        val step = step()
        step.onQueryChanged("7c")
        assertEquals(listOf<String?>("Sam"), step.names().first)
        assertEquals(false, step.model.value.hasActions)
        step.onQueryChanged("nobody")
        assertEquals(Empty.NoResults, step.model.value.empty)

        step.onNewGroupClicked()
        assertEquals("", step.model.value.query)
        assertEquals(listOf<Output>(Output.NewGroup), outputs)
    }
}
