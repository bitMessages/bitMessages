package com.yet1other.bit.feature.call.start

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.question.PreviewCallQuestionComponent

/** For Compose previews and UI tests. */
class PreviewStartCallComponent(question: CallQuestion) : StartCallComponent {

    override val questionSlot: Value<ChildSlot<*, CallQuestionComponent>> =
        MutableValue(ChildSlot(Child.Created(Unit, PreviewCallQuestionComponent(question))))
}
