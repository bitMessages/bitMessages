package com.yet1other.bit.feature.tab.settings.page.profile

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.tab.settings.FakeIdentity
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.NotSaved
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.Output
import com.yet1other.bit.feature.tab.settings.page.profile.store.EditProfileStoreFactory
import com.yet1other.bit.feature.tab.settings.page.qr.PreviewQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class EditProfileComponentTest {

    private val identity = FakeIdentity("Alex")
    private val old = identity.me.avatar
    private val drawn = Avatar.Emoji(index = 5, color = 27)
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()

    private var pickerStart: AvatarPickerComponent.Start? = null
    private var pickerSays: (AvatarPickerComponent.Output) -> Unit = {}
    private var qrSays: (QrCodeComponent.Output) -> Unit = {}

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun page(
        stateKeeper: StateKeeperDispatcher = StateKeeperDispatcher(),
        repository: IdentityRepository = identity,
    ): EditProfileComponent =
        DefaultEditProfileComponentFactory(
            EditProfileStoreFactory(DefaultStoreFactory(), repository),
            { _, start, onOutput ->
                pickerStart = start
                pickerSays = onOutput
                PreviewAvatarPickerComponent()
            },
            { _, _, onOutput ->
                qrSays = onOutput
                PreviewQrCodeComponent()
            },
        )(DefaultComponentContext(lifecycle, stateKeeper, backHandler = back)) {
            outputs += it
        }

    private fun EditProfileComponent.now() = model.value

    private fun EditProfileComponent.draw() {
        onAvatarClicked()
        pickerSays(AvatarPickerComponent.Output.Chosen(drawn))
    }

    @Test
    fun itOpensWithWhatIsStoredAndNothingToSave() {
        val model = page().now()
        assertEquals("Alex", model.name)
        assertEquals(old, model.avatar)
        assertEquals("3F2A", model.code)
        assertNull(model.error)
        assertFalse(model.canSave)
    }

    @Test
    fun theNameAndTheAvatarAreStoredTogetherBySave() {
        val page = page()
        page.draw()
        page.onNameChanged("Alex K")
        assertEquals(drawn, page.now().avatar)
        assertEquals("Alex", identity.me.nickname, "nothing is stored before Save")
        assertEquals(emptyList(), identity.stored)

        page.onSaveClicked()
        assertEquals("Alex K", identity.me.nickname)
        assertEquals(drawn, identity.me.avatar)
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    /** A default avatar that was never changed stays one. */
    @Test
    fun onlyWhatChangedIsWritten() {
        val page = page()
        page.onNameChanged("Sam")
        page.onSaveClicked()
        assertEquals(emptyList(), identity.stored)
    }

    @Test
    fun aNameThatCannotBeUsedSaysWhyAndIsNotSaved() {
        val page = page()
        for ((text, why) in listOf("   " to NicknameCheck.Empty, "C#" to NicknameCheck.HasNumberSign)) {
            page.onNameChanged(text)
            assertEquals(why, page.now().error)
            assertFalse(page.now().canSave)
            page.onSaveClicked()
        }
        assertEquals("Alex", identity.me.nickname)

        page.onNameChanged("Sam")
        assertNull(page.now().error)
        assertTrue(page.now().canSave)
    }

    /** An older build let "#" in: the page opens with a name it cannot save. */
    @Test
    fun anOldNameWithANumberSignSaysWhy() {
        val model = page(repository = FakeIdentity("C#")).now()
        assertEquals(NicknameCheck.HasNumberSign, model.error)
        assertFalse(model.canSave)
    }

    @Test
    fun aSpaceAtTheEndIsNoChange() {
        val page = page()
        page.onNameChanged("Alex ")
        assertFalse(page.now().canSave)
        page.onBackClicked()
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    @Test
    fun whatThePhoneCannotStoreStaysInThePageAndCanBeSavedAgain() {
        for (fails in listOf<(Boolean) -> Unit>({ identity.full = it }, { identity.refuses = it })) {
            val page = page()
            outputs.clear()
            page.onNameChanged(identity.me.nickname + "a")
            fails(true)
            page.onSaveClicked()
            assertEquals(NotSaved.Name, page.now().notSaved)
            assertEquals(identity.me.nickname + "a", page.now().name)
            assertTrue(page.now().canSave)
            assertEquals(emptyList(), outputs)

            fails(false)
            page.onSaveClicked()
            assertEquals(listOf<Output>(Output.Closed), outputs)
        }
    }

    /** Two writes: the card must not say that the old name is still in use when it is not. */
    @Test
    fun anAvatarThatFailsAfterTheNameIsNamedAndSavedAlone() {
        var refuses = true
        var renames = 0
        val repository =
            object : IdentityRepository by identity {
                override suspend fun rename(nickname: String) = identity.rename(nickname).also { renames++ }

                override suspend fun setAvatar(avatar: Avatar) = if (refuses) false else identity.setAvatar(avatar)
            }
        val page = page(repository = repository)
        page.draw()
        page.onNameChanged("Sam")
        page.onSaveClicked()
        assertEquals("Sam", identity.me.nickname)
        assertEquals(NotSaved.Avatar, page.now().notSaved)
        assertEquals(emptyList(), outputs)

        refuses = false
        page.onSaveClicked()
        assertEquals(drawn, identity.me.avatar)
        assertEquals(1, renames)
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    @Test
    fun aSecondTapWhileSavingAddsNothing() {
        val gate = CompletableDeferred<Unit>()
        var renames = 0
        val repository =
            object : IdentityRepository by identity {
                override suspend fun rename(nickname: String): Boolean {
                    renames++
                    gate.await()
                    return identity.rename(nickname)
                }
            }
        val page = page(repository = repository)
        page.onNameChanged("Sam")
        page.onSaveClicked()
        page.onSaveClicked()
        page.onNameChanged("Samo")
        page.onBackClicked()
        assertFalse(page.now().canSave)
        assertEquals("Sam", page.now().name)
        assertNull(page.dialogSlot.value.child)

        gate.complete(Unit)
        assertEquals(1, renames)
        assertEquals("Sam", identity.me.nickname)
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    /** The button of the page, the system's Back and the gesture (it ends in the same callback). */
    @Test
    fun backAsksOnlyWithChanges() {
        val page = page()
        assertFalse(back.isEnabled, "without changes Back belongs to the page itself")

        page.onNameChanged("Sam")
        for (leave in listOf<() -> Unit>(page::onBackClicked, { back.back() })) {
            leave()
            assertEquals(Dialog.DiscardChanges, page.dialogSlot.value.child?.instance)
            assertEquals(emptyList(), outputs)
            page.onDialogDismissed()
            assertNull(page.dialogSlot.value.child)
            assertEquals("Sam", page.now().name)
        }

        page.onBackClicked()
        page.onDiscardClicked()
        assertEquals(listOf<Output>(Output.Closed), outputs)
        assertEquals("Alex", identity.me.nickname)
    }

    @Test
    fun backClosesTheQuestionAndTheSheetBeforeItAsksAgain() {
        val page = page()
        page.onNameChanged("Sam")
        page.onAvatarClicked()
        back.back()
        assertNull(page.sheetSlot.value.child)
        assertNull(page.dialogSlot.value.child)

        back.back()
        assertEquals(Dialog.DiscardChanges, page.dialogSlot.value.child?.instance)
        back.back()
        assertNull(page.dialogSlot.value.child)
    }

    @Test
    fun thePickerStartsWithWhatThePageShows() {
        val page = page()
        page.onNameChanged("Sam")
        page.draw()
        page.onAvatarClicked()
        assertEquals(AvatarPickerComponent.Start("Sam", drawn, identity.me.keys.defaultAvatar), pickerStart)
        pickerSays(AvatarPickerComponent.Output.Dismissed)
        assertEquals(drawn, page.now().avatar)
    }

    @Test
    fun myCodeOpensOverThePageAndAChatLeavesIt() {
        val page = page()
        page.onMyQrCodeClicked()
        assertIs<EditProfileComponent.FullPage.QrCode>(page.pageSlot.value.child?.instance)
        qrSays(QrCodeComponent.Output.OpenChat(ChatId(7)))
        assertEquals(listOf(Output.OpeningQrCode, Output.OpenChat(ChatId(7))), outputs)
        qrSays(QrCodeComponent.Output.Back)
        assertNull(page.pageSlot.value.child)
    }

    @Test
    fun theChangesOutliveTheProcess() {
        val before = StateKeeperDispatcher()
        page(before).run {
            onNameChanged("Sam")
            draw()
        }
        val after = page(StateKeeperDispatcher(before.save())).now()
        assertEquals("Sam", after.name)
        assertEquals(drawn, after.avatar)
        assertTrue(after.canSave)
    }

    @Test
    fun aPasteIsCutAtTheByteLimitWithoutSplittingAnEmoji() {
        val page = page()
        // 27 bytes of Cyrillic, a space, then two 4-byte emoji: only the first fits in 32 bytes.
        page.onNameChanged("Мариам Беридзе \uD83D\uDE42\uD83D\uDE42")
        assertEquals("Мариам Беридзе \uD83D\uDE42", page.now().name)
        assertEquals(32, page.now().name.encodeToByteArray().size)
    }

    @Test
    fun theCounterShowsFromEightyPercentInCharactersOfTheLastKind() {
        val page = page()
        // 27 of 32 bytes; the last letter is Cyrillic (2 bytes), so 2 more fit. 26 bytes of Latin: 6 more fit.
        val lefts =
            mapOf(
                "Sam K." to null,
                "Мариам Беридзе" to 2,
                "Мариам Беридзе \uD83D\uDE42" to 0,
                "abcdefghijklmnopqrstuvwxyz" to 6,
            )
        for ((text, left) in lefts) {
            page.onNameChanged(text)
            assertEquals(left, page.now().left, text)
        }
    }
}
