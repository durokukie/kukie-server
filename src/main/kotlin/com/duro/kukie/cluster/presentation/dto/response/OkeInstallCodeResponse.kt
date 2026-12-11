package com.duro.kukie.cluster.presentation.dto.response

import java.time.Instant

/** OCI Cloud Shell 한 줄 연결 명령. 코드는 [expiresAt] 까지, 등록을 마칠 때까지 한 번만 쓴다. */
data class OkeInstallCodeResponse(
    /** 연결 코드. 명령에 이미 들어 있다. */
    val code: String,
    /** 고객이 OCI Cloud Shell 에 붙여 넣을 한 줄 명령(bash). */
    val command: String,
    /** 코드가 만료되는 때(UTC). 지나면 명령을 다시 만든다. */
    val expiresAt: Instant,
    /** 명령을 붙여 넣을 OCI 콘솔 Cloud Shell 주소. */
    val cloudShellUrl: String,
)
