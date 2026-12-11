package com.duro.kukie.cluster.domain

import java.time.Duration
import java.util.UUID

/** OCI Cloud Shell 계정 연결 코드 한 장. 연결을 마칠 때는 [issuedBy] 의 이름으로 연결한다. */
data class OciInstallTicket(
    val teamId: UUID,
    val issuedBy: UUID,
)

/** OCI 계정 연결 코드 저장소. 코드 원문은 두지 않고 해시로만 찾는다. */
interface OciInstallCodeRepository {

    /** 같은 팀에서 같은 관리자가 먼저 발급한 코드가 있으면 지우고 새 코드로 바꾼다. */
    fun replace(codeHash: String, ticket: OciInstallTicket, ttl: Duration)

    /** 없거나 만료됐으면 null. 읽어도 지우지 않는다(스크립트를 받은 뒤 연결을 마칠 때 다시 쓴다). */
    fun find(codeHash: String): OciInstallTicket?

    /** 연결을 마친 코드를 지운다. */
    fun delete(codeHash: String, ticket: OciInstallTicket)

    /** 이 코드로 연결을 마치려 한 횟수를 하나 올려 돌려준다. 셈은 ttl 뒤에 사라진다. */
    fun countAttempt(codeHash: String, ttl: Duration): Long
}
