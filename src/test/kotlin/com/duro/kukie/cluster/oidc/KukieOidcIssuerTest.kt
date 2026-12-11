package com.duro.kukie.cluster.oidc

import com.duro.kukie.global.config.properties.ClusterOciProperties
import com.duro.kukie.global.config.properties.KukieOidcProperties
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Jwks
import io.jsonwebtoken.security.PublicJwk
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.time.Duration
import java.util.Base64
import java.util.UUID

class KukieOidcIssuerTest {

    private val json = JsonMapper.builder().build()
    private val teamId = UUID.fromString("0190a8c4-0000-7000-8000-000000000001")

    @Test
    fun `토큰은 팀 발급자와 AWS 대상과 팀 sub 를 담고 5분 뒤 끝나며 JWKS 의 키로 확인된다`() {
        // given
        val issuer = issuer(ecKeyPair())

        // when
        val token = issuer.issue(teamId)

        // then
        val header = decodedJson(token, 0)
        val jwk = publicJwks(issuer).single()
        header["alg"] shouldBe "ES256"
        header["kid"] shouldBe jwk.id
        val claims = Jwts.parser().verifyWith(jwk.toKey() as PublicKey).build().parseSignedClaims(token).payload
        claims.issuer shouldBe "https://durokukie.com/oidc/$teamId"
        claims.subject shouldBe "kukie:team:$teamId"
        // AWS STS 는 aud 를 문자열로 받는다
        decodedJson(token, 1)["aud"] shouldBe "sts.amazonaws.com"
        Duration.between(claims.issuedAt.toInstant(), claims.expiration.toInstant()) shouldBe Duration.ofMinutes(5)
        issuer.issue(teamId) shouldNotBe token
    }

    @Test
    fun `다른 키로 서명한 것처럼 꾸민 토큰은 JWKS 로 확인되지 않는다`() {
        // given
        val token = issuer(ecKeyPair()).issue(teamId)
        val otherJwk = publicJwks(issuer(ecKeyPair())).single()

        // when & then
        shouldThrow<io.jsonwebtoken.security.SignatureException> {
            Jwts.parser().verifyWith(otherJwk.toKey() as PublicKey).build().parseSignedClaims(token)
        }
    }

    @Test
    fun `RSA 키면 RS256 으로 서명한다`() {
        // given
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val issuer = issuer(pair)

        // when
        val token = issuer.issue(teamId)

        // then
        decodedJson(token, 0)["alg"] shouldBe "RS256"
        Jwts.parser().verifyWith(pair.public).build().parseSignedClaims(token).payload.subject shouldBe "kukie:team:$teamId"
        issuer.discovery(teamId)["id_token_signing_alg_values_supported"] shouldBe listOf("RS256")
        publicJwks(issuer).single().run {
            this["kty"] shouldBe "RSA"
            this["alg"] shouldBe "RS256"
        }
    }

    @Test
    fun `discovery 는 팀 발급자와 그 아래 JWKS 주소를 낸다`() {
        // given
        val issuer = issuer(ecKeyPair())

        // when
        val discovery = issuer.discovery(teamId)

        // then
        discovery["issuer"] shouldBe "https://durokukie.com/oidc/$teamId"
        discovery["jwks_uri"] shouldBe "https://durokukie.com/oidc/$teamId/jwks.json"
        discovery["response_types_supported"] shouldBe listOf("id_token")
        discovery["subject_types_supported"] shouldBe listOf("public")
        discovery["id_token_signing_alg_values_supported"] shouldBe listOf("ES256")
    }

    @Test
    fun `교체 중에는 새 공개 키를 함께 내고 서명은 지금 키로 한다`() {
        // given
        val current = ecKeyPair()
        val next = ecKeyPair()
        val issuer = issuer(current, additionalPublicKeys = listOf(publicPem(next.public), publicPem(current.public)))

        // when
        val keys = publicJwks(issuer)

        // then — 지금 키가 맨 앞이고 같은 키는 한 번만 낸다
        keys shouldHaveSize 2
        keys.map { it.toKey() } shouldContainExactly listOf(current.public, next.public)
        decodedJson(issuer.issue(teamId), 0)["kid"] shouldBe keys.first().id
        // 개인 키 값은 내지 않는다
        @Suppress("UNCHECKED_CAST")
        (issuer.jwks()["keys"] as List<Map<String, Any?>>).forEach { it.containsKey("d") shouldBe false }
    }

    @Test
    fun `P-256 이 아닌 EC 키나 짧은 RSA 키는 받지 않는다`() {
        val p384 = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp384r1")) }.generateKeyPair()
        val rsa1024 = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()

        shouldThrow<IllegalArgumentException> { issuer(p384) }
        shouldThrow<IllegalArgumentException> { issuer(rsa1024) }
        shouldThrow<IllegalArgumentException> { OidcSigningKeys.of("not a pem") }
    }

    @Test
    fun `서명 키가 없으면 임시 키로 뜬다`() {
        val issuer = KukieOidcIssuer(KukieOidcProperties(issuerBaseUrl = "http://localhost:5173/oidc/"))

        val token = issuer.issue(teamId)

        Jwts.parser().verifyWith(publicJwks(issuer).single().toKey() as PublicKey).build()
            .parseSignedClaims(token).payload.issuer shouldBe "http://localhost:5173/oidc/$teamId"
    }

    @Test
    fun `OCI 토큰은 identity domain 을 대상으로 하고 OCI 키가 있으면 그 RSA 키로 서명하며 JWKS 에 두 키가 모두 실린다`() {
        // given
        val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val issuer = KukieOidcIssuer(
            KukieOidcProperties(issuerBaseUrl = "https://durokukie.com/oidc", signingKey = privatePem(ecKeyPair())),
            ClusterOciProperties(signingKey = privatePem(rsa)),
        )

        // when
        val token = issuer.issueForOci(teamId, "https://idcs-abc.identity.oraclecloud.com")

        // then
        decodedJson(token, 0)["alg"] shouldBe "RS256"
        decodedJson(token, 1)["aud"] shouldBe "https://idcs-abc.identity.oraclecloud.com"
        val jwks = publicJwks(issuer)
        jwks.map { it.algorithm } shouldContainExactly listOf("ES256", "RS256")
        val claims = Jwts.parser().verifyWith(jwks.single { it.id == decodedJson(token, 0)["kid"] }.toKey() as PublicKey).build()
            .parseSignedClaims(token).payload
        claims.subject shouldBe "kukie:team:$teamId"
        claims.issuer shouldBe "https://durokukie.com/oidc/$teamId"
        decodedJson(issuer.issue(teamId), 0)["alg"] shouldBe "ES256"
        issuer.ociPublicCertificate shouldBe null
    }

    @Test
    fun `인증서 방식이면 OCI 서명 키와 짝인 인증서만 받는다`() {
        // given
        val (key, certificate) = selfSigned()
        val (_, otherCertificate) = selfSigned()

        // when
        val issuer = ociIssuer(key, ClusterOciProperties.TrustKeyMode.CERTIFICATE, certificatePem(certificate))

        // then
        issuer.ociPublicCertificate shouldBe Base64.getEncoder().encodeToString(certificate.encoded)
        shouldThrow<IllegalArgumentException> { ociIssuer(key, ClusterOciProperties.TrustKeyMode.CERTIFICATE, certificatePem(otherCertificate)) }
        shouldThrow<IllegalArgumentException> { ociIssuer(key, ClusterOciProperties.TrustKeyMode.CERTIFICATE, null) }
    }

    private fun ociIssuer(key: PrivateKey, mode: ClusterOciProperties.TrustKeyMode, certificate: String?) = KukieOidcIssuer(
        KukieOidcProperties(issuerBaseUrl = "https://durokukie.com/oidc", signingKey = privatePem(ecKeyPair())),
        ClusterOciProperties(
            signingKey = "-----BEGIN PRIVATE KEY-----\n${Base64.getMimeEncoder().encodeToString(key.encoded)}\n-----END PRIVATE KEY-----\n",
            trustKeyMode = mode,
            signingCertificate = certificate,
        ),
    )

    /** JDK keytool 로 RSA 자체 서명 인증서를 만든다(테스트 의존성 없이). */
    private fun selfSigned(): Pair<PrivateKey, X509Certificate> {
        val dir = Files.createTempDirectory("kukie-oci-cert")
        val store = dir.resolve("store.p12")
        try {
            val keytool = "${System.getProperty("java.home")}/bin/keytool"
            val process = ProcessBuilder(
                keytool, "-genkeypair", "-alias", "oci", "-keyalg", "RSA", "-keysize", "2048", "-dname", "CN=kukie-test",
                "-validity", "1", "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", "changeit", "-keypass", "changeit",
            ).redirectErrorStream(true).start()
            process.inputStream.readAllBytes()
            check(process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0) { "keytool 이 실패했습니다" }
            val keyStore = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(store).use { load(it, "changeit".toCharArray()) } }
            return keyStore.getKey("oci", "changeit".toCharArray()) as PrivateKey to keyStore.getCertificate("oci") as X509Certificate
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun certificatePem(certificate: X509Certificate) =
        "-----BEGIN CERTIFICATE-----\n${Base64.getMimeEncoder().encodeToString(certificate.encoded)}\n-----END CERTIFICATE-----\n"

    private fun issuer(pair: KeyPair, additionalPublicKeys: List<String> = emptyList()) = KukieOidcIssuer(
        KukieOidcProperties(
            issuerBaseUrl = "https://durokukie.com/oidc",
            signingKey = privatePem(pair),
            additionalPublicKeys = additionalPublicKeys,
        ),
    )

    @Suppress("UNCHECKED_CAST")
    private fun publicJwks(issuer: KukieOidcIssuer): List<PublicJwk<*>> =
        (issuer.jwks()["keys"] as List<Map<String, Any?>>).map { Jwks.parser().build().parse(json.writeValueAsString(it)) as PublicJwk<*> }

    private fun decodedJson(token: String, part: Int): Map<String, Any?> {
        val text = String(Base64.getUrlDecoder().decode(token.split(".")[part]))
        @Suppress("UNCHECKED_CAST")
        return json.readValue(text, Map::class.java) as Map<String, Any?>
    }

    private fun ecKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun privatePem(pair: KeyPair) =
        "-----BEGIN PRIVATE KEY-----\n${Base64.getMimeEncoder().encodeToString(pair.private.encoded)}\n-----END PRIVATE KEY-----\n"

    private fun publicPem(key: PublicKey) =
        "-----BEGIN PUBLIC KEY-----\n${Base64.getMimeEncoder().encodeToString(key.encoded)}\n-----END PUBLIC KEY-----\n"
}
