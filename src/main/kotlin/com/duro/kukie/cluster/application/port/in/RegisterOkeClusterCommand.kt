package com.duro.kukie.cluster.application.port.`in`

import java.util.UUID

data class RegisterOkeClusterCommand(
    val userId: UUID,
    val connectionId: UUID,
    val region: String,
    val clusterId: String,
    val namespace: String,
    val name: String,
)
