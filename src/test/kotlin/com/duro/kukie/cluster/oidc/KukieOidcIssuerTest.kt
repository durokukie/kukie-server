package com.duro.kukie.cluster.oidc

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
import java.security.KeyPair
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
