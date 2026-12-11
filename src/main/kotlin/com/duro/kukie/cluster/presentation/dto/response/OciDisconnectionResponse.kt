package com.duro.kukie.cluster.presentation.dto.response

data class OciDisconnectionResponse(
    /** 고객이 OCI Cloud Shell 에서 Kukie 가 만든 것(신뢰 설정·앱·정책·그룹·사용자)을 지우는 한 줄 명령. */
    val uninstallCommand: String,
    val resourceName: String,
    val cloudShellUrl: String,
)
