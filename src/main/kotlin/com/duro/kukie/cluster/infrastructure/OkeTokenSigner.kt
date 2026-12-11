package com.duro.kukie.cluster.infrastructure

import java.net.URI
import java.net.URLEncoder
import java.security.PrivateKey
import java.time.Instant
import java.util.Base64

/**
 * `oci ce cluster generate-token`(OCI CLI 의 containerengine_cli_extended.generate_token)과 같은 OKE 쿠버네티스 토큰.
 * `GET https://containerengine.<리전>.oraclecloud.com/cluster_request/<클러스터 OCID>` 에 세션 키로 서명하고, 그 authorization·date 를
 * 질의 문자열로 붙인 주소를 base64url(패딩 있음)로 적는다. OKE 는 date 에서 몇 분 동안만 받는다.
 */
object OkeTokenSigner {

    fun token(sessionToken: String, key: PrivateKey, region: String, clusterId: String, now: Instant): String {
        val url = "https://containerengine.$region.oraclecloud.com/cluster_request/$clusterId"
        val headers = OciRequestSigner.sign(sessionToken, key, "GET", URI(url), now)
        // requests 의 urlencode(quote_plus) 와 같다: 공백은 +, 나머지는 %XX
        val query = listOf("authorization", "date").joinToString("&") { "$it=${URLEncoder.encode(headers.getValue(it), Charsets.UTF_8)}" }
        return Base64.getUrlEncoder().encodeToString("$url?$query".toByteArray(Charsets.UTF_8))
    }
}
