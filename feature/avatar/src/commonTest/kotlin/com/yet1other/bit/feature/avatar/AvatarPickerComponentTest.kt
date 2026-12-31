package com.yet1other.bit.feature.avatar

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Kind
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Output
import com.yet1other.bit.feature.avatar.AvatarPickerComponent.Start
import com.yet1other.bit.feature.avatar.store.AvatarPickerStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class AvatarPickerComponentTest {

    private val fromKey = Avatar.Shape(index = 3, color = 9)
    private val outputs = mutableListOf<Output>()

    /** Counts up from a seed, so a test sees many different throws and always the same ones. */
    private var seed = 0
    private val randomBytes = RandomBytes { size -> ByteArray(size) { (seed++ * 37).toByte() } }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
    }

    @AfterTest
    fun tearDown() {
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun itStartsOnTheAvatarInUse() {
        val picker = picker(Avatar.Emoji(index = 70, color = 27))

        val model = picker.model.value
        assertEquals(Avatar.Emoji(index = 70, color = 27), model.avatar)
        assertEquals("Ruslan", model.nickname)
        assertEquals("R", model.initial)
        assertFalse(model.isDefault)
        assertTrue(picker(fromKey).model.value.isDefault)
    }

    @Test
    fun theColourStaysBetweenKindsAndEachKindKeepsItsPicture() {
        val picker = picker(fromKey)
        picker.onPictureClicked(40)
        picker.onColorClicked(21)

        picker.onKindClicked(Kind.Emoji)
        picker.onPictureClicked(12)
        assertEquals(Avatar.Emoji(index = 12, color = 21), picker.model.value.avatar)
        picker.onKindClicked(Kind.Letter)
        assertEquals(Avatar.Letter(color = 21), picker.model.value.avatar)

        picker.onKindClicked(Kind.Shape)
        assertEquals(Avatar.Shape(index = 40, color = 21), picker.model.value.avatar)
        picker.onKindClicked(Kind.Emoji)
        assertEquals(Avatar.Emoji(index = 12, color = 21), picker.model.value.avatar)
    }

    @Test
    fun shuffleKeepsTheKindAndAlwaysChangesThePictureAndTheColour() {
        val picker = picker(fromKey)
        listOf(Kind.Shape, Kind.Emoji, Kind.Letter).forEach { kind ->
            picker.onKindClicked(kind)
            repeat(500) {
                val before = picker.model.value.avatar
                picker.onShuffleClicked()
                val after = picker.model.value.avatar
                assertEquals(kind, after.kind)
                assertNotEquals(before.color, after.color)
                if (before is Avatar.Shape && after is Avatar.Shape) assertNotEquals(before.index, after.index)
                if (before is Avatar.Emoji && after is Avatar.Emoji) assertNotEquals(before.index, after.index)
            }
        }
    }

    /** The first and the last of each table can come out too. */
    @Test
    fun shuffleReachesTheWholeTable() {
        val shuffler = AvatarShuffler(randomBytes)
        var avatar: Avatar = fromKey
        val seen =
            List(20_000) {
                avatar = shuffler.shuffled(avatar)
                avatar as Avatar.Shape
            }

        assertEquals((0 until Avatar.SHAPES).toSet(), seen.map { it.index }.toSet())
        assertEquals((0 until Avatar.COLORS).toSet(), seen.map { it.color }.toSet())
    }

    /** New group starts on one of these. */
    @Test
    fun theFirstAvatarOfAGroupIsAnyShapeInAnyColour() {
        var state = 1
        val longPeriod = RandomBytes { size ->
            ByteArray(size) {
                state = state * 1_103_515_245 + 12_345
                (state ushr 16).toByte()
            }
        }
        val first: RandomAvatar = AvatarShuffler(longPeriod)
        val seen = List(20_000) { first() as Avatar.Shape }
        assertEquals((0 until Avatar.SHAPES).toSet(), seen.map { it.index }.toSet())
        assertEquals((0 until Avatar.COLORS).toSet(), seen.map { it.color }.toSet())
    }

    @Test
    fun useDefaultGoesBackToTheAvatarFromTheKey() {
        val picker = picker(Avatar.Letter(color = 1))

        picker.onUseDefaultClicked()

        assertEquals(fromKey, picker.model.value.avatar)
        assertTrue(picker.model.value.isDefault)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun onlySaveTellsTheChoice() {
        val picker = picker(fromKey)
        picker.onColorClicked(0)
        assertEquals(emptyList(), outputs)

        picker.onSaveClicked()
        picker.onDismissed()

        assertEquals(listOf(Output.Chosen(Avatar.Shape(index = 3, color = 0)), Output.Dismissed), outputs)
    }

    /** The parent keeps the start in its saved slot, so it has to survive the round trip. */
    @Test
    fun theStartIsSerializable() {
        listOf(Avatar.Shape(79, 27), Avatar.Emoji(0, 0), Avatar.Letter(16)).forEach { avatar ->
            val start = Start("Ruslan", avatar, default = fromKey)
            assertEquals(
                start,
                Json.decodeFromString(Start.serializer(), Json.encodeToString(Start.serializer(), start)),
            )
        }
    }

    private fun picker(avatar: Avatar): AvatarPickerComponent =
        DefaultAvatarPickerComponentFactory(
            AvatarPickerStoreFactory(DefaultStoreFactory(), AvatarShuffler(randomBytes)),
        )(
            DefaultComponentContext(LifecycleRegistry().apply { resume() }),
            Start("Ruslan", avatar, default = fromKey),
        ) {
            outputs += it
        }
}
