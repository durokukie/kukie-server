package com.duro.kukie.cluster.application.port.out

/**
 * 고객 OCI 테넌시에 Kukie 로 들어가는 길. 팀 OIDC 토큰을 고객 identity domain 에서 짧은 세션 토큰(UPST)으로 맞바꾸고,
 * 그 세션 키로 OCI API 요청과 OKE 쿠버네티스 토큰에 서명한다. 세션은 만료 조금 전까지 재사용한다.
 *
 * 토큰 교환이 거절되면 OciTokenExchangeFailedException, IAM 정책에 막히면 OciAccessDeniedException,
 * 닿지 못하면 OciUnreachableException 이다.
 */
interface OciAccessGateway {

    /** 저장하기 전에 실제로 들어가 본다: 토큰을 맞바꾸고 홈 리전의 범위 컴파트먼트에서 OKE 목록을 한 번 읽는다. 캐시를 쓰지 않는다. */
    fun verify(target: OciTarget)

    /** 구독한 모든 리전에서 범위 안의 ACTIVE·만드는 중인 OKE 를 찾는다. */
    fun listClusters(target: OciTarget): List<OkeClusterSummary>

    /** 그 OKE 의 이름·API 주소·CA. 없거나 범위 밖이면 OkeClusterNotFoundException, ACTIVE 가 아니면 OkeClusterNotReadyException. */
    fun describeCluster(target: OciTarget, region: String, clusterId: String): OkeClusterEndpoint

    /** `oci ce cluster generate-token` 과 같은 쿠버네티스 토큰(몇 분 동안 쓸 수 있다). */
    fun issueToken(target: OciTarget, region: String, clusterId: String): String

    /** 연결을 해제했으면 들고 있던 세션을 버린다. */
    fun forget(target: OciTarget)
}
