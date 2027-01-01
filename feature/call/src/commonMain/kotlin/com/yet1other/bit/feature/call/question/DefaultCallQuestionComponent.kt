package com.yet1other.bit.feature.call.question

internal class DefaultCallQuestionComponent(
    override val question: CallQuestion,
    private val onConfirmed: () -> Unit,
    private val onClosed: () -> Unit,
    private val onOther: () -> Unit = onClosed,
) : CallQuestionComponent {

    override fun onConfirmClicked() = onConfirmed()

    override fun onOtherClicked() = onOther()

    override fun onDismissed() = onClosed()
}
