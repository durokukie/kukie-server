package com.duro.kukie.cluster.application.port.`in`

import com.duro.kukie.cluster.domain.AccessLevel
import java.util.UUID

/**
 * 고객이 템플릿 v7 스택의 출력(RoleArn·AccessLevel·GpuNodeControl·GpuClusterPattern)을 붙여 넣은 값.
 * 파라미터는 고객이 말한 그대로다 — 실제 권한은 역할의 IAM 정책이 정하고, 다르면 EKS 호출이 거부된다(옛 스택 알림과 같은 정도의 믿음).
 */
data class ConnectAwsRoleCommand(
    val userId: UUID,
    val connectionId: UUID,
    val roleArn: String,
    val accessLevel: AccessLevel,
    val gpuNodeControl: Boolean,
    val gpuClusterPattern: String?,
)
