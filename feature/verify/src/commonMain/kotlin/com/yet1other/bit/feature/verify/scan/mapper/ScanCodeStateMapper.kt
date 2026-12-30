package com.yet1other.bit.feature.verify.scan.mapper

import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore
import com.yet1other.bit.feature.verify.scan.store.ScanCodeStore.Step
import com.yet1other.bit.feature.verify.toVerify

internal fun ScanCodeStore.State.toModel() =
    ScanCodeComponent.Model(
        peer = peer?.toVerify(),
        step =
            when (step) {
                Step.Scan -> ScanCodeComponent.Step.Scan(camera)
                is Step.Waiting -> ScanCodeComponent.Step.Waiting(step.checkCode?.groups)
                is Step.Result -> ScanCodeComponent.Step.Result(step.result)
            },
    )
