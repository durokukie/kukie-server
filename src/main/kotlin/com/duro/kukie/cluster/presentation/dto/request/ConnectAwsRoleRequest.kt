package com.duro.kukie.cluster.presentation.dto.request

import com.duro.kukie.cluster.application.port.`in`.ConnectAwsRoleCommand
import com.duro.kukie.cluster.domain.AccessLevel
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.UUID

/** 템플릿 v7 스택의 출력 RoleArn 과 스택을 만들 때 고른 파라미터(AccessLevel·GpuNodeControl·GpuClusterPattern). */
data class ConnectAwsRoleRequest(
    @field:NotBlank @field:Size(max = 200) val roleArn: String,
    val accessLevel: AccessLevel,
    val gpuNodeControl: Boolean = false,
    @field:Pattern(regexp = "^[-_*?0-9A-Za-z]{0,100}$") val gpuClusterPattern: String? = null,
) {
    fun toCommand(userId: UUID, connectionId: UUID) = ConnectAwsRoleCommand(
        userId = userId,
        connectionId = connectionId,
        roleArn = roleArn,
        accessLevel = accessLevel,
        gpuNodeControl = gpuNodeControl,
        gpuClusterPattern = gpuClusterPattern,
    )
}
