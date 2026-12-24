package com.yet1other.bit.feature.tab.settings.dialog.nickname.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.tab.settings.dialog.nickname.mapper.toModel
import com.yet1other.bit.domain.identity.IdentityKeysView
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.domain.peer.Avatar
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class EditNicknameStoreTest {

    private val renamed = mutableListOf<String>()
    private var renameSucceeds = true
    private var full = false

    private val identity = object : IdentityRepository {
        override val state = MutableStateFlow<IdentityState>(IdentityState.Loading)
        override suspend fun prepare(): IdentityKeysView? = null
        override suspend fun finish(nickname: String, avatar: Avatar?) = true
        override suspend fun rename(nickname: String): Boolean {
            renamed += nickname
            if (full) throw NotStoredException(IllegalStateException())
            return renameSucceeds
        }
        override suspend fun setAvatar(avatar: Avatar) = true
    }

    private val dispatcher = UnconfinedTestDispatcher()

    private fun store() = EditNicknameStoreFactory(DefaultStoreFactory(), identity).create("Ruslan")

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun startsWithTheCurrentNickname() {
        assertEquals(EditNicknameStore.State("Ruslan"), store().state)
    }

    @Test
    fun aBlankNicknameIsAnErrorUntilTheTextChanges() {
        val store = store()
        store.accept(EditNicknameStore.Intent.ChangeText("   "))
        store.accept(EditNicknameStore.Intent.Save)

        assertEquals(EditNicknameStore.State("   ", error = NicknameCheck.Empty), store.state)
        assertEquals(emptyList(), renamed)

        store.accept(EditNicknameStore.Intent.ChangeText("Sam"))
        assertEquals(EditNicknameStore.State("Sam", error = null), store.state)
    }

    /** An older build let "#" in, so the dialog can open with a name it cannot save. */
    @Test
    fun anOldNicknameWithANumberSignIsNotSavedAndSaysWhy() {
        val store = EditNicknameStoreFactory(DefaultStoreFactory(), identity).create("C#")
        store.accept(EditNicknameStore.Intent.Save)

        assertEquals(NicknameCheck.HasNumberSign, store.state.toModel().error)
        assertEquals(emptyList(), renamed)
    }

    @Test
    fun aValidNicknameIsStoredAndSaved() {
        val store = store()
        val labels = mutableListOf<EditNicknameStore.Label>()
        store.labels.onEach { labels += it }.launchIn(TestScope(dispatcher))

        store.accept(EditNicknameStore.Intent.ChangeText("Sam"))
        store.accept(EditNicknameStore.Intent.Save)

        assertEquals(listOf("Sam"), renamed)
        assertEquals(listOf<EditNicknameStore.Label>(EditNicknameStore.Label.Saved), labels)
    }

    @Test
    fun aFailedRenameKeepsTheDialog() {
        renameSucceeds = false
        val store = store()
        val labels = mutableListOf<EditNicknameStore.Label>()
        store.labels.onEach { labels += it }.launchIn(TestScope(dispatcher))

        store.accept(EditNicknameStore.Intent.Save)

        assertEquals(listOf("Ruslan"), renamed)
        assertEquals(emptyList(), labels)
        assertTrue(store.state.toModel().notSaved)
    }

    @Test
    fun aPasteIsCutAtTheByteLimitWithoutSplittingAnEmoji() {
        val store = store()
        // 27 bytes of Cyrillic, a space, then two 4-byte emoji: only the first fits in 32 bytes.
        store.accept(EditNicknameStore.Intent.ChangeText("Мариам Беридзе \uD83D\uDE42\uD83D\uDE42"))

        assertEquals("Мариам Беридзе \uD83D\uDE42", store.state.text)
        assertEquals(32, store.state.text.encodeToByteArray().size)
    }

    @Test
    fun theCounterShowsFromEightyPercentInCharactersOfTheLastKind() {
        val store = store()
        store.accept(EditNicknameStore.Intent.ChangeText("Sam K."))
        assertNull(store.state.toModel().left)

        // 27 of 32 bytes; the last letter is Cyrillic (2 bytes), so 2 more fit.
        store.accept(EditNicknameStore.Intent.ChangeText("Мариам Беридзе"))
        assertEquals(2, store.state.toModel().left)

        store.accept(EditNicknameStore.Intent.ChangeText("Мариам Беридзе \uD83D\uDE42"))
        assertEquals(0, store.state.toModel().left)

        // 26 bytes of Latin: 6 more fit.
        store.accept(EditNicknameStore.Intent.ChangeText("abcdefghijklmnopqrstuvwxyz"))
        assertEquals(6, store.state.toModel().left)
    }

    @Test
    fun aNicknameThePhoneCannotStoreStaysInTheFieldAndCanBeSavedAgain() {
        full = true
        val store = store()
        val labels = mutableListOf<EditNicknameStore.Label>()
        store.labels.onEach { labels += it }.launchIn(TestScope(dispatcher))
        store.accept(EditNicknameStore.Intent.ChangeText("Sam"))

        store.accept(EditNicknameStore.Intent.Save)
        assertEquals(EditNicknameStore.State("Sam", notSaved = true), store.state)
        assertEquals(emptyList(), labels, "the dialog stays")

        full = false
        store.accept(EditNicknameStore.Intent.Save)
        assertEquals(listOf<EditNicknameStore.Label>(EditNicknameStore.Label.Saved), labels)

        store.accept(EditNicknameStore.Intent.ChangeText("Samo"))
        assertFalse(store.state.notSaved)
    }
}
