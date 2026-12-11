package com.duro.kukie.cluster

import com.duro.kukie.cluster.ClusterFixture.kubeconfig
import com.duro.kukie.cluster.application.InstallCodes
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.domain.Cluster
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.exception.ClusterApiUnreachableException
import com.duro.kukie.support.FakeApiServerProbe
import com.duro.kukie.support.IntegrationTest
import com.duro.kukie.team.domain.TeamMembershipRepository
import com.duro.kukie.team.domain.TeamRole
import com.duro.kukie.team.domain.findByTeamIdAndUserIdOrThrow
import com.duro.kukie.user.UserFixture
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.nio.file.Files
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

class OkeInstallIntegrationTest : IntegrationTest() {

    @Autowired
    private lateinit var clusterRepository: ClusterRepository

    @Autowired
    private lateinit var credentialCipher: CredentialCipher

    @Autowired
    private lateinit var teamMembershipRepository: TeamMembershipRepository

    @Autowired
    private lateinit var fakeApiServerProbe: FakeApiServerProbe

    @Autowired
    private lateinit var redis: StringRedisTemplate

    // ── 명령 만들기 ────────────────────────────────────────

    @Test
    fun `연결 명령을 만들면 코드와 Cloud Shell 한 줄 명령과 만료 시각을 준다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val before = Instant.now()

        // when
        val issued = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).andExpect {
            status { isOk() }
            jsonPath("$.cloudShellUrl") { value("https://cloud.oracle.com/?cloudshell=true") }
        }.issued()

        // then
        issued.code shouldMatch Regex("^[A-Za-z0-9_-]{43}$")
        issued.command shouldBe "bash <(curl -sS 'http://localhost:5173/api/oke/install/${issued.code}/script')"
        issued.command shouldNotContain "\n"
        val expiresAt = Instant.parse(issued.expiresAt)
        (expiresAt.epochSecond - before.epochSecond) shouldBeGreaterThan 3590
        (expiresAt.epochSecond - before.epochSecond) shouldBeLessThanOrEqual 3610
        // 저장소에는 코드 원문이 없고 해시만 1시간 동안 있다
        redis.hasKey("oke-install-code:${issued.code}") shouldBe false
        val ttl = redis.getExpire("oke-install-code:${InstallCodes.hash(issued.code)}")
        ttl shouldBeGreaterThan 3500
        ttl shouldBeLessThanOrEqual 3600
    }

    @Test
    fun `시스템·컨트롤러 namespace 나 맞지 않는 값으로는 명령을 만들지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)

        for (body in listOf(
            mapOf("accessLevel" to "limited"),
            mapOf("accessLevel" to "limited", "namespaces" to listOf<String>()),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("kube-system")),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("web", "kukie-system")),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("argocd")),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("gke-managed-system")),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("Web")),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("web", "web")),
            mapOf("accessLevel" to "limited", "namespaces" to listOf("web"), "defaultNamespace" to "api"),
            mapOf("accessLevel" to "limited", "namespaces" to (1..21).map { "ns-$it" }),
            mapOf("accessLevel" to "full", "namespaces" to listOf("web")),
            mapOf("accessLevel" to "full", "defaultNamespace" to "kube-system"),
            mapOf("accessLevel" to "admin"),
            mapOf("accessLevel" to "full", "name" to "x".repeat(101)),
        )) {
            // when & then
            issue(admin.accessToken, teamId, body).andExpect { status { isBadRequest() } }
        }
        redis.keys("oke-install-code:*").shouldBeEmpty()
    }

    @Test
    fun `팀 관리자가 아니면 연결 명령을 만들 수 없다`() {
        // given
        val admin = loggedInUser()
        val member = loggedInUser(UserFixture.user(email = "member@example.com"))
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN, member.user.id to TeamRole.MEMBER)

        // when & then
        issue(member.accessToken, teamId, mapOf("accessLevel" to "full")).andExpect { status { isForbidden() } }
    }

    // ── 스크립트 받기 (공개) ────────────────────────────────────────

    @Test
    fun `로그인 없이 코드로 받은 스크립트에는 이 코드의 주소와 고른 권한이 들어 있고 bash 로 읽힌다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(
            admin.accessToken,
            teamId,
            mapOf("accessLevel" to "limited", "namespaces" to listOf("web", "api"), "defaultNamespace" to "api"),
        ).issued().code

        // when
        val response = mockMvc.get("/oke/install/$code/script").andExpect {
            status { isOk() }
            header { string("Cache-Control", "no-store") }
        }.andReturn().response

        // then
        response.contentType!! shouldContain "text/plain"
        val script = response.getContentAsString(Charsets.UTF_8)
        script shouldStartWith "#!/usr/bin/env bash\n"
        script shouldContain "KUKIE_INSTALL_URL='http://localhost:5173/api/oke/install/$code'\n"
        script shouldContain "ACCESS_LEVEL='limited'\n"
        script shouldContain "NAMESPACES='web api'\n"
        script shouldContain "DEFAULT_NS='api'\n"
        script shouldNotContain "{{"
        bashSyntaxCheck(script) shouldBe 0
        // 받아도 코드는 남는다
        mockMvc.get("/oke/install/$code/script").andExpect { status { isOk() } }
    }

    @Test
    fun `없거나 만료된 코드로는 까닭을 찍고 실패하는 스크립트를 준다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code
        // 만료와 같다
        redis.delete("oke-install-code:${InstallCodes.hash(code)}")

        for (wrong in listOf(code, InstallCodes.newCode(), "short")) {
            // when
            val response = mockMvc.get("/oke/install/$wrong/script").andExpect { status { isNotFound() } }.andReturn().response

            // then
            val body = response.getContentAsString(Charsets.UTF_8)
            val (exit, output) = runBash(body)
            exit shouldBe 1
            output shouldBe "Kukie: 연결 코드가 없거나 만료되었습니다. Kukie 화면에서 명령을 다시 만들어 주세요. (OKE_INSTALL_CODE_NOT_FOUND)\n"
        }
    }

    @Test
    fun `같은 관리자가 다시 만들면 앞 코드는 못 쓴다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val first = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code

        // when
        val second = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code

        // then
        mockMvc.get("/oke/install/$first/script").andExpect { status { isNotFound() } }
        mockMvc.get("/oke/install/$second/script").andExpect { status { isOk() } }
    }

    // ── 등록 마치기 (공개) ────────────────────────────────────────

    @Test
    fun `등록을 마치면 kubeconfig 등록과 같은 클러스터가 생기고 코드는 지워진다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(
            admin.accessToken,
            teamId,
            mapOf("accessLevel" to "limited", "namespaces" to listOf("web")),
        ).issued().code

        // when
        val body = complete(code, okeName = "prod-oke").andExpect {
            status { isOk() }
            content { contentTypeCompatibleWith(MediaType.TEXT_PLAIN) }
        }.andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        body shouldBe "Kukie: OKE 클러스터를 'prod-oke' 이름으로 등록했습니다(기본 namespace web). Kukie 화면으로 돌아가세요.\n"
        val cluster = clusterRepository.findAll().single()
        cluster.teamId shouldBe teamId
        cluster.registeredBy shouldBe admin.user.id
        cluster.name shouldBe "prod-oke"
        cluster.provider shouldBe ClusterProvider.GENERIC
        cluster.apiServer shouldBe ClusterFixture.DEFAULT_SERVER
        cluster.caData shouldBe ClusterFixture.CA
        cluster.defaultNamespace shouldBe "web"
        cluster.fingerprint shouldBe Cluster.fingerprintOf(ClusterFixture.DEFAULT_SERVER, ClusterFixture.CA)
        cluster.credential shouldNotContain ClusterFixture.DEFAULT_TOKEN
        credentialCipher.decrypt(cluster.credential) shouldBe mapOf("token" to ClusterFixture.DEFAULT_TOKEN)
        // 등록 전에 그 주소와 기본 namespace 로 닿아 봤다
        fakeApiServerProbe.checked shouldBe listOf(ClusterFixture.DEFAULT_SERVER to "web")
        // 팀 클러스터 목록에도 보인다
        mockMvc.get("/clusters?teamId=$teamId") { authorization(admin.accessToken) }.andExpect {
            status { isOk() }
            jsonPath("$[0].name") { value("prod-oke") }
        }
        // 코드는 지워졌다
        complete(code).andExpect { status { isNotFound() } }
        mockMvc.get("/oke/install/$code/script").andExpect { status { isNotFound() } }
        redis.keys("oke-install-code:*").shouldBeEmpty()
    }

    @Test
    fun `화면에서 정한 이름이 있으면 그 이름으로, 없으면 OKE 이름이 겹칠 때 뒤에 번호를 붙인다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        clusterRepository.save(ClusterFixture.cluster(registeredBy = admin.user.id, teamId = teamId, name = "prod-oke"))
        val named = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full", "name" to "운영 OKE")).issued().code

        // when
        complete(named, okeName = "prod-oke", server = "https://a.example.com").andExpect { status { isOk() } }
        val unnamed = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code
        complete(unnamed, okeName = "prod-oke", server = "https://b.example.com").andExpect { status { isOk() } }

        // then
        clusterRepository.findAll().map { it.name }.toSet() shouldBe setOf("prod-oke", "운영 OKE", "prod-oke-2")
        clusterRepository.findAll().single { it.name == "운영 OKE" }.defaultNamespace shouldBe "default"
    }

    @Test
    fun `화면에서 정한 이름이 이미 있으면 등록하지 않고 코드를 남긴다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        clusterRepository.save(ClusterFixture.cluster(registeredBy = admin.user.id, teamId = teamId, name = "운영"))
        val code = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full", "name" to "운영")).issued().code

        // when & then
        complete(code, server = "https://other.example.com").andExpect {
            status { isConflict() }
            content { string(org.hamcrest.Matchers.startsWith("Kukie: 같은 이름의 클러스터가 이미 있습니다. (CLUSTER_NAME_TAKEN)")) }
        }
        mockMvc.get("/oke/install/$code/script").andExpect { status { isOk() } }
    }

    @Test
    fun `Kukie 가 클러스터 주소에 닿지 못하면 등록하지 않고 허용 IP 를 안내하며 코드는 남긴다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code
        fakeApiServerProbe.failure = ClusterApiUnreachableException(ClusterFixture.DEFAULT_SERVER)

        // when
        val body = complete(code).andExpect { status { isBadGateway() } }.andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        body shouldStartWith "Kukie: Kukie 서버가 클러스터 API 주소에 닿지 못했습니다."
        body shouldContain "Kukie 서버에서 나가는 IP 를 허용해 주세요"
        body shouldContain "(CLUSTER_API_UNREACHABLE)\n"
        clusterRepository.findAll().shouldBeEmpty()
        // 허용 목록을 고친 뒤 같은 명령을 다시 돌리면 된다
        fakeApiServerProbe.failure = null
        complete(code).andExpect { status { isOk() } }
        clusterRepository.findAll() shouldHaveSize 1
    }

    @Test
    fun `받을 수 없는 kubeconfig 는 한 줄 글로 거절한다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code
        val exec = mapOf("exec" to mapOf("apiVersion" to "client.authentication.k8s.io/v1beta1", "command" to "oci"))

        // when & then
        complete(code, kubeconfigText = kubeconfig(user = exec)).andExpect {
            status { isBadRequest() }
            content { string(org.hamcrest.Matchers.startsWith("Kukie: 외부 인증 프로그램(exec)")) }
        }
        complete(code, kubeconfigText = kubeconfig(serverUrl = "https://10.0.0.5:6443")).andExpect { status { isBadRequest() } }
        mockMvc.post("/oke/install/$code/complete") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"clusterName":"x"}"""
        }.andExpect {
            status { isBadRequest() }
            content { string("Kukie: kubeconfig 가 필요합니다. (BAD_REQUEST)\n") }
        }
        clusterRepository.findAll().shouldBeEmpty()
        fakeApiServerProbe.checked.shouldBeEmpty()
    }

    @Test
    fun `코드를 만든 사람이 더는 관리자가 아니면 등록하지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code
        val membership = teamMembershipRepository.findByTeamIdAndUserIdOrThrow(teamId, admin.user.id)
        membership.changeRole(TeamRole.MEMBER)
        teamMembershipRepository.save(membership)

        // when & then
        complete(code).andExpect { status { isForbidden() } }
        clusterRepository.findAll().shouldBeEmpty()
        fakeApiServerProbe.checked.shouldBeEmpty()
    }

    @Test
    fun `한 코드로 너무 많이 시도하면 막는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId, mapOf("accessLevel" to "full")).issued().code
        fakeApiServerProbe.failure = ClusterApiUnreachableException()
        repeat(InstallCodes.MAX_ATTEMPTS.toInt()) { complete(code).andExpect { status { isBadGateway() } } }

        // when & then
        complete(code).andExpect {
            status { isTooManyRequests() }
            content { string(org.hamcrest.Matchers.containsString("(OKE_INSTALL_TOO_MANY_ATTEMPTS)")) }
        }
    }

    private fun issue(accessToken: String, teamId: UUID, body: Map<String, Any?>): ResultActionsDsl =
        mockMvc.post("/clusters/oke/install-code") {
            authorization(accessToken)
            contentType = MediaType.APPLICATION_JSON
            content = (body + ("teamId" to teamId)).toJson()
        }

    private fun complete(
        code: String,
        okeName: String? = "oke-cluster",
        server: String = ClusterFixture.DEFAULT_SERVER,
        kubeconfigText: String = kubeconfig(serverUrl = server, namespace = "ignored-by-ticket"),
    ): ResultActionsDsl =
        mockMvc.post("/oke/install/$code/complete") {
            contentType = MediaType.APPLICATION_JSON
            content = mapOf("kubeconfig" to kubeconfigText, "clusterName" to okeName).toJson()
        }

    private fun ResultActionsDsl.issued(): Issued {
        val response = andReturn().response
        response.status shouldBe 200
        val json = response.getContentAsString(Charsets.UTF_8)
        fun field(name: String): String = JsonPath.read(json, "$.$name")
        return Issued(code = field("code"), command = field("command"), expiresAt = field("expiresAt"))
    }

    private fun bashSyntaxCheck(script: String): Int {
        val file = Files.createTempFile("kukie-oke", ".sh")
        try {
            Files.writeString(file, script)
            val process = ProcessBuilder("bash", "-n", file.toString()).redirectErrorStream(true).start()
            check(process.waitFor(30, TimeUnit.SECONDS)) { "bash -n 이 끝나지 않았습니다" }
            return process.exitValue()
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private fun runBash(script: String): Pair<Int, String> {
        val process = ProcessBuilder("bash", "-c", script).redirectErrorStream(true).start()
        check(process.waitFor(30, TimeUnit.SECONDS)) { "bash 가 끝나지 않았습니다" }
        return process.exitValue() to process.inputStream.readAllBytes().decodeToString()
    }

    private data class Issued(val code: String, val command: String, val expiresAt: String)
}
