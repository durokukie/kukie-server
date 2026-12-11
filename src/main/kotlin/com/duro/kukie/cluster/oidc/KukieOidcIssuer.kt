package com.duro.kukie.cluster.oidc

import com.duro.kukie.global.config.properties.ClusterOciProperties
import com.duro.kukie.global.config.properties.KukieOidcProperties
import com.duro.kukie.global.util.logger
import io.jsonwebtoken.Jwts
import org.springframework.stereotype.Component
import java.io.ByteArrayInputStream
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.time.Clock
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.UUID

/**
 * 고객 AWS 계정의 KukieAccess 역할을 맡을 때 내는 웹 아이덴티티 토큰(`sts:AssumeRoleWithWebIdentity`), 고객 OCI 테넌시에서
 * 맞바꿀 토큰(Identity Propagation Trust), 그리고 그 서명을 확인하러 오는 discovery·JWKS 를 만든다. 발급자 주소는 팀마다 다르고(고객 계정의 OIDC 공급자는
 * 주소마다 하나라, 한 계정에 두 팀을 연결해도 겹치지 않게) 공개 키 묶음은 모든 팀이 같다.
 *
 * 이 서명 키가 새면 연결된 모든 고객 역할을 맡을 수 있다. 로그에 토큰을 남기지 않는다.
 */
@Component
class KukieOidcIssuer(
    private val properties: KukieOidcProperties,
    ociProperties: ClusterOciProperties = ClusterOciProperties(),
) {

    private val clock: Clock = Clock.systemUTC()
    private val keys: OidcSigningKeys = properties.signingKey?.takeIf { it.isNotBlank() }
        ?.let { OidcSigningKeys.of(it, properties.additionalPublicKeys) }
        ?: OidcSigningKeys.ephemeral().also {
            logger().warn("OIDC 서명 키가 없어 임시 키를 만듭니다. 재시작하면 바뀌므로 배포한 곳에서는 cluster.aws.oidc.signing-key 를 넣어야 합니다")
        }

    /** OCI 에 낼 토큰만 따로 서명하는 키. 없으면 [keys] 로 서명한다. */
    private val ociKeys: OidcSigningKeys? = ociProperties.signingKey?.takeIf { it.isNotBlank() }?.let { OidcSigningKeys.of(it) }

    /** 고객 테넌시의 신뢰 설정에 올릴 인증서(base64 DER). CERTIFICATE 방식이 아니면 null. */
    val ociPublicCertificate: String? = ociCertificateOf(ociProperties)

    fun issuer(teamId: UUID): String = properties.issuerFor(teamId.toString())

    fun subject(teamId: UUID): String = "$SUBJECT_PREFIX$teamId"

    /** 역할을 맡을 때마다 새로 만든다. 유효 시간은 설정값(기본 5분)이다. */
    fun issue(teamId: UUID): String = sign(teamId, AUDIENCE, keys)

    /** OCI 토큰 교환에 낸다. 대상(aud)은 고객의 identity domain 주소다. */
    fun issueForOci(teamId: UUID, domainUrl: String): String = sign(teamId, domainUrl, ociKeys ?: keys)

    private fun sign(teamId: UUID, audience: String, signer: OidcSigningKeys): String {
        val now = Instant.now(clock)
        return Jwts.builder()
            .header().keyId(signer.keyId).and()
            .issuer(issuer(teamId))
            .subject(subject(teamId))
            .audience().single(audience)
            .issuedAt(Date.from(now))
            .notBefore(Date.from(now))
            .expiration(Date.from(now + properties.tokenLifetime))
            .id(UUID.randomUUID().toString())
            .signWith(signer.signingKey, signer.algorithm)
            .compact()
    }

    private fun publicJwks() = (keys.publicJwks + ociKeys?.publicJwks.orEmpty()).distinctBy { it.id }

    /** `<발급자>/.well-known/openid-configuration`. AWS 는 issuer 가 토큰의 iss 와 같고 jwks_uri 가 https 이기를 요구한다. */
    fun discovery(teamId: UUID): Map<String, Any> {
        val issuer = issuer(teamId)
        return linkedMapOf(
            "issuer" to issuer,
            "jwks_uri" to "$issuer/$JWKS_PATH",
            "response_types_supported" to listOf("id_token"),
            "subject_types_supported" to listOf("public"),
            "id_token_signing_alg_values_supported" to publicJwks().mapNotNull { it.algorithm }.distinct(),
            "claims_supported" to listOf("iss", "sub", "aud", "iat", "nbf", "exp", "jti"),
        )
    }

    fun jwks(): Map<String, Any> = mapOf("keys" to publicJwks().map { LinkedHashMap<String, Any?>(it) })

    /** 인증서가 OCI 토큰 서명 키와 짝이 아니면 뜨지 않는다 — 고객 신뢰 설정에 올려도 토큰 교환이 모두 실패한다. */
    private fun ociCertificateOf(ociProperties: ClusterOciProperties): String? {
        if (ociProperties.trustKeyMode != ClusterOciProperties.TrustKeyMode.CERTIFICATE) return null
        val pem = requireNotNull(ociProperties.signingCertificate?.takeIf { it.isNotBlank() }) {
            "cluster.oci.trust-key-mode 가 CERTIFICATE 면 cluster.oci.signing-certificate 가 있어야 한다"
        }
        val certificate = try {
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(pem.toByteArray(Charsets.US_ASCII)))
        } catch (exception: CertificateException) {
            throw IllegalArgumentException("cluster.oci.signing-certificate 를 읽지 못했다 (X.509 PEM 이어야 한다)", exception)
        }
        val signingPublicKey = (ociKeys ?: keys).publicJwks.first().toKey()
        require(certificate.publicKey.encoded.contentEquals(signingPublicKey.encoded)) {
            "cluster.oci.signing-certificate 의 공개 키가 OCI 토큰 서명 키와 다르다"
        }
        return Base64.getEncoder().encodeToString(certificate.encoded)
    }

    companion object {
        const val AUDIENCE = "sts.amazonaws.com"
        const val SUBJECT_PREFIX = "kukie:team:"
        const val JWKS_PATH = "jwks.json"
    }
}
