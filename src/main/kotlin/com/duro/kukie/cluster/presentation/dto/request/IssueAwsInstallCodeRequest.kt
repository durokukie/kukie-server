package com.duro.kukie.cluster.presentation.dto.request

import com.duro.kukie.cluster.application.port.`in`.IssueAwsInstallCodeCommand
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsStackOptions
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Pattern
import java.util.UUID

/** CloudShell 한 줄에 담을 템플릿 v7 파라미터. 적지 않은 값은 템플릿 기본값이다. */
data class IssueAwsInstallCodeRequest(
    val accessLevel: AccessLevel,
    @field:Pattern(
        regexp = AwsStackOptions.ALLOWED_NAMESPACES_PATTERN,
        message = "네임스페이스는 소문자·숫자·하이픈으로 된 이름이고 끝에만 * 를 붙일 수 있습니다.",
    )
    val allowedNamespaces: String? = null,
    val gpuNodeControl: Boolean? = null,
    @field:Pattern(
        regexp = AwsStackOptions.GPU_CLUSTER_PATTERN_PATTERN,
        message = "GPU 클러스터 패턴은 100자 이하의 영문·숫자·-·_·*·? 여야 합니다.",
    )
    val gpuClusterPattern: String? = null,
) {
    /** 템플릿 Rules 와 같다 — GpuNodeControl 이 true 면 GpuClusterPattern 이 있어야 스택이 만들어진다. */
    @get:JsonIgnore
    @get:AssertTrue(message = "GPU 노드 조작을 켜면 GPU 클러스터 패턴을 적어야 합니다.")
    val gpuClusterPatternGiven: Boolean
        get() = gpuNodeControl != true || !gpuClusterPattern.isNullOrBlank()

    fun toCommand(userId: UUID, connectionId: UUID) = IssueAwsInstallCodeCommand(
        userId = userId,
        connectionId = connectionId,
        options = AwsStackOptions(
            accessLevel = accessLevel,
            allowedNamespaces = allowedNamespaces?.takeIf { it.isNotBlank() } ?: AwsStackOptions.DEFAULT_ALLOWED_NAMESPACES,
            gpuNodeControl = gpuNodeControl ?: false,
            gpuClusterPattern = gpuClusterPattern?.takeIf { it.isNotBlank() },
        ),
    )
}
