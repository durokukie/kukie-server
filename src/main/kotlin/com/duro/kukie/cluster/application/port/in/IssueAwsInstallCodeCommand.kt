package com.duro.kukie.cluster.application.port.`in`

import com.duro.kukie.cluster.domain.AwsStackOptions
import java.util.UUID

data class IssueAwsInstallCodeCommand(
    val userId: UUID,
    val connectionId: UUID,
    val options: AwsStackOptions,
)
