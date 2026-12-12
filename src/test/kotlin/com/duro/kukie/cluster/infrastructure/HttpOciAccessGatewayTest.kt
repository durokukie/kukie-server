package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.application.port.out.OciTarget
import com.duro.kukie.cluster.exception.OciAccessDeniedException
import com.duro.kukie.cluster.exception.OciTokenExchangeFailedException
import com.duro.kukie.cluster.exception.OkeClusterNotFoundException
import com.duro.kukie.cluster.exception.OkeClusterNotReadyException
import com.duro.kukie.cluster.oidc.KukieOidcIssuer
import com.duro.kukie.global.config.properties.ClusterOciProperties
import com.duro.kukie.global.config.properties.KukieOidcProperties
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Jwks
import io.jsonwebtoken.security.PublicJwk
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** JDK HttpServer 를 identity domain·Container Engine·검색·IAM 자리에 두고, 서버가 받은 서명을 세션 공개 키로 확인한다. */
class HttpOciAccessGatewayTest {

    private val json = JsonMapper.builder().build()
    private val teamId = UUID.fromString("0190a8c4-0000-7000-8000-00000000abcd")
    private val issuer = KukieOidcIssuer(KukieOidcProperties(issuerBaseUrl = "https://durokukie.com/oidc"))
    private val oci = FakeOci()
    private val properties = ClusterOciProperties(
        containerEngineEndpoint = "${oci.base}/ce/{region}",
        identityEndpoint = "${oci.base}/identity/{region}",
        queryEndpoint = "${oci.base}/query/{region}",
    )
    private val gateway = HttpOciAccessGateway(issuer, properties)

    @AfterEach
    fun stop() = oci.stop()

    @Test
    fun `들어가 보기는 팀 토큰을 client 인증으로 UPST 와 맞바꾸고 그 세션 키로 서명해 홈 리전의 범위에서 OKE 를 읽는다`() {
        // when
        gateway.verify(target())

        // then
        val exchange = oci.exchanges.single()
        exchange.basic shouldBe "client-id:client-secret"
        exchange.form["grant_type"] shouldBe "urn:ietf:params:oauth:grant-type:token-exchange"
        exchange.form["requested_token_type"] shouldBe "urn:oci:token-type:oci-upst"
        exchange.form["subject_token_type"] shouldBe "jwt"
        val claims = Jwts.parser().verifyWith(jwk().toKey() as PublicKey).build()
            .parseSignedClaims(exchange.form.getValue("subject_token")).payload
        claims.issuer shouldBe "https://durokukie.com/oidc/$teamId"
        claims.subject shouldBe "kukie:team:$teamId"
        claims.audience shouldBe setOf(oci.domainUrl)
        oci.signedCalls.single() shouldBe "GET /ce/ap-chuncheon-1/20180222/clusters?compartmentId=$TENANCY&lifecycleState=ACTIVE&limit=100"
        oci.badSignatures shouldBe 0
    }

    @Test
    fun `OKE 후보는 구독한 리전마다 검색으로 고른 컴파트먼트에서 찾고 세션은 다시 맞바꾸지 않는다`() {
        // given
        oci.clusters += Triple("ap-seoul-1", CHILD, cluster("ocid1.cluster.oc1.ap-seoul-1.bbb", "seoul-oke", public = false))
        oci.clusters += Triple("ap-chuncheon-1", TENANCY, cluster("ocid1.cluster.oc1.ap-chuncheon-1.aaa", "chuncheon-oke"))
        oci.searchItems["ap-seoul-1"] = listOf(CHILD)

        // when
        val first = gateway.listClusters(target())
        val second = gateway.listClusters(target())

        // then
        first shouldBe second
        first.map { Triple(it.name, it.region, it.compartmentName) } shouldContainExactly listOf(
            Triple("chuncheon-oke", "ap-chuncheon-1", "root"),
            Triple("seoul-oke", "ap-seoul-1", "child"),
        )
        first.map { it.publicEndpoint } shouldContainExactly listOf(true, false)
        oci.exchanges.size shouldBe 1
        oci.badSignatures shouldBe 0
    }

    @Test
    fun `클러스터 조회는 kubeconfig 에서 주소와 CA 를 읽고 ACTIVE 가 아니거나 범위 밖이면 거절한다`() {
        // given
        oci.clusters += Triple("ap-chuncheon-1", TENANCY, cluster("ocid1.cluster.oc1.ap-chuncheon-1.aaa", "prod"))
        oci.clusters += Triple("ap-chuncheon-1", TENANCY, cluster("ocid1.cluster.oc1.ap-chuncheon-1.ccc", "new", state = "CREATING"))

        // when
        val endpoint = gateway.describeCluster(target(), "ap-chuncheon-1", "ocid1.cluster.oc1.ap-chuncheon-1.aaa")

        // then
        endpoint.name shouldBe "prod"
        endpoint.apiServer shouldBe "https://93.184.216.34:6443"
        endpoint.caData shouldBe "Q0EtREFUQQ=="
        oci.kubeconfigBodies.single() shouldBe """{"tokenVersion":"2.0.0","endpoint":"PUBLIC_ENDPOINT"}"""
        shouldThrow<OkeClusterNotReadyException> { gateway.describeCluster(target(), "ap-chuncheon-1", "ocid1.cluster.oc1.ap-chuncheon-1.ccc") }
        shouldThrow<OkeClusterNotFoundException> { gateway.describeCluster(target(), "ap-chuncheon-1", "ocid1.cluster.oc1.ap-chuncheon-1.zzz") }
        oci.badSignatures shouldBe 0
    }

    @Test
    fun `OKE 토큰은 진짜 Container Engine 주소에 세션 키로 서명한다`() {
        // given
        gateway.verify(target())

        // when
        val token = gateway.issueToken(target(), "ap-chuncheon-1", "ocid1.cluster.oc1.ap-chuncheon-1.aaa")

        // then
        val url = String(Base64.getUrlDecoder().decode(token))
        url shouldStartWith "https://containerengine.ap-chuncheon-1.oraclecloud.com/cluster_request/ocid1.cluster.oc1.ap-chuncheon-1.aaa?authorization="
        URLDecoder.decode(url.substringAfter("authorization="), Charsets.UTF_8) shouldContain "keyId=\"ST\$${oci.upst}\""
        oci.exchanges.size shouldBe 1
    }

    @Test
    fun `토큰 교환이 거절되면 OCI 의 까닭을 담고 범위에 권한이 없으면 접근 거부다`() {
        // given
        oci.rejectExchange = true

        // when & then
        shouldThrow<OciTokenExchangeFailedException> { gateway.verify(target()) }.message shouldContain "invalid_grant: trust not found"

        oci.rejectExchange = false
        shouldThrow<OciAccessDeniedException> { gateway.verify(target(compartmentId = CHILD)) }
    }

    @Test
    fun `OCI 가 세션을 거절하면 한 번 다시 맞바꿔 부른다`() {
        // given
        gateway.verify(target())
        oci.rejectSessionOnce = true

        // when
        gateway.listClusters(target())

        // then
        oci.exchanges.size shouldBe 2
    }

    private fun target(compartmentId: String = TENANCY) = OciTarget(
        teamId = teamId,
        tenancyId = TENANCY,
        homeRegion = "ap-chuncheon-1",
        regions = listOf("ap-chuncheon-1", "ap-seoul-1"),
        domainUrl = oci.domainUrl,
        compartmentId = compartmentId,
        clientId = "client-id",
        clientSecret = "client-secret",
    )

    private fun cluster(id: String, name: String, public: Boolean = true, state: String = "ACTIVE"): Map<String, Any> = mapOf(
        "id" to id,
        "name" to name,
        "kubernetesVersion" to "v1.33.1",
        "lifecycleState" to state,
        "endpoints" to if (public) mapOf("publicEndpoint" to "93.184.216.34:6443", "privateEndpoint" to "10.0.0.5:6443") else mapOf("privateEndpoint" to "10.0.0.5:6443"),
    )

    @Suppress("UNCHECKED_CAST")
    private fun jwk(): PublicJwk<*> =
        Jwks.parser().build().parse(json.writeValueAsString((issuer.jwks()["keys"] as List<Map<String, Any?>>).single())) as PublicJwk<*>

    private class Exchange(val basic: String, val form: Map<String, String>)

    /** identity domain 과 OCI API 를 흉내 낸다. 토큰 교환 뒤의 모든 호출은 받은 세션 공개 키로 서명을 확인한다. */
    private inner class FakeOci {
        private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        val domainUrl = "$base/domain"
        val upst = "h." + Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"exp":${Instant.now().epochSecond + 3600}}""".toByteArray()) + ".s"
        val exchanges = CopyOnWriteArrayList<Exchange>()
        val signedCalls = CopyOnWriteArrayList<String>()
        val kubeconfigBodies = CopyOnWriteArrayList<String>()
        val clusters = CopyOnWriteArrayList<Triple<String, String, Map<String, Any>>>()
        val searchItems = mutableMapOf<String, List<String>>()
        var badSignatures = 0
        var rejectExchange = false
        var rejectSessionOnce = false
        private var sessionKey: PublicKey? = null

        init {
            server.createContext("/") { handle(it) }
            server.start()
        }

        fun stop() = server.stop(0)

        private fun handle(exchange: HttpExchange) {
            val path = exchange.requestURI.rawPath
            val query = exchange.requestURI.rawQuery
            val body = exchange.requestBody.readAllBytes()
            if (path == "/domain/oauth2/v1/token") return token(exchange, body)
            if (!signatureValid(exchange, body)) {
                badSignatures++
                return reply(exchange, 401, "{}")
            }
            if (rejectSessionOnce) {
                rejectSessionOnce = false
                return reply(exchange, 401, "{}")
            }
            if (!path.startsWith("/query/") && !path.startsWith("/identity/")) {
                signedCalls += "${exchange.requestMethod} $path" + (query?.let { "?$it" } ?: "")
            }
            val parts = path.split('/')
            when {
                // 실제 OCI 처럼 JSON 만 받겠다는 요청은 406 으로 거절한다(kubeconfig 는 YAML 이다)
                path.startsWith("/ce/") && path.endsWith("/kubeconfig/content") &&
                    exchange.requestHeaders.getFirst("Accept") == "application/json" -> reply(exchange, 406, """{"code":"NotAcceptable"}""")
                path.startsWith("/ce/") && path.endsWith("/kubeconfig/content") -> {
                    kubeconfigBodies += String(body)
                    reply(
                        exchange,
                        200,
                        "apiVersion: v1\nclusters:\n- cluster:\n    certificate-authority-data: Q0EtREFUQQ==\n    server: https://93.184.216.34:6443\n" +
                            "  name: cluster-x\nusers:\n- name: user-x\n  user:\n    exec:\n      command: oci\n",
                    )
                }
                path.startsWith("/ce/") && parts.size == 6 -> {
                    val found = clusters.firstOrNull { it.first == parts[2] && it.third["id"] == parts[5] }
                    if (found == null) reply(exchange, 404, """{"code":"NotAuthorizedOrNotFound"}""") else reply(exchange, 200, json.writeValueAsString(found.third))
                }
                path.startsWith("/ce/") -> {
                    val region = parts[2]
                    val compartment = query.substringAfter("compartmentId=").substringBefore("&")
                    if (compartment == CHILD && region == "ap-chuncheon-1" && searchItems.isEmpty()) {
                        return reply(exchange, 404, """{"code":"NotAuthorizedOrNotFound"}""")
                    }
                    val items = clusters.filter { it.first == region && it.second == compartment }.map { it.third + ("compartmentId" to compartment) }
                    reply(exchange, 200, json.writeValueAsString(items))
                }
                path.startsWith("/query/") -> {
                    val items = searchItems[parts[2]] ?: return reply(exchange, 404, "{}")
                    reply(exchange, 200, json.writeValueAsString(mapOf("items" to items.map { mapOf("compartmentId" to it) })))
                }
                path == "/identity/ap-chuncheon-1/20160918/compartments/$TENANCY" -> reply(exchange, 200, """{"name":"root"}""")
                path == "/identity/ap-chuncheon-1/20160918/compartments" ->
                    reply(exchange, 200, json.writeValueAsString(listOf(mapOf("id" to CHILD, "name" to "child"))))
                else -> reply(exchange, 404, "{}")
            }
        }

        private fun token(exchange: HttpExchange, body: ByteArray) {
            val basic = String(Base64.getDecoder().decode(exchange.requestHeaders.getFirst("Authorization").removePrefix("Basic ")))
            val form = String(body).split('&').associate {
                URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
            }
            exchanges += Exchange(basic, form)
            if (rejectExchange) return reply(exchange, 400, """{"error":"invalid_grant","error_description":"trust not found"}""")
            sessionKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(form.getValue("public_key"))))
            reply(exchange, 200, """{"token":"$upst"}""")
        }

        private fun signatureValid(exchange: HttpExchange, body: ByteArray): Boolean {
            val authorization = exchange.requestHeaders.getFirst("Authorization") ?: return false
            if (!authorization.contains("keyId=\"ST\$$upst\"")) return false
            val names = authorization.substringAfter("headers=\"").substringBefore("\"").split(' ')
            val lines = names.map { name ->
                val value = when (name) {
                    "(request-target)" -> "${exchange.requestMethod.lowercase()} ${exchange.requestURI.rawPath}" +
                        (exchange.requestURI.rawQuery?.let { "?$it" } ?: "")
                    "content-length" -> body.size.toString()
                    else -> exchange.requestHeaders.getFirst(name)
                }
                value?.let { "$name: $it" } ?: return false
            }
            val signingString = lines.joinToString("\n")
            val signature = Base64.getDecoder().decode(authorization.substringAfter("signature=\"").substringBefore("\""))
            return Signature.getInstance("SHA256withRSA").run {
                initVerify(sessionKey ?: return false)
                update(signingString.toByteArray())
                verify(signature)
            }
        }

        private fun reply(exchange: HttpExchange, status: Int, body: String) {
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private companion object {
        const val TENANCY = "ocid1.tenancy.oc1..aaaaaaaatenancy"
        const val CHILD = "ocid1.compartment.oc1..aaaaaaaachild"
    }
}
