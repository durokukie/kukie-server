package com.duro.kukie.cluster.presentation.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** OCI Cloud Shell 스크립트가 만든 ServiceAccount 토큰 kubeconfig 와 OKE 클러스터 이름. */
data class CompleteOkeInstallRequest(
    @field:NotBlank(message = "kubeconfig 가 필요합니다.")
    @field:Size(max = 65536, message = "kubeconfig 가 너무 큽니다.")
    val kubeconfig: String?,
    @field:Size(max = 255, message = "클러스터 이름이 너무 깁니다.")
    val clusterName: String? = null,
)
