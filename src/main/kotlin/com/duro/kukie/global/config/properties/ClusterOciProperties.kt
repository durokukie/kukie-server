package com.duro.kukie.global.config.properties

import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

/**
 * 고객 OCI 테넌시를 Kukie OIDC 토큰 교환(Identity Propagation Trust)으로 연결하는 설정.
 *
 * - signingKey: OCI 에 낼 토큰만 따로 서명할 PKCS#8 PEM 개인 키(RSA 2048비트 이상 → RS256). 비우면 OIDC 서명 키(cluster.aws.oidc)로
 *   서명한다. OCI 가 ES256 을 받지 않으면 RSA 키를 넣는다. 넣은 키의 공개 키는 팀 발급자의 JWKS 에도 실린다.
 * - trustKeyMode: 고객 테넌시의 신뢰 설정이 공개 키를 어디서 얻는지. JWKS 면 `<팀 발급자>/jwks.json` 을 가리키고(키 교체를 따라간다),
 *   CERTIFICATE 면 [signingCertificate] 를 올린다(키를 바꾸면 고객이 연결 명령을 다시 돌려야 한다).
 * - signingCertificate: OCI 토큰 서명 키의 공개 키를 담은 X.509 PEM 인증서. CERTIFICATE 일 때만 쓴다.
 * - *Endpoint: OCI API 주소 틀. `{region}` 을 리전으로 바꾼다. 테스트에서만 바꾼다.
 */
@Validated
@ConfigurationProperties(prefix = "cluster.oci")
data class ClusterOciProperties(
    val signingKey: String? = null,
    val trustKeyMode: TrustKeyMode = TrustKeyMode.JWKS,
    val signingCertificate: String? = null,
    @field:NotBlank val containerEngineEndpoint: String = "https://containerengine.{region}.oraclecloud.com",
    @field:NotBlank val identityEndpoint: String = "https://identity.{region}.oraclecloud.com",
    @field:NotBlank val queryEndpoint: String = "https://query.{region}.oraclecloud.com",
) {
    enum class TrustKeyMode { JWKS, CERTIFICATE }

    fun containerEngine(region: String): String = containerEngineEndpoint.replace(REGION, region).trimEnd('/')

    fun identity(region: String): String = identityEndpoint.replace(REGION, region).trimEnd('/')

    fun query(region: String): String = queryEndpoint.replace(REGION, region).trimEnd('/')

    private companion object {
        const val REGION = "{region}"
    }
}
