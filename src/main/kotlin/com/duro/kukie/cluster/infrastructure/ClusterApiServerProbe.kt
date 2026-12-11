package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.application.port.out.ApiServerProbe
import com.duro.kukie.cluster.application.port.out.ClusterApi
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.application.port.out.ParsedKubeconfig
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.exception.ClusterApiUnreachableException
import com.duro.kukie.cluster.exception.ClusterTokenRejectedException
import com.duro.kukie.cluster.exception.NamespaceNotFoundException
import com.duro.kukie.global.config.properties.ClusterProperties
import org.springframework.stereotype.Component
import java.io.IOException
import java.util.UUID
import javax.net.ssl.SSLException

/** 저장하지 않는 임시 [Cluster] 로 [ClusterApi] 를 그대로 써서, 등록 뒤 서버가 읽을 때와 같은 길로 닿아 본다. */
@Component
class ClusterApiServerProbe(
    private val clusterApi: ClusterApi,
    private val credentialCipher: CredentialCipher,
    private val clusterProperties: ClusterProperties,
) : ApiServerProbe {

    override fun check(kubeconfig: ParsedKubeconfig, namespace: String) {
        // 인증서를 확인하지 않는 연결로는 자격증명을 보내지 않는다(ClusterApi 와 같다). 등록은 kubeconfig 검사대로 둔다
        if (kubeconfig.insecure) return
        val probe = Cluster(
            teamId = UUID(0, 0),
            registeredBy = UUID(0, 0),
            name = "probe",
            apiServer = kubeconfig.apiServer,
            caData = kubeconfig.caData,
            insecure = false,
            credential = credentialCipher.encrypt(kubeconfig.credential),
            contextName = kubeconfig.contextName,
            defaultNamespace = namespace,
            fingerprint = kubeconfig.fingerprint,
        )
        val status = try {
            clusterApi.read(probe) { session -> session.get("/api/v1/namespaces/$namespace/pods?limit=1").status }
        } catch (_: SSLException) {
            throw ClusterTokenRejectedException("클러스터의 TLS 인증서를 kubeconfig 의 CA 로 확인하지 못했습니다.")
        } catch (_: IOException) {
            throw ClusterApiUnreachableException(kubeconfig.apiServer, clusterProperties.egressCidrs)
        }
        when (status) {
            in 200..299 -> Unit
            401 -> throw ClusterTokenRejectedException("클러스터가 Kukie 계정의 토큰을 받지 않았습니다. 토큰 Secret 이 지워졌는지 확인해 주세요.")
            403 -> throw ClusterTokenRejectedException("Kukie 계정에 namespace $namespace 의 Pod 를 읽을 권한이 없습니다.")
            404 -> throw NamespaceNotFoundException(namespace)
            // 그 밖의 답(5xx 등)도 닿기는 했다. 등록은 kubeconfig 등록과 같게 받는다
            else -> Unit
        }
    }
}
