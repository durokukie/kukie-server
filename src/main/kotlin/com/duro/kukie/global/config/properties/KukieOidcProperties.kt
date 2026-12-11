package com.duro.kukie.global.config.properties

import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

/**
 * 고객 AWS 계정이 신뢰하는 Kukie OIDC 발급자. 팀마다 `<issuerBaseUrl>/<팀 ID>` 가 발급자 주소다.
 *
 * signingKey 는 PKCS#8 PEM 개인 키(EC P-256 이면 ES256, RSA 면 RS256)다. 비어 있으면 서버가 뜰 때마다 새 키를 만든다 —
 * 로컬·테스트용이다. 배포한 곳에서 비우면 재시작·여러 파드마다 키가 달라 고객 역할을 맡지 못한다.
 * 키 교체: 새 공개 키를 additionalPublicKeys 에 더해 배포 → signingKey 를 새 키로, 옛 공개 키를 additionalPublicKeys 에 → 옛 키를 뺀다.
 */
@Validated
@ConfigurationProperties(prefix = "cluster.aws.oidc")
data class KukieOidcProperties(
    @field:NotBlank val issuerBaseUrl: String,
    val signingKey: String? = null,
    /** JWKS 에 함께 내는 X.509 PEM 공개 키. 서명하지 않고 교체 중에만 둔다. */
    val additionalPublicKeys: List<String> = emptyList(),
    val tokenLifetime: Duration = Duration.ofMinutes(5),
) {
    fun issuerFor(teamId: String): String = "${issuerBaseUrl.trimEnd('/')}/$teamId"
}
