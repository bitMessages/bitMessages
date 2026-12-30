package com.yet1other.bit.ui.screens.groups

import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.groups.person.SeenTime
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.people_seen
import com.yet1other.bit.resources.reach_nearby
import com.yet1other.bit.resources.reach_not_nearby
import com.yet1other.bit.ui.screens.tab.main.dateText
import com.yet1other.bit.ui.screens.tab.main.weekdayText
import org.jetbrains.compose.resources.stringResource

/** "Nearby", "Seen 13:05", "Not nearby". */
@Composable
internal fun PersonReach.text(): String =
    when (this) {
        PersonReach.Nearby -> stringResource(Res.string.reach_nearby)
        is PersonReach.Seen ->
            at?.let { stringResource(Res.string.people_seen, it.text()) } ?: stringResource(Res.string.reach_not_nearby)
    }

@Composable
private fun SeenTime.text(): String =
    when (this) {
        is SeenTime.Today -> clock
        is SeenTime.ThisWeek -> weekdayText(day)
        is SeenTime.Earlier -> dateText(date)
    }
