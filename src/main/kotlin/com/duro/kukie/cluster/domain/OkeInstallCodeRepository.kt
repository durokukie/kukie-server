package com.duro.kukie.cluster.domain

import java.time.Duration
import java.util.UUID

/**
 * OCI Cloud Shell 한 줄 연결 코드 한 장. 팀 관리자가 고른 값을 담고, 코드만 가진 쪽(고객의 Cloud Shell)이 로그인 없이
 * 스크립트를 받고 등록을 마치게 한다. 등록할 때는 [issuedBy] 의 이름으로 kubeconfig 등록과 같은 일을 한다.
 */
data class OkeInstallTicket(
    val teamId: UUID,
    val issuedBy: UUID,
    val options: OkeInstallOptions,
)

/** OCI Cloud Shell 한 줄 연결 코드 저장소. 코드 원문은 두지 않고 해시로만 찾는다. */
interface OkeInstallCodeRepository {

    /** 같은 팀에서 같은 관리자가 먼저 발급한 코드가 있으면 지우고 새 코드로 바꾼다. */
    fun replace(codeHash: String, ticket: OkeInstallTicket, ttl: Duration)

    /** 없거나 만료됐으면 null. 읽어도 지우지 않는다(스크립트를 받은 뒤 등록할 때 다시 쓴다). */
    fun find(codeHash: String): OkeInstallTicket?

    /** 등록을 마친 코드를 지운다. */
    fun delete(codeHash: String, ticket: OkeInstallTicket)

    /** 이 코드로 등록을 마치려 한 횟수를 하나 올려 돌려준다. 셈은 ttl 뒤에 사라진다. */
    fun countAttempt(codeHash: String, ttl: Duration): Long
}
