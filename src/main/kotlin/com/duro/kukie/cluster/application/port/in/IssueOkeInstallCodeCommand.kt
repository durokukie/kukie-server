package com.duro.kukie.cluster.application.port.`in`

import com.duro.kukie.cluster.domain.OkeInstallOptions
import java.util.UUID

data class IssueOkeInstallCodeCommand(
    val userId: UUID,
    val teamId: UUID,
    val options: OkeInstallOptions,
)
