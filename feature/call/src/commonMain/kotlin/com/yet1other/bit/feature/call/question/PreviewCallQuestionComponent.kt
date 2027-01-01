package com.yet1other.bit.feature.call.question

/** For Compose previews and UI tests. */
class PreviewCallQuestionComponent(override val question: CallQuestion) : CallQuestionComponent {

    override fun onConfirmClicked() = Unit

    override fun onOtherClicked() = Unit

    override fun onDismissed() = Unit
}
