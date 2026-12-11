package com.duro.kukie.cluster.domain

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test

class OkeInstallOptionsTest {

    @Test
    fun `맞는 값`() {
        OkeInstallOptions(AccessLevel.FULL, emptyList(), "default").problem().shouldBeNull()
        OkeInstallOptions(AccessLevel.LIMITED, listOf("web", "api"), "api").problem().shouldBeNull()
        OkeInstallOptions(AccessLevel.LIMITED, listOf("default"), "default").problem().shouldBeNull()
    }

    @Test
    fun `시스템·컨트롤러 namespace 에는 권한을 묶지 않는다`() {
        for (namespace in listOf("kube-system", "kube-public", "kukie-system", "argocd", "cert-manager", "gke-managed-x", "openshift-x")) {
            OkeInstallOptions(AccessLevel.LIMITED, listOf("web", namespace), "web").problem().shouldNotBeNull()
        }
        OkeInstallOptions(AccessLevel.LIMITED, listOf("argocd"), "argocd").problem()!! shouldContain "argocd"
    }

    @Test
    fun `맞지 않는 조합`() {
        OkeInstallOptions(AccessLevel.LIMITED, emptyList(), "default").problem().shouldNotBeNull()
        OkeInstallOptions(AccessLevel.LIMITED, listOf("web"), "api").problem().shouldNotBeNull()
        OkeInstallOptions(AccessLevel.LIMITED, listOf("web", "web"), "web").problem().shouldNotBeNull()
        OkeInstallOptions(AccessLevel.LIMITED, listOf("Web"), "Web").problem().shouldNotBeNull()
        OkeInstallOptions(AccessLevel.LIMITED, (1..21).map { "ns-$it" }, "ns-1").problem().shouldNotBeNull()
        OkeInstallOptions(AccessLevel.FULL, listOf("web"), "web").problem().shouldNotBeNull()
        OkeInstallOptions(AccessLevel.FULL, emptyList(), "kube-system").problem().shouldNotBeNull()
    }
}
