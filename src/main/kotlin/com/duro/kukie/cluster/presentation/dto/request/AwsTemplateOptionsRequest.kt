package com.duro.kukie.cluster.presentation.dto.request

import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsStackOptions
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Pattern

/**
 * 템플릿 내려받기의 쿼리 파라미터. accessLevel 을 주면 화면에서 고른 값을 템플릿 기본값으로 채워, 고객이 콘솔에서
 * 다시 고르지 않게 한다. 주지 않으면 발급자 주소·sub·ExternalId 만 채운다(예전과 같다).
 */
data class AwsTemplateOptionsRequest(
    @field:Pattern(regexp = "^(full|limited)$", message = "권한 레벨은 full 또는 limited 여야 합니다.")
    val accessLevel: String? = null,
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
    @get:AssertTrue(message = "GPU 노드 조작을 켜면 GPU 클러스터 패턴을 적어야 합니다.")
    val gpuClusterPatternGiven: Boolean
        get() = gpuNodeControl != true || !gpuClusterPattern.isNullOrBlank()

    fun toOptions(): AwsStackOptions? = accessLevel?.let {
        AwsStackOptions(
            accessLevel = AccessLevel.from(it),
            allowedNamespaces = allowedNamespaces?.takeIf { value -> value.isNotBlank() } ?: AwsStackOptions.DEFAULT_ALLOWED_NAMESPACES,
            gpuNodeControl = gpuNodeControl ?: false,
            gpuClusterPattern = gpuClusterPattern?.takeIf { value -> value.isNotBlank() },
        )
    }
}
