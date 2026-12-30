package com.yet1other.bit.domain.identity

/** The outcome of [Nickname.check]. */
sealed interface NicknameCheck {
    data class Valid(val nickname: String) : NicknameCheck

    data object Empty : NicknameCheck

    data object HasNumberSign : NicknameCheck

    data object TooLong : NicknameCheck
}
