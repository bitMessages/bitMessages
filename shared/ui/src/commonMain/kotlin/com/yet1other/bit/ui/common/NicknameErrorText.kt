package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.nickname_error_number_sign
import com.yet1other.bit.resources.nickname_error_too_long
import com.yet1other.bit.resources.ob_nickname_error
import org.jetbrains.compose.resources.stringResource

/** Why a nickname cannot be used, under its field. */
@Composable
internal fun nicknameErrorText(error: NicknameCheck): String =
    stringResource(
        when (error) {
            NicknameCheck.HasNumberSign -> Res.string.nickname_error_number_sign
            NicknameCheck.TooLong -> Res.string.nickname_error_too_long
            NicknameCheck.Empty,
            is NicknameCheck.Valid -> Res.string.ob_nickname_error
        },
    )
