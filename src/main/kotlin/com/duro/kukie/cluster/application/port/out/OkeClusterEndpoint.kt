package com.duro.kukie.cluster.application.port.out

/** OKE 클러스터의 API 주소(https://…)와 CA(base64 PEM). 공개 엔드포인트가 있으면 그쪽이다. */
data class OkeClusterEndpoint(
    val name: String,
    val apiServer: String,
    val caData: String,
)
