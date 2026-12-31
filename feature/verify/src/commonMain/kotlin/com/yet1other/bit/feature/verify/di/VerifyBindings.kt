package com.yet1other.bit.feature.verify.di

import com.yet1other.bit.feature.verify.main.ConfirmCodeComponent
import com.yet1other.bit.feature.verify.main.DefaultConfirmCodeComponentFactory
import com.yet1other.bit.feature.verify.scan.DefaultScanCodeComponentFactory
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class VerifyBindings {
    @Binds
    internal abstract val DefaultConfirmCodeComponentFactory.bindConfirmCodeComponentFactory:
        ConfirmCodeComponent.Factory

    @Binds internal abstract val DefaultScanCodeComponentFactory.bindScanCodeComponentFactory: ScanCodeComponent.Factory
}
