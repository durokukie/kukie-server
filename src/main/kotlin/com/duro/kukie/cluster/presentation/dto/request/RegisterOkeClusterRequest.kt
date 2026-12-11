package com.duro.kukie.cluster.presentation.dto.request

import com.duro.kukie.cluster.application.port.`in`.RegisterOkeClusterCommand
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.UUID

data class RegisterOkeClusterRequest(
    @field:NotBlank
    val region: String,

    @field:Size(max = 255)
    @field:Pattern(regexp = "^ocid1\\.cluster\\.oc1\\.[a-z0-9-]*\\.[a-z0-9]{20,100}$", message = "OKE 클러스터 OCID 가 아닙니다.")
    val clusterId: String,

    @field:NotBlank
    val namespace: String,

    @field:NotBlank
    @field:Size(max = 100)
    val name: String,
) {
    fun toCommand(userId: UUID, connectionId: UUID) = RegisterOkeClusterCommand(
        userId = userId,
        connectionId = connectionId,
        region = region.trim(),
        clusterId = clusterId,
        namespace = namespace.trim(),
        name = name.trim(),
    )
}
