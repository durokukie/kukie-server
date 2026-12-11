package com.duro.kukie.cluster.application

/**
 * Oracle 계정 연결로 등록한 OKE 클러스터가 credential 칸에 암호화해 두는 값. 토큰은 저장하지 않고 연결할 때마다 새로 만든다.
 * 연결은 팀·테넌시로 찾는다 — 연결을 해제한 뒤 같은 테넌시를 다시 연결하면 그대로 이어진다.
 */
data class OkeCredential(
    val tenancyId: String,
    val region: String,
    val clusterId: String,
) {
    fun toMap(): Map<String, String> = mapOf(
        "type" to TYPE,
        "tenancyId" to tenancyId,
        "region" to region,
        "clusterId" to clusterId,
    )

    companion object {
        private const val TYPE = "oke"

        fun from(credential: Map<String, String>): OkeCredential {
            check(credential["type"] == TYPE) { "Stored credential is not an OKE credential" }
            return OkeCredential(
                tenancyId = credential.getValue("tenancyId"),
                region = credential.getValue("region"),
                clusterId = credential.getValue("clusterId"),
            )
        }
    }
}
