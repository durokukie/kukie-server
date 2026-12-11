package com.duro.kukie.cluster.application.port.out

data class OkeClusterSummary(
    val id: String,
    val name: String,
    val region: String,
    val compartmentId: String,
    /** 읽지 못했으면 null. */
    val compartmentName: String?,
    val kubernetesVersion: String?,
    /** 공개 API 엔드포인트가 있는지. 없으면 사설 엔드포인트만 있다. */
    val publicEndpoint: Boolean,
    val lifecycleState: String,
)
