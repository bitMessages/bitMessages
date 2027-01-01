package com.yet1other.bit.ui.screens.call.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.call.group.GroupCallComponent.Person
import kotlinx.coroutines.flow.StateFlow

/** A tile for each of [people]: they share the whole room, and an odd last one is as wide as all. */
@Composable
internal fun GroupCallTiles(
    people: List<Person>,
    /** The [Person.place] of everybody who speaks. */
    speaking: StateFlow<Set<Int>>,
    /** The microphone of this phone. */
    muted: Boolean,
    modifier: Modifier = Modifier,
) {
    val speakers by speaking.collectAsState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = tileColumns(people.size, isWide = maxWidth > maxHeight)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Gap)) {
            people.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    row.forEach { person ->
                        key(person.place) {
                            GroupCallTile(
                                person,
                                speaking = person.place in speakers,
                                muted = person.isYou && muted,
                                Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One under another up to two people, then two columns; on a wide screen at most two rows. */
internal fun tileColumns(people: Int, isWide: Boolean): Int =
    when {
        isWide && people <= WIDE_ROW -> people.coerceAtLeast(1)
        isWide -> (people + 1) / 2
        people <= 2 -> 1
        else -> 2
    }

private val Gap = 8.dp
private const val WIDE_ROW = 3
