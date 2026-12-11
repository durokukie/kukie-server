package com.duro.kukie.support

import com.duro.kukie.cluster.application.port.out.ApiServerProbe
import com.duro.kukie.cluster.application.port.out.ParsedKubeconfig

/** 클러스터에 실제로 닿지 않는다. [failure] 를 주면 그 예외를 던진다. */
class FakeApiServerProbe : ApiServerProbe, Resettable {

    var failure: RuntimeException? = null

    val checked = mutableListOf<Pair<String, String>>()

    override fun check(kubeconfig: ParsedKubeconfig, namespace: String) {
        checked += kubeconfig.apiServer to namespace
        failure?.let { throw it }
    }

    override fun clear() {
        failure = null
        checked.clear()
    }
}
