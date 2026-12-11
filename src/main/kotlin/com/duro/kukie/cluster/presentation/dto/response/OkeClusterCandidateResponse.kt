package com.duro.kukie.cluster.presentation.dto.response

import com.duro.kukie.cluster.application.port.out.OkeClusterSummary

data class OkeClusterCandidateResponse(
    val clusterId: String,
    val name: String,
    val region: String,
    val compartmentId: String,
    /** 읽지 못했으면 null. */
    val compartmentName: String?,
    val kubernetesVersion: String?,
    /** 공개 API 엔드포인트가 있는지. 없으면 Kukie 가 닿지 못할 수 있다. */
    val publicEndpoint: Boolean,
    val lifecycleState: String,
    /** 이 팀에 이미 등록했으면 그 Kukie 클러스터 이름들. */
    val registeredAs: List<String>,
) {
    companion object {
        fun of(summary: OkeClusterSummary, registeredAs: List<String>) = OkeClusterCandidateResponse(
            clusterId = summary.id,
            name = summary.name,
            region = summary.region,
            compartmentId = summary.compartmentId,
            compartmentName = summary.compartmentName,
            kubernetesVersion = summary.kubernetesVersion,
            publicEndpoint = summary.publicEndpoint,
            lifecycleState = summary.lifecycleState,
            registeredAs = registeredAs,
        )
    }
}
