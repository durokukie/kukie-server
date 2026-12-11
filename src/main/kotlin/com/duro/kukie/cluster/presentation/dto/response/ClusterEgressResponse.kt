package com.duro.kukie.cluster.presentation.dto.response

/** Kukie 가 고객 클러스터 API 로 나가는 주소. 고객이 API 에 IP 제한을 걸었으면 이 주소를 허용 목록에 넣는다. */
data class ClusterEgressResponse(
    /** CIDR 목록(예: 203.0.113.10/32). 이 환경에 설정하지 않았으면 비어 있다 — 화면은 안내를 숨긴다. */
    val egressCidrs: List<String>,
)
