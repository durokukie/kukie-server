package com.duro.kukie.support

import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.application.port.out.OciTarget
import com.duro.kukie.cluster.application.port.out.OkeClusterEndpoint
import com.duro.kukie.cluster.application.port.out.OkeClusterSummary

/** OCI 에 실제로 닿지 않는다. [failure] 를 주면 모든 호출이 그 예외로 실패한다. */
class FakeOciAccessGateway : OciAccessGateway, Resettable {

    var failure: RuntimeException? = null

    var clusters: List<OkeClusterSummary> = DEFAULT_CLUSTERS

    var endpoint: OkeClusterEndpoint = DEFAULT_ENDPOINT

    val verified = mutableListOf<OciTarget>()
    val forgotten = mutableListOf<OciTarget>()
    val tokens = mutableListOf<Triple<OciTarget, String, String>>()

    override fun verify(target: OciTarget) {
        failure?.let { throw it }
        verified += target
    }

    override fun listClusters(target: OciTarget): List<OkeClusterSummary> {
        failure?.let { throw it }
        return clusters
    }

    override fun describeCluster(target: OciTarget, region: String, clusterId: String): OkeClusterEndpoint {
        failure?.let { throw it }
        return endpoint
    }

    override fun issueToken(target: OciTarget, region: String, clusterId: String): String {
        failure?.let { throw it }
        tokens += Triple(target, region, clusterId)
        return "oke-token-$clusterId"
    }

    override fun forget(target: OciTarget) {
        forgotten += target
    }

    override fun clear() {
        failure = null
        clusters = DEFAULT_CLUSTERS
        endpoint = DEFAULT_ENDPOINT
        verified.clear()
        forgotten.clear()
        tokens.clear()
    }

    companion object {
        const val CLUSTER_ID = "ocid1.cluster.oc1.ap-chuncheon-1.aaaaaaaaclusteraaaaaaaaaaaaaaaaaaaa"

        val DEFAULT_CLUSTERS = listOf(
            OkeClusterSummary(
                id = CLUSTER_ID,
                name = "prod-oke",
                region = "ap-chuncheon-1",
                compartmentId = "ocid1.compartment.oc1..aaaaaaaacompartmentaaaaaaaaaa",
                compartmentName = "prod",
                kubernetesVersion = "v1.33.1",
                publicEndpoint = true,
                lifecycleState = "ACTIVE",
            ),
        )

        val DEFAULT_ENDPOINT = OkeClusterEndpoint(name = "prod-oke", apiServer = "https://93.184.216.34:6443", caData = "Y2EtZGF0YQ==")
    }
}
