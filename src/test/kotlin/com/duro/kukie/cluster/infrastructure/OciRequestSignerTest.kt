package com.duro.kukie.cluster.infrastructure

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.URLDecoder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.time.Instant
import java.util.Base64

/** 헤더·토큰 꼴은 OCI CLI 3.97(oci.signer, generate_token)이 같은 키·시각으로 만든 값과 바이트까지 같은지 맞춰 보았다. */
class OciRequestSignerTest {

    private val keyPair: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val now = Instant.parse("2026-12-12T01:02:03Z")

    @Test
    fun `본문 없는 요청은 date request-target host 에 세션 토큰 keyId 로 서명한다`() {
        // when
        val headers = OciRequestSigner.sign("upst", keyPair.private, "GET", URI("https://containerengine.ap-chuncheon-1.oraclecloud.com/20180222/clusters?compartmentId=x&limit=1"), now)

        // then
        headers["date"] shouldBe "Sat, 12 Dec 2026 01:02:03 GMT"
        val authorization = headers.getValue("authorization")
        authorization shouldStartWith "Signature algorithm=\"rsa-sha256\",headers=\"date (request-target) host\",keyId=\"ST\$upst\",signature=\""
        authorization shouldEndWith "\",version=\"1\""
        verify(
            authorization,
            "date: Sat, 12 Dec 2026 01:02:03 GMT\n" +
                "(request-target): get /20180222/clusters?compartmentId=x&limit=1\n" +
                "host: containerengine.ap-chuncheon-1.oraclecloud.com",
        ) shouldBe true
        headers.keys shouldBe setOf("date", "authorization")
    }

    @Test
    fun `본문 있는 요청은 content-length content-type x-content-sha256 까지 서명한다`() {
        // given
        val body = """{"type":"Structured"}""".toByteArray()

        // when
        val headers = OciRequestSigner.sign("upst", keyPair.private, "POST", URI("http://localhost:8080/20180409/resources"), now, body)

        // then
        val sha = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(body))
        headers["x-content-sha256"] shouldBe sha
        headers["content-type"] shouldBe "application/json"
        headers.getValue("authorization") shouldStartWith
            "Signature algorithm=\"rsa-sha256\",headers=\"date (request-target) host content-length content-type x-content-sha256\""
        verify(
            headers.getValue("authorization"),
            "date: Sat, 12 Dec 2026 01:02:03 GMT\n(request-target): post /20180409/resources\nhost: localhost:8080\n" +
                "content-length: ${body.size}\ncontent-type: application/json\nx-content-sha256: $sha",
        ) shouldBe true
    }

    @Test
    fun `OKE 토큰은 cluster_request 주소에 서명한 authorization 과 date 를 붙여 패딩 있는 base64url 로 적는다`() {
        // given
        val clusterId = "ocid1.cluster.oc1.ap-chuncheon-1.aaaatest"

        // when
        val token = OkeTokenSigner.token("upst", keyPair.private, "ap-chuncheon-1", clusterId, now)

        // then
        token shouldMatch Regex("^[A-Za-z0-9_-]+=*$")
        (token.length % 4) shouldBe 0
        val url = String(Base64.getUrlDecoder().decode(token))
        url shouldStartWith "https://containerengine.ap-chuncheon-1.oraclecloud.com/cluster_request/$clusterId?authorization=Signature+algorithm%3D%22rsa-sha256%22"
        url shouldEndWith "&date=Sat%2C+12+Dec+2026+01%3A02%3A03+GMT"
        val authorization = URLDecoder.decode(url.substringAfter("authorization=").substringBefore("&date="), Charsets.UTF_8)
        verify(
            authorization,
            "date: Sat, 12 Dec 2026 01:02:03 GMT\n(request-target): get /cluster_request/$clusterId\n" +
                "host: containerengine.ap-chuncheon-1.oraclecloud.com",
        ) shouldBe true
    }

    private fun verify(authorization: String, signingString: String): Boolean {
        val signature = authorization.substringAfter("signature=\"").substringBefore("\"")
        return Signature.getInstance("SHA256withRSA").run {
            initVerify(keyPair.public)
            update(signingString.toByteArray())
            verify(Base64.getDecoder().decode(signature))
        }
    }
}
