package com.duro.kukie.cluster.presentation.dto.response

import java.time.Instant

/** CloudShell 한 줄 연결 명령. 코드는 [expiresAt] 까지, 연결을 마칠 때까지 한 번만 쓴다. */
data class AwsInstallCodeResponse(
    /** 연결 코드. 명령에 이미 들어 있다. */
    val code: String,
    /** 고객이 AWS CloudShell 에 붙여 넣을 한 줄 명령(bash). */
    val command: String,
    /** 코드가 만료되는 때(UTC). 지나면 명령을 다시 만든다. */
    val expiresAt: Instant,
    /** 명령을 붙여 넣을 AWS CloudShell 콘솔 주소(콘솔 리전). */
    val cloudShellUrl: String,
    /** 명령이 만들거나 고치는 스택 이름. */
    val stackName: String,
)
