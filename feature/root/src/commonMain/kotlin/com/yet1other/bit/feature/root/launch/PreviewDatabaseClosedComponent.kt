package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Model
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why

/** For previews and UI tests. */
class PreviewDatabaseClosedComponent(why: Why, trying: Boolean = false) : DatabaseClosedComponent {
    override val model: Value<Model> = MutableValue(Model(why, trying))

    override fun onTryAgainClicked() = Unit

    override fun onEraseClicked() = Unit
}
