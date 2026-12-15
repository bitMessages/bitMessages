package com.yet1other.bit.ui.screens.assistant

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.assistant.AnswerLength
import com.yet1other.bit.domain.assistant.AnswerStyle
import com.yet1other.bit.domain.assistant.AssistantError
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.domain.assistant.UnavailableReason
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.assistant_error_background
import com.yet1other.bit.resources.assistant_error_busy
import com.yet1other.bit.resources.assistant_error_other
import com.yet1other.bit.resources.assistant_error_quota
import com.yet1other.bit.resources.assistant_error_too_long
import com.yet1other.bit.resources.assistant_error_unavailable
import com.yet1other.bit.resources.assistant_length_long
import com.yet1other.bit.resources.assistant_length_medium
import com.yet1other.bit.resources.assistant_length_short
import com.yet1other.bit.resources.assistant_model_apple
import com.yet1other.bit.resources.assistant_model_gemini
import com.yet1other.bit.resources.assistant_model_none
import com.yet1other.bit.resources.assistant_space_body
import com.yet1other.bit.resources.assistant_space_title
import com.yet1other.bit.resources.assistant_style_balanced
import com.yet1other.bit.resources.assistant_style_creative
import com.yet1other.bit.resources.assistant_style_precise
import com.yet1other.bit.resources.assistant_tool_done_check_spelling
import com.yet1other.bit.resources.assistant_tool_done_friendlier
import com.yet1other.bit.resources.assistant_tool_done_make_shorter
import com.yet1other.bit.resources.assistant_tool_done_more_formal
import com.yet1other.bit.resources.assistant_tool_done_simpler
import com.yet1other.bit.resources.assistant_tool_done_summarise
import com.yet1other.bit.resources.assistant_tool_done_translate
import com.yet1other.bit.resources.assistant_turned_off_body
import com.yet1other.bit.resources.assistant_turned_off_title
import com.yet1other.bit.resources.assistant_unavailable_body
import com.yet1other.bit.resources.assistant_unavailable_title
import com.yet1other.bit.resources.assistant_unknown_body
import com.yet1other.bit.resources.assistant_unknown_title
import com.yet1other.bit.resources.assistant_update_body
import com.yet1other.bit.resources.assistant_update_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** "Gemini Nano", "Apple Intelligence", or "Built-in model" on a phone without one. Product names: not translated. */
@Composable
internal fun modelName(model: BuiltInModel?): String = stringResource(
    when (model) {
        BuiltInModel.AppleIntelligence -> Res.string.assistant_model_apple
        BuiltInModel.GeminiNano -> Res.string.assistant_model_gemini
        null -> Res.string.assistant_model_none
    },
)

internal val AnswerStyle.label: StringResource
    get() = when (this) {
        AnswerStyle.Precise -> Res.string.assistant_style_precise
        AnswerStyle.Balanced -> Res.string.assistant_style_balanced
        AnswerStyle.Creative -> Res.string.assistant_style_creative
    }

internal val AnswerLength.label: StringResource
    get() = when (this) {
        AnswerLength.Short -> Res.string.assistant_length_short
        AnswerLength.Medium -> Res.string.assistant_length_medium
        AnswerLength.Long -> Res.string.assistant_length_long
    }

/** What an answer made by [this] tool is labelled with: "Summary", "Translation"… */
internal val ReplyTool.doneLabel: StringResource
    get() = when (this) {
        ReplyTool.Summarise -> Res.string.assistant_tool_done_summarise
        ReplyTool.MakeShorter -> Res.string.assistant_tool_done_make_shorter
        ReplyTool.Translate -> Res.string.assistant_tool_done_translate
        ReplyTool.CheckSpelling -> Res.string.assistant_tool_done_check_spelling
        ReplyTool.RewriteFriendlier -> Res.string.assistant_tool_done_friendlier
        ReplyTool.RewriteMoreFormal -> Res.string.assistant_tool_done_more_formal
        ReplyTool.RewriteSimpler -> Res.string.assistant_tool_done_simpler
    }

internal val AssistantError.text: StringResource
    get() = when (this) {
        AssistantError.Busy -> Res.string.assistant_error_busy
        AssistantError.Quota -> Res.string.assistant_error_quota
        AssistantError.Background -> Res.string.assistant_error_background
        AssistantError.TooLong -> Res.string.assistant_error_too_long
        AssistantError.Unavailable -> Res.string.assistant_error_unavailable
        AssistantError.Other -> Res.string.assistant_error_other
    }

/** The title and body of the screen shown when the phone's model can't answer. */
internal val UnavailableReason.texts: Pair<StringResource, StringResource>
    get() = when (this) {
        UnavailableReason.NotOnThisPhone -> Res.string.assistant_unavailable_title to Res.string.assistant_unavailable_body
        UnavailableReason.TurnedOffInSystem -> Res.string.assistant_turned_off_title to Res.string.assistant_turned_off_body
        UnavailableReason.NeedsSystemUpdate -> Res.string.assistant_update_title to Res.string.assistant_update_body
        UnavailableReason.NotEnoughSpace -> Res.string.assistant_space_title to Res.string.assistant_space_body
        UnavailableReason.Unknown -> Res.string.assistant_unknown_title to Res.string.assistant_unknown_body
    }
