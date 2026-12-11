package com.duro.kukie.cluster.domain

/**
 * OCI Cloud Shell 한 줄로 OKE 를 연결할 때 팀 관리자가 Kukie 화면에서 고른 값. 스크립트가 클러스터에 만드는
 * ServiceAccount(kukie-system/kukie-agent)의 권한과 등록할 기본 namespace 다.
 * - FULL: cluster-admin 을 묶는다(sa-token-v1 의 full 과 같다).
 * - LIMITED: [namespaces] 마다 edit 를 묶는다. 없는 namespace 는 스크립트가 만든다.
 */
data class OkeInstallOptions(
    val accessLevel: AccessLevel,
    /** LIMITED 일 때 edit 를 묶을 namespace. FULL 이면 비어 있다. */
    val namespaces: List<String>,
    /** 등록할 클러스터의 기본 namespace. LIMITED 면 [namespaces] 가운데 하나다. */
    val defaultNamespace: String,
    /** Kukie 에 보일 이름. 없으면 OKE 클러스터 이름을 쓴다. */
    val clusterName: String? = null,
) {
    /** 맞지 않으면 그 까닭, 맞으면 null. 요청 DTO 와 서비스가 함께 본다. */
    fun problem(): String? = when {
        !NamespaceName.isAllowed(defaultNamespace) -> "기본 namespace 이름이 올바르지 않습니다: $defaultNamespace"
        accessLevel == AccessLevel.FULL && namespaces.isNotEmpty() -> "전체 권한(full)에는 namespace 를 고르지 않습니다."
        accessLevel == AccessLevel.LIMITED && namespaces.isEmpty() -> "제한된 권한(limited)이면 namespace 를 하나 이상 골라야 합니다."
        namespaces.size > MAX_NAMESPACES -> "namespace 는 ${MAX_NAMESPACES}개까지 고를 수 있습니다."
        namespaces.size != namespaces.toSet().size -> "같은 namespace 를 두 번 골랐습니다."
        namespaces.firstOrNull { !NamespaceName.isAllowed(it) } != null ->
            "namespace 이름이 올바르지 않습니다: ${namespaces.first { !NamespaceName.isAllowed(it) }}"
        namespaces.firstOrNull(::isReserved) != null ->
            "${namespaces.first(::isReserved)} 에는 권한을 묶을 수 없습니다. 클러스터 시스템·컨트롤러가 쓰는 namespace 입니다."
        accessLevel == AccessLevel.LIMITED && defaultNamespace !in namespaces -> "기본 namespace 는 고른 namespace 가운데 하나여야 합니다."
        else -> null
    }

    companion object {
        const val MAX_NAMESPACES = 20

        /**
         * edit 는 그 namespace 의 Secret 을 읽고 그 안의 어떤 ServiceAccount 로든 Pod 를 띄울 수 있다. 그래서 Kukie 자신과
         * 컨트롤러·애드온이 사는 namespace 에는 묶지 않는다(sa-token-v1 머리말과 같은 기준). kube-* 는 [NamespaceName] 이 막는다.
         */
        private val RESERVED = setOf(
            "kukie-system",
            "argocd",
            "cert-manager",
            "karpenter",
            "calico-system",
            "calico-apiserver",
            "tigera-operator",
            "cilium",
            "istio-system",
            "gatekeeper-system",
            "kyverno",
            "flux-system",
            "ingress-nginx",
            "native-ingress-controller-system",
            "oci-service-operator-system",
        )
        private val RESERVED_PREFIXES = listOf("kube-", "gke-", "openshift-")

        fun isReserved(namespace: String): Boolean =
            namespace in RESERVED || RESERVED_PREFIXES.any(namespace::startsWith)
    }
}
