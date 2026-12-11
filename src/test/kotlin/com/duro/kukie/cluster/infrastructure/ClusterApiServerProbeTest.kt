package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.application.port.out.ClusterApi
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.application.port.out.ParsedKubeconfig
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.exception.ClusterApiUnreachableException
import com.duro.kukie.cluster.exception.ClusterTokenRejectedException
import com.duro.kukie.cluster.exception.NamespaceNotFoundException
import com.duro.kukie.global.config.properties.ClusterProperties
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import java.net.ConnectException
import java.net.http.HttpConnectTimeoutException
import javax.net.ssl.SSLHandshakeException

class ClusterApiServerProbeTest {

    private val kubeconfig = ParsedKubeconfig(
        contextName = "kukie",
        apiServer = "https://203.0.113.10:6443",
        caData = "Y2E=",
        namespace = "default",
        credential = mapOf("token" to "secret"),
        insecure = false,
    )

    @Test
    fun `기본 namespace 의 Pod 목록을 그 주소와 토큰으로 읽어 본다`() {
        val api = FakeClusterApi { 200 }

        probe(api).check(kubeconfig, "web")

        api.paths shouldBe listOf("/api/v1/namespaces/web/pods?limit=1")
        api.cluster!!.apiServer shouldBe kubeconfig.apiServer
        api.cluster!!.caData shouldBe "Y2E="
        api.cluster!!.credential shouldBe "enc:secret"
    }

    @Test
    fun `닿지 못하면 허용 IP 를 안내하는 오류다`() {
        for (failure in listOf(ConnectException("refused"), HttpConnectTimeoutException("timeout"))) {
            val error = shouldThrow<ClusterApiUnreachableException> { probe(FakeClusterApi { throw failure }).check(kubeconfig, "web") }
            error.message shouldContain kubeconfig.apiServer
            error.message shouldContain "나가는 IP 는 Kukie 에 문의해 주세요"
        }
    }

    @Test
    fun `나가는 주소가 설정돼 있으면 그 주소를 허용 목록에 넣으라고 한다`() {
        val error = shouldThrow<ClusterApiUnreachableException> {
            probe(FakeClusterApi { throw ConnectException("refused") }, listOf("203.0.113.7/32", "198.51.100.8/32"))
                .check(kubeconfig, "web")
        }

        error.message shouldContain "Kukie 주소 203.0.113.7/32, 198.51.100.8/32 를 API 허용 목록에 넣어 주세요"
        error.message shouldNotContain "Kukie 에 문의"
        error.message shouldContain kubeconfig.apiServer
    }

    @Test
    fun `토큰·권한·인증서 문제와 없는 namespace 는 따로 알린다`() {
        shouldThrow<ClusterTokenRejectedException> { probe(FakeClusterApi { 401 }).check(kubeconfig, "web") }
        shouldThrow<ClusterTokenRejectedException> { probe(FakeClusterApi { 403 }).check(kubeconfig, "web") }
        shouldThrow<ClusterTokenRejectedException> {
            probe(FakeClusterApi { throw SSLHandshakeException("bad cert") }).check(kubeconfig, "web")
        }
        shouldThrow<NamespaceNotFoundException> { probe(FakeClusterApi { 404 }).check(kubeconfig, "web") }
        // 닿기는 했다
        probe(FakeClusterApi { 500 }).check(kubeconfig, "web")
    }

    private fun probe(api: ClusterApi, egressCidrs: List<String> = emptyList()) =
        ClusterApiServerProbe(api, FakeCipher, ClusterProperties(credentialKey = "key", egressCidrs = egressCidrs))

    private object FakeCipher : CredentialCipher {
        override fun encrypt(credential: Map<String, String>): String = "enc:${credential.getValue("token")}"
        override fun decrypt(encrypted: String): Map<String, String> = mapOf("token" to encrypted.removePrefix("enc:"))
    }

    private class FakeClusterApi(private val status: () -> Int) : ClusterApi {
        var cluster: Cluster? = null
        val paths = mutableListOf<String>()

        override fun <T> read(cluster: Cluster, block: (ClusterApi.Session) -> T): T {
            this.cluster = cluster
            return block { path ->
                paths += path
                ClusterApi.Response(status(), "{}")
            }
        }
    }
}
