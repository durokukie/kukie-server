package com.duro.kukie.cluster.application.port.out

/** 등록하기 전에 Kukie 서버가 kubeconfig 의 주소·자격증명으로 클러스터에 실제로 닿는지 본다. */
interface ApiServerProbe {

    /**
     * [namespace] 의 Pod 목록을 한 번 읽는다. 닿지 못하면 ClusterApiUnreachableException, 토큰이 거절되거나 권한이 없으면
     * ClusterTokenRejectedException, namespace 가 없으면 NamespaceNotFoundException 이다.
     */
    fun check(kubeconfig: ParsedKubeconfig, namespace: String)
}
