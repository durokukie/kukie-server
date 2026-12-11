package com.duro.kukie.cluster.domain

import java.time.Duration
import java.util.UUID

/**
 * CloudShell 한 줄 연결 코드 한 장. 팀 관리자가 고른 값을 담고, 코드만 가진 쪽(고객의 CloudShell)이 로그인 없이
 * 템플릿을 받고 연결을 마치게 한다. 연결을 마칠 때는 [issuedBy] 의 권한으로 역할 붙여 넣기와 같은 일을 한다.
 */
data class AwsInstallTicket(
    val connectionId: UUID,
    val issuedBy: UUID,
    val options: AwsStackOptions,
)

/** CloudShell 한 줄 연결 코드 저장소. 코드 원문은 두지 않고 해시로만 찾는다. */
interface AwsInstallCodeRepository {

    /** 이 연결에 먼저 발급한 코드가 있으면 지우고 새 코드로 바꾼다. */
    fun replace(codeHash: String, ticket: AwsInstallTicket, ttl: Duration)

    /** 없거나 만료됐으면 null. 읽어도 지우지 않는다(템플릿을 받은 뒤 연결을 마칠 때 다시 쓴다). */
    fun find(codeHash: String): AwsInstallTicket?

    /** 연결을 마친 코드를 지운다. */
    fun delete(codeHash: String, connectionId: UUID)

    /** 이 코드로 연결을 마치려 한 횟수를 하나 올려 돌려준다. 셈은 ttl 뒤에 사라진다. */
    fun countAttempt(codeHash: String, ttl: Duration): Long
}
