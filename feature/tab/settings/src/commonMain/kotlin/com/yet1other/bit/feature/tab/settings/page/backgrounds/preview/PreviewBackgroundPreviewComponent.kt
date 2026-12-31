package com.yet1other.bit.feature.tab.settings.page.backgrounds.preview

import com.yet1other.bit.domain.settings.model.ChatBackground

/** For Compose previews and UI tests. */
class PreviewBackgroundPreviewComponent(
    override val background: ChatBackground = ChatBackground.Aurora,
) : BackgroundPreviewComponent {
    override fun onSetClicked() = Unit

    override fun onCancelClicked() = Unit
}
