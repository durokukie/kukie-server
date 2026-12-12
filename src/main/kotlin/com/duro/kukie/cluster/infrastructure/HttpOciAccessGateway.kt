package com.duro.kukie.cluster.infrastructure

import com.duro.kukie.cluster.application.port.out.OciAccessGateway
import com.duro.kukie.cluster.application.port.out.OciTarget
import com.duro.kukie.cluster.application.port.out.OkeClusterEndpoint
import com.duro.kukie.cluster.application.port.out.OkeClusterSummary
import com.duro.kukie.cluster.exception.OciAccessDeniedException
import com.duro.kukie.cluster.exception.OciTokenExchangeFailedException
import com.duro.kukie.cluster.exception.OciUnreachableException
import com.duro.kukie.cluster.exception.OkeClusterNotFoundException
import com.duro.kukie.cluster.exception.OkeClusterNotReadyException
import com.duro.kukie.cluster.oidc.KukieOidcIssuer
import com.duro.kukie.global.config.properties.ClusterOciProperties
import com.duro.kukie.global.exception.BusinessException
import com.duro.kukie.global.util.logger
import org.springframework.stereotype.Component
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap

/**
 * [OciAccessGateway] 를 OCI SDK 없이 HTTP 로 구현한다. 쓰는 API 가 토큰 교환·OKE 목록/조회/kubeconfig·검색·컴파트먼트 목록뿐이고
 * 서명이 짧아(OciRequestSigner) SDK 모듈들(공통·인증·HTTP 클라이언트·Jersey)을 들이지 않는다.
 *
 * 세션(UPST + 서버 메모리의 RSA 세션 키)은 연결마다 만료 [SESSION_MARGIN] 전까지 재사용한다. 세션 키는 어디에도 저장하지 않는다.
 */
@Component
class HttpOciAccessGateway(
    private val kukieOidcIssuer: KukieOidcIssuer,
    private val properties: ClusterOciProperties,
) : OciAccessGateway {

    private val log = logger()
    private val clock: Clock = Clock.systemUTC()
    private val json = JsonMapper.builder().build()
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT)
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()
    private val sessions = ConcurrentHashMap<String, Session>()

    override fun verify(target: OciTarget) {
        val session = exchange(target)
        try {
            listClustersIn(session, target.homeRegion, target.compartmentId)
        } catch (_: SessionRejected) {
            throw OciAccessDeniedException()
        }
        sessions[cacheKey(target)] = session
    }

    override fun listClusters(target: OciTarget): List<OkeClusterSummary> = withSession(target) { session ->
        val compartments = compartmentsOf(session, target)
        val found = mutableListOf<Pair<String, JsonNode>>()
        var failure: BusinessException? = null
        var succeeded = 0
        for (region in target.regions) {
            try {
                val inRegion = searchedCompartments(session, region) ?: compartments.keys
                for (compartmentId in (inRegion + target.compartmentId).distinct().take(MAX_COMPARTMENTS)) {
                    listClustersIn(session, region, compartmentId).forEach { found += region to it }
                }
                succeeded++
            } catch (exception: OciAccessDeniedException) {
                failure = failure ?: exception
            } catch (exception: OciUnreachableException) {
                // 구독했지만 Kukie 가 닿지 못하는 리전(정부·전용 리전 등)은 건너뛴다
                log.warn("OCI 리전에서 OKE 를 찾지 못했습니다: region={} reason={}", region, exception.javaClass.simpleName)
                failure = failure ?: exception
            }
        }
        if (succeeded == 0) failure?.let { throw it }
        found.distinctBy { (_, node) -> node.path("id").str() }.map { (region, node) ->
            val compartmentId = node.path("compartmentId").str()
            OkeClusterSummary(
                id = node.path("id").str(),
                name = node.path("name").str(),
                region = region,
                compartmentId = compartmentId,
                compartmentName = compartments[compartmentId],
                kubernetesVersion = node.path("kubernetesVersion").str().ifEmpty { null },
                publicEndpoint = node.path("endpoints").path("publicEndpoint").str().isNotEmpty(),
                lifecycleState = node.path("lifecycleState").str(),
            )
        }.sortedWith(compareBy({ it.region }, { it.name }))
    }

    override fun describeCluster(target: OciTarget, region: String, clusterId: String): OkeClusterEndpoint = withSession(target) { session ->
        val base = properties.containerEngine(region)
        val cluster = try {
            json.readTree(call(session, "GET", URI("$base/20180222/clusters/${encode(clusterId)}")).body())
        } catch (_: OciAccessDeniedException) {
            // OCI 는 권한이 없어도 없는 것과 같게 404(NotAuthorizedOrNotFound)를 준다
            throw OkeClusterNotFoundException()
        }
        if (cluster.path("lifecycleState").str() != ACTIVE) throw OkeClusterNotReadyException()
        val endpointKind = if (cluster.path("endpoints").path("publicEndpoint").str().isNotEmpty()) "PUBLIC_ENDPOINT" else "PRIVATE_ENDPOINT"
        val body = json.writeValueAsBytes(mapOf("tokenVersion" to "2.0.0", "endpoint" to endpointKind))
        // kubeconfig 는 JSON 이 아니라 YAML 로 온다. Accept 를 application/json 으로 두면 OCI 가 406 을 준다(2026-12-12 실제 계정에서 확인)
        val kubeconfig = call(session, "POST", URI("$base/20180222/clusters/${encode(clusterId)}/kubeconfig/content"), body, accept = "*/*").body()
        val (server, caData) = serverAndCa(kubeconfig)
        OkeClusterEndpoint(name = cluster.path("name").str(), apiServer = server, caData = caData)
    }

    override fun issueToken(target: OciTarget, region: String, clusterId: String): String =
        session(target).let { OkeTokenSigner.token(it.token, it.keyPair.private, region, clusterId, Instant.now(clock)) }

    override fun forget(target: OciTarget) {
        sessions.remove(cacheKey(target))
    }

    /** 세션이 OCI 쪽에서 먼저 끊겼으면(401) 한 번만 새로 맞바꿔 다시 부른다. */
    private fun <T> withSession(target: OciTarget, block: (Session) -> T): T =
        try {
            block(session(target))
        } catch (_: SessionRejected) {
            sessions.remove(cacheKey(target))
            try {
                block(session(target))
            } catch (_: SessionRejected) {
                throw OciAccessDeniedException()
            }
        }

    private fun session(target: OciTarget): Session {
        val key = cacheKey(target)
        sessions[key]?.takeIf { it.usableAt(Instant.now(clock)) }?.let { return it }
        // 동시에 두 번 맞바꿀 수 있지만 둘 다 쓸 수 있는 세션이라 그대로 둔다
        return exchange(target).also { sessions[key] = it }
    }

    private fun exchange(target: OciTarget): Session {
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(SESSION_KEY_BITS) }.generateKeyPair()
        val form = mapOf(
            "grant_type" to "urn:ietf:params:oauth:grant-type:token-exchange",
            "requested_token_type" to "urn:oci:token-type:oci-upst",
            "public_key" to Base64.getEncoder().encodeToString(keyPair.public.encoded),
            "subject_token" to kukieOidcIssuer.issueForOci(target.teamId, target.domainUrl),
            "subject_token_type" to "jwt",
        ).entries.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }
        val basic = Base64.getEncoder().encodeToString("${target.clientId}:${target.clientSecret}".toByteArray(Charsets.UTF_8))
        val request = HttpRequest.newBuilder(URI("${target.domainUrl.trimEnd('/')}/oauth2/v1/token"))
            .timeout(READ_TIMEOUT)
            .header("Authorization", "Basic $basic")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
        val response = send(request)
        if (response.statusCode() in 500..599) throw OciUnreachableException()
        val body = parse(response.body())
        val token = body?.path("token")?.str().orEmpty()
        if (response.statusCode() !in 200..299 || token.isEmpty()) {
            val reason = body?.let { listOf(it.path("error").str(), it.path("error_description").str()) }
                ?.filter { it.isNotEmpty() }?.joinToString(": ")?.take(REASON_MAX).orEmpty()
            log.warn("OCI 토큰 교환이 거절되었습니다: status={} reason={}", response.statusCode(), reason)
            throw OciTokenExchangeFailedException(
                if (reason.isEmpty()) OciTokenExchangeFailedException().message else "${OciTokenExchangeFailedException().message} (OCI: $reason)",
            )
        }
        return Session(token, keyPair, expiryOf(token))
    }

    /** UPST 는 JWT 다. 서명은 OCI 가 확인하므로 여기서는 exp 만 읽는다. 읽지 못하면 짧게 쓴다. */
    private fun expiryOf(token: String): Instant {
        val now = Instant.now(clock)
        val exp = runCatching {
            json.readTree(Base64.getUrlDecoder().decode(token.split('.')[1])).path("exp").asLong()
        }.getOrDefault(0L)
        val fallback = now + FALLBACK_SESSION
        return if (exp <= 0) fallback else minOf(Instant.ofEpochSecond(exp), now + MAX_SESSION)
    }

    /** 범위 안 컴파트먼트(id → 이름). 테넌시 전체면 한 번에, 컴파트먼트 하나면 아래로 차례로 연다. 못 읽으면 범위 하나만 본다. */
    private fun compartmentsOf(session: Session, target: OciTarget): Map<String, String?> {
        val result = linkedMapOf<String, String?>(target.compartmentId to null)
        val base = properties.identity(target.homeRegion)
        try {
            result[target.compartmentId] = parse(call(session, "GET", URI("$base/20160918/compartments/${encode(target.compartmentId)}")).body())
                ?.path("name")?.str()?.ifEmpty { null }
            val queue = ArrayDeque(listOf(target.compartmentId))
            while (queue.isNotEmpty() && result.size < MAX_COMPARTMENTS) {
                val parent = queue.removeFirst()
                val subtree = parent == target.tenancyId
                val query = "compartmentId=${encode(parent)}&accessLevel=ACCESSIBLE&lifecycleState=ACTIVE&limit=$PAGE_LIMIT" +
                    if (subtree) "&compartmentIdInSubtree=true" else ""
                for (child in pages(session, "$base/20160918/compartments", query)) {
                    val id = child.path("id").str()
                    if (id.isEmpty() || id in result) continue
                    result[id] = child.path("name").str().ifEmpty { null }
                    if (!subtree) queue += id
                }
            }
        } catch (exception: BusinessException) {
            log.warn("OCI 컴파트먼트 목록을 읽지 못했습니다: reason={}", exception.javaClass.simpleName)
        }
        return result
    }

    /** 리소스 검색으로 이 리전에서 OKE 가 있는 컴파트먼트만 고른다. 검색이 안 되면 null(모든 컴파트먼트를 본다). */
    private fun searchedCompartments(session: Session, region: String): Set<String>? = try {
        val body = json.writeValueAsBytes(mapOf("type" to "Structured", "query" to "query ClustersCluster resources", "matchingContextType" to "NONE"))
        val node = parse(call(session, "POST", URI("${properties.query(region)}/20180409/resources?limit=$PAGE_LIMIT"), body).body())
        node?.path("items")?.mapNotNull { it.path("compartmentId").str().ifEmpty { null } }?.toSet()
    } catch (exception: BusinessException) {
        log.warn("OCI 리소스 검색을 쓰지 못했습니다: region={} reason={}", region, exception.javaClass.simpleName)
        null
    }

    private fun listClustersIn(session: Session, region: String, compartmentId: String): List<JsonNode> =
        pages(session, "${properties.containerEngine(region)}/20180222/clusters", "compartmentId=${encode(compartmentId)}&lifecycleState=$ACTIVE&limit=$PAGE_LIMIT")

    private fun pages(session: Session, url: String, query: String): List<JsonNode> {
        val items = mutableListOf<JsonNode>()
        var page: String? = null
        repeat(MAX_PAGES) {
            val pageQuery = page?.let { "&page=${encode(it)}" }.orEmpty()
            val response = call(session, "GET", URI("$url?$query$pageQuery"))
            parse(response.body())?.forEach { items.add(it) }
            page = response.headers().firstValue("opc-next-page").orElse(null) ?: return items
        }
        return items
    }

    private fun call(session: Session, method: String, uri: URI, body: ByteArray? = null, accept: String = "application/json"): HttpResponse<String> {
        val headers = OciRequestSigner.sign(session.token, session.keyPair.private, method, uri, Instant.now(clock), body)
        val builder = HttpRequest.newBuilder(uri).timeout(READ_TIMEOUT).header("Accept", accept)
        headers.forEach { (name, value) -> builder.header(name, value) }
        builder.method(method, body?.let { HttpRequest.BodyPublishers.ofByteArray(it) } ?: HttpRequest.BodyPublishers.noBody())
        val response = send(builder.build())
        return when (response.statusCode()) {
            in 200..299 -> response
            401 -> throw SessionRejected()
            403, 404 -> throw OciAccessDeniedException()
            else -> {
                log.warn("OCI API 가 실패했습니다: status={} path={}", response.statusCode(), uri.rawPath)
                throw OciUnreachableException()
            }
        }
    }

    private fun send(request: HttpRequest): HttpResponse<String> =
        try {
            http.send(request, HttpResponse.BodyHandlers.ofString())
        } catch (exception: IOException) {
            log.warn("OCI 에 닿지 못했습니다: host={} reason={}", request.uri().host, exception.javaClass.simpleName)
            throw OciUnreachableException()
        } catch (exception: InterruptedException) {
            Thread.currentThread().interrupt()
            throw OciUnreachableException()
        }

    private fun parse(body: String): JsonNode? = try {
        json.readTree(body)
    } catch (_: JacksonException) {
        null
    }

    /** CreateKubeconfig 가 준 kubeconfig 에서 API 주소와 CA 만 읽는다(사용자 칸의 exec 는 쓰지 않는다). */
    private fun serverAndCa(kubeconfig: String): Pair<String, String> {
        val document = try {
            Yaml(SafeConstructor(LoaderOptions())).load<Any?>(kubeconfig)
        } catch (_: YAMLException) {
            null
        }
        val cluster = ((document as? Map<*, *>)?.get("clusters") as? List<*>)?.firstOrNull()
            ?.let { (it as? Map<*, *>)?.get("cluster") as? Map<*, *> }
        val server = cluster?.get("server") as? String
        val ca = cluster?.get("certificate-authority-data") as? String
        if (server.isNullOrBlank() || ca.isNullOrBlank()) {
            log.warn("OKE kubeconfig 에서 주소나 CA 를 읽지 못했습니다")
            throw OciUnreachableException()
        }
        return server to ca
    }

    private fun cacheKey(target: OciTarget): String {
        val secret = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(target.clientSecret.toByteArray(Charsets.UTF_8)))
        return listOf(target.teamId, target.domainUrl, target.clientId, secret).joinToString("|")
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

    private fun JsonNode.str(): String = if (isString) asString() else ""

    private class Session(val token: String, val keyPair: KeyPair, private val expiresAt: Instant) {
        fun usableAt(now: Instant): Boolean = now.plus(SESSION_MARGIN).isBefore(expiresAt)
    }

    private class SessionRejected : RuntimeException()

    companion object {
        private const val ACTIVE = "ACTIVE"
        private const val SESSION_KEY_BITS = 2048
        private const val PAGE_LIMIT = 100
        private const val MAX_PAGES = 10
        private const val MAX_COMPARTMENTS = 100
        private const val REASON_MAX = 200
        private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(5)
        private val READ_TIMEOUT: Duration = Duration.ofSeconds(20)
        private val SESSION_MARGIN: Duration = Duration.ofMinutes(5)
        private val FALLBACK_SESSION: Duration = Duration.ofMinutes(10)
        private val MAX_SESSION: Duration = Duration.ofHours(1)
    }
}
