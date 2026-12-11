package com.duro.kukie.cluster.domain

/**
 * 고객이 Kukie 화면에서 고른 템플릿 v7 파라미터(AccessLevel·AllowedNamespaces·GpuNodeControl·GpuClusterPattern).
 * 템플릿 기본값으로 채워 고객이 콘솔이나 CloudShell 에서 다시 적지 않게 한다. 값의 모양은 요청 DTO 가 확인한다.
 */
data class AwsStackOptions(
    val accessLevel: AccessLevel,
    /** limited 일 때만 쓰인다. full 이어도 템플릿 값은 채운다(템플릿이 무시한다). */
    val allowedNamespaces: String = DEFAULT_ALLOWED_NAMESPACES,
    val gpuNodeControl: Boolean = false,
    /** 적지 않았으면 null. GpuNodeControl 이 true 면 템플릿 Rules 가 빈 값을 거절한다. */
    val gpuClusterPattern: String? = null,
) {
    companion object {
        /** 템플릿 v7 의 AllowedNamespaces 기본값. */
        const val DEFAULT_ALLOWED_NAMESPACES = "kukie-*"

        /** 템플릿 v7 의 AllowedNamespaces AllowedPattern 과 같다. */
        const val ALLOWED_NAMESPACES_PATTERN = "^[a-z0-9][-a-z0-9]*\\*?$"

        /** 템플릿 v7 의 GpuClusterPattern AllowedPattern·MaxLength 와 같다. */
        const val GPU_CLUSTER_PATTERN_PATTERN = "^[-_*?0-9A-Za-z]{0,100}$"
    }
}
