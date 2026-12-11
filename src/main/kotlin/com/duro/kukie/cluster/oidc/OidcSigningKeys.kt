package com.duro.kukie.cluster.oidc

import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Jwks
import io.jsonwebtoken.security.PublicJwk
import io.jsonwebtoken.security.SignatureAlgorithm
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.InvalidKeySpecException
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * 서명 키 하나와 JWKS 에 낼 공개 키들. kid 는 공개 키의 JWK 지문(RFC 7638)이라 설정에 따로 적지 않는다.
 * EC 는 P-256(ES256)만, RSA 는 2048비트 이상(RS256)만 받는다 — AWS STS 가 받는 알고리즘이다.
 */
class OidcSigningKeys private constructor(
    val signingKey: PrivateKey,
    val algorithm: SignatureAlgorithm,
    val keyId: String,
    /** 서명 키의 공개 키가 맨 앞이다. */
    val publicJwks: List<PublicJwk<*>>,
) {

    companion object {
        private const val P256_FIELD_BITS = 256
        private const val MIN_RSA_BITS = 2048
        private const val USE_SIG = "sig"

        fun of(signingKeyPem: String, additionalPublicKeyPems: List<String> = emptyList()): OidcSigningKeys {
            val privateKey = readPrivateKey(signingKeyPem)
            val algorithm = algorithmOf(privateKey)
            // EC 는 개인 키에서 공개 점을 계산하고, RSA 는 CRT 값의 modulus·지수로 공개 키를 만든다
            val signingJwk = publicJwkOf(Jwks.builder().key<PublicKey, PrivateKey>(privateKey).build().toPublicJwk().toKey())
            val additional = additionalPublicKeyPems.filter { it.isNotBlank() }.map { publicJwkOf(readPublicKey(it)) }
            return OidcSigningKeys(privateKey, algorithm, signingJwk.id, (listOf(signingJwk) + additional).distinctBy { it.id })
        }

        /** 로컬·테스트용. 서버가 뜰 때마다 달라진다. */
        fun ephemeral(): OidcSigningKeys {
            val pair = Jwts.SIG.ES256.keyPair().build()
            val pem = "-----BEGIN PRIVATE KEY-----\n" +
                Base64.getMimeEncoder().encodeToString(pair.private.encoded) + "\n-----END PRIVATE KEY-----"
            return of(pem)
        }

        private fun algorithmOf(key: PrivateKey): SignatureAlgorithm = when (key) {
            is ECPrivateKey -> {
                require(key.params.curve.field.fieldSize == P256_FIELD_BITS) { "EC 서명 키는 P-256 이어야 한다" }
                Jwts.SIG.ES256
            }
            is RSAPrivateKey -> {
                require(key.modulus.bitLength() >= MIN_RSA_BITS) { "RSA 서명 키는 2048비트 이상이어야 한다" }
                Jwts.SIG.RS256
            }
            else -> throw IllegalArgumentException("서명 키는 EC 또는 RSA 여야 한다")
        }

        /** alg·use 를 붙이고 kid 를 지문으로 정한다. */
        private fun publicJwkOf(key: PublicKey): PublicJwk<*> = when (key) {
            is ECPublicKey -> Jwks.builder().key(key).algorithm(Jwts.SIG.ES256.id).publicKeyUse(USE_SIG).idFromThumbprint().build()
            is RSAPublicKey -> Jwks.builder().key(key).algorithm(Jwts.SIG.RS256.id).publicKeyUse(USE_SIG).idFromThumbprint().build()
            else -> throw IllegalArgumentException("공개 키는 EC 또는 RSA 여야 한다")
        }

        private fun readPrivateKey(pem: String): PrivateKey {
            val der = derOf(pem, "PRIVATE KEY")
            return keyFactories().firstNotNullOfOrNull { factory ->
                try {
                    factory.generatePrivate(PKCS8EncodedKeySpec(der))
                } catch (_: InvalidKeySpecException) {
                    null
                }
            } ?: throw IllegalArgumentException("서명 키를 읽지 못했다 (PKCS#8 PEM 이어야 한다)")
        }

        private fun readPublicKey(pem: String): PublicKey {
            val der = derOf(pem, "PUBLIC KEY")
            return keyFactories().firstNotNullOfOrNull { factory ->
                try {
                    factory.generatePublic(X509EncodedKeySpec(der))
                } catch (_: InvalidKeySpecException) {
                    null
                }
            } ?: throw IllegalArgumentException("공개 키를 읽지 못했다 (X.509 PEM 이어야 한다)")
        }

        private fun keyFactories(): List<KeyFactory> = listOf(KeyFactory.getInstance("EC"), KeyFactory.getInstance("RSA"))

        private fun derOf(pem: String, label: String): ByteArray {
            val begin = "-----BEGIN $label-----"
            val end = "-----END $label-----"
            require(begin in pem && end in pem) { "$label PEM 이 아니다" }
            val body = pem.substringAfter(begin).substringBefore(end).filterNot { it.isWhitespace() }
            return Base64.getDecoder().decode(body)
        }
    }
}
