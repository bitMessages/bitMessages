package com.yet1other.bit.ui.screens.tab.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_date
import com.yet1other.bit.resources.home_months
import com.yet1other.bit.resources.home_weekdays
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/**
 * The tab screens have no visible title (design: Home, People, Outbox). This draws nothing; a screen reader reads
 * [text] first as a heading and announces it as the pane title when the tab is shown.
 */
@Composable
internal fun TabHeading(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.size(1.dp).semantics {
            heading()
            contentDescription = text
            paneTitle = text
            traversalIndex = -1f
        },
    )
}

/** "Mon" for a time this week (rows, "Seen Mon"). */
@Composable internal fun weekdayText(day: DayOfWeek): String = stringArrayResource(Res.array.home_weekdays)[day.ordinal]

/** "Mar 3" for an earlier time. */
@Composable
internal fun dateText(date: LocalDate): String =
    stringResource(Res.string.home_date, date.day, stringArrayResource(Res.array.home_months)[date.month.ordinal])
