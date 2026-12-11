package com.duro.kukie.cluster.presentation.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern

/** CloudShell 이 `aws sts get-caller-identity` 로 읽은 자기 계정 번호. */
data class CompleteAwsInstallRequest(
    @field:NotNull(message = "accountId 가 필요합니다.")
    @field:Pattern(regexp = "^\\d{12}$", message = "accountId 는 12자리 숫자여야 합니다.")
    val accountId: String?,
)
