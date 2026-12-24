package com.yet1other.bit.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag

/** Where the pages of a test are, also a closed one on its way out, which has no semantics any more. */
internal class PagePlaces {
    private val coordinates = mutableMapOf<String, LayoutCoordinates>()

    fun page(name: String): Modifier = Modifier.testTag(name).onGloballyPositioned { coordinates[name] = it }

    fun isShown(name: String): Boolean = coordinates[name]?.isAttached == true

    fun x(name: String): Float = coordinates.getValue(name).positionInRoot().x
}
