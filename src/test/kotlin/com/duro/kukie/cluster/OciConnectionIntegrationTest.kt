package com.duro.kukie.cluster

import com.duro.kukie.cluster.application.InstallCodes
import com.duro.kukie.cluster.application.OkeCredential
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.domain.OciConnectionRepository
import com.duro.kukie.cluster.exception.ClusterApiUnreachableException
import com.duro.kukie.cluster.exception.ClusterTokenRejectedException
import com.duro.kukie.cluster.exception.OciAccessDeniedException
import com.duro.kukie.cluster.exception.OciTokenExchangeFailedException
import com.duro.kukie.support.FakeApiServerProbe
import com.duro.kukie.support.FakeOciAccessGateway
import com.duro.kukie.support.IntegrationTest
import com.duro.kukie.team.domain.TeamMembershipRepository
import com.duro.kukie.team.domain.TeamRole
import com.duro.kukie.team.domain.findByTeamIdAndUserIdOrThrow
import com.duro.kukie.user.UserFixture
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit

class OciConnectionIntegrationTest : IntegrationTest() {

    @Autowired
    private lateinit var fakeOciAccessGateway: FakeOciAccessGateway

    @Autowired
    private lateinit var fakeApiServerProbe: FakeApiServerProbe

    @Autowired
    private lateinit var ociConnectionRepository: OciConnectionRepository

    @Autowired
    private lateinit var clusterRepository: ClusterRepository

    @Autowired
    private lateinit var credentialCipher: CredentialCipher

    @Autowired
    private lateinit var redis: StringRedisTemplate

    @Autowired
    private lateinit var teamMembershipRepository: TeamMembershipRepository

    // ── 명령 만들기 ────────────────────────────────────────

    @Test
    fun `연결 명령을 만들면 코드와 Cloud Shell 한 줄 명령과 고객 테넌시에 만들 이름을 준다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)

        // when
        val issued = issue(admin.accessToken, teamId).andExpect {
            status { isOk() }
            jsonPath("$.cloudShellUrl") { value("https://cloud.oracle.com/?cloudshell=true") }
            jsonPath("$.resourceName") { value("kukie-" + teamId.toString().replace("-", "").takeLast(12)) }
        }.code()

        // then
        JsonPath.read<String>(lastBody, "$.command") shouldBe "bash <(curl -sS 'http://localhost:5173/api/oci/install/$issued/script')"
        redis.hasKey("oci-install-code:${InstallCodes.hash(issued)}") shouldBe true
    }

    @Test
    fun `팀 관리자가 아니면 연결 명령을 만들 수 없다`() {
        // given
        val admin = loggedInUser()
        val member = loggedInUser(UserFixture.user(email = "member@example.com"))
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN, member.user.id to TeamRole.MEMBER)

        // when & then
        issue(member.accessToken, teamId).andExpect { status { isForbidden() } }
    }

    // ── 스크립트 (공개) ────────────────────────────────────────

    @Test
    fun `로그인 없이 받은 스크립트에는 팀 발급자와 sub 와 JWKS 주소가 들어 있고 bash 로 읽힌다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId).code()

        // when
        val response = mockMvc.get("/oci/install/$code/script").andExpect {
            status { isOk() }
            header { string("Cache-Control", "no-store") }
        }.andReturn().response

        // then
        val script = response.getContentAsString(Charsets.UTF_8)
        script shouldStartWith "#!/usr/bin/env bash\n"
        script shouldContain "KUKIE_INSTALL_URL='http://localhost:5173/api/oci/install/$code'\n"
        script shouldContain "ISSUER='http://localhost:5173/oidc/$teamId'\n"
        script shouldContain "SUBJECT='kukie:team:$teamId'\n"
        script shouldContain "KEY_MODE='jwks'\n"
        script shouldContain "JWKS_URL='http://localhost:5173/oidc/$teamId/jwks.json'\n"
        script shouldNotContain "{{"
        bashExit("-n", script) shouldBe 0
    }

    @Test
    fun `없거나 만료된 코드로는 까닭을 찍고 실패하는 스크립트를 준다`() {
        // when
        val body = mockMvc.get("/oci/install/${InstallCodes.newCode()}/script").andExpect { status { isNotFound() } }
            .andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        body shouldContain "OCI_INSTALL_CODE_NOT_FOUND"
        bashExit("-c", body) shouldBe 1
    }

    // ── 연결 마치기 (공개) ────────────────────────────────────────

    @Test
    fun `연결을 마치면 OCI 에 들어가 본 뒤 secret 을 암호화해 저장하고 코드를 지운다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId).code()

        // when
        val text = complete(code, installBody()).andExpect { status { isOk() } }.andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        text shouldContain "Oracle 계정"
        text shouldNotContain SECRET
        val target = fakeOciAccessGateway.verified.single()
        target.teamId shouldBe teamId
        target.domainUrl shouldBe DOMAIN_URL
        target.clientSecret shouldBe SECRET
        val saved = ociConnectionRepository.findAll().single()
        saved.tenancyId shouldBe TENANCY
        saved.regionList shouldBe listOf("ap-chuncheon-1", "ap-seoul-1")
        saved.wholeTenancy shouldBe true
        saved.clientSecret shouldNotContain SECRET
        saved.createdBy shouldBe admin.user.id
        redis.hasKey("oci-install-code:${InstallCodes.hash(code)}") shouldBe false
        complete(code, installBody()).andExpect { status { isNotFound() } }
    }

    @Test
    fun `같은 테넌시를 다시 연결하면 그 연결을 새 값으로 바꾼다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        complete(issue(admin.accessToken, teamId).code(), installBody()).andExpect { status { isOk() } }

        // when
        complete(
            issue(admin.accessToken, teamId).code(),
            installBody(compartmentId = COMPARTMENT, clientSecret = "other-secret-value"),
        ).andExpect { status { isOk() } }

        // then
        val saved = ociConnectionRepository.findAll().single()
        saved.compartmentId shouldBe COMPARTMENT
        saved.wholeTenancy shouldBe false
        credentialCipher.decrypt(saved.clientSecret)["clientSecret"] shouldBe "other-secret-value"
        fakeOciAccessGateway.forgotten.single().clientSecret shouldBe SECRET
    }

    @Test
    fun `토큰 교환이나 정책이 아직 퍼지지 않았으면 503 이라 스크립트가 다시 부르고 코드는 남는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId).code()

        for (failure in listOf(OciTokenExchangeFailedException(), OciAccessDeniedException())) {
            fakeOciAccessGateway.failure = failure

            // when
            val text = complete(code, installBody()).andExpect { status { isServiceUnavailable() } }
                .andReturn().response.getContentAsString(Charsets.UTF_8)

            // then
            text shouldStartWith "Kukie: 방금 만든 설정이"
        }
        ociConnectionRepository.findAll().shouldBeEmpty()
        redis.hasKey("oci-install-code:${InstallCodes.hash(code)}") shouldBe true
    }

    @Test
    fun `OCI 주소 꼴이 아니거나 홈 리전이 목록에 없으면 받지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId).code()

        for (body in listOf(
            installBody(domainUrl = "https://evil.example.com"),
            installBody(domainUrl = "http://idcs-0123456789abcdef0123456789abcdef.identity.oraclecloud.com"),
            installBody(tenancyId = "ocid1.compartment.oc1..aaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
            installBody(regions = listOf("ap-seoul-1")),
            installBody(regions = listOf("ap-chuncheon-1", "evil.com/x")),
            installBody(clientSecret = "has space in it"),
            installBody() - "trustId",
        )) {
            // when & then
            complete(code, body).andExpect { status { isBadRequest() } }
        }
        fakeOciAccessGateway.verified.shouldBeEmpty()
    }

    @Test
    fun `코드를 만든 사람이 더는 관리자가 아니면 연결하지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val code = issue(admin.accessToken, teamId).code()
        val membership = teamMembershipRepository.findByTeamIdAndUserIdOrThrow(teamId, admin.user.id)
        membership.changeRole(TeamRole.MEMBER)
        teamMembershipRepository.save(membership)

        // when & then
        complete(code, installBody()).andExpect { status { isForbidden() } }
        fakeOciAccessGateway.verified.shouldBeEmpty()
    }

    // ── 연결 목록·후보·등록 ────────────────────────────────────────

    @Test
    fun `연결 목록에는 secret 이 없고 후보에는 이미 등록한 이름이 붙는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connectionId = connected(admin.accessToken, teamId)
        register(admin.accessToken, connectionId, "운영 OKE").andExpect { status { isCreated() } }

        // when
        val list = mockMvc.get("/clusters/oci/connections?teamId=$teamId") { authorization(admin.accessToken) }
            .andExpect {
                status { isOk() }
                jsonPath("$[0].tenancyId") { value(TENANCY) }
                jsonPath("$[0].wholeTenancy") { value(true) }
                jsonPath("$[0].regions[1]") { value("ap-seoul-1") }
            }.andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        list shouldNotContain SECRET
        list shouldNotContain "clientSecret"
        mockMvc.get("/clusters/oci/connections/$connectionId/candidates") { authorization(admin.accessToken) }.andExpect {
            status { isOk() }
            jsonPath("$[0].clusterId") { value(FakeOciAccessGateway.CLUSTER_ID) }
            jsonPath("$[0].compartmentName") { value("prod") }
            jsonPath("$[0].publicEndpoint") { value(true) }
            jsonPath("$[0].registeredAs[0]") { value("운영 OKE") }
        }
    }

    @Test
    fun `OKE 를 등록하면 토큰으로 기본 namespace 를 읽어 본 뒤 토큰 없이 저장하고 연결할 때마다 새 토큰을 준다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connectionId = connected(admin.accessToken, teamId)

        // when
        val clusterId = register(admin.accessToken, connectionId, "운영 OKE").andExpect {
            status { isCreated() }
            jsonPath("$.provider") { value("OKE") }
            jsonPath("$.accessLevel") { value("full") }
            jsonPath("$.apiServer") { value(FakeOciAccessGateway.DEFAULT_ENDPOINT.apiServer) }
        }.andReturn().response.getContentAsString(Charsets.UTF_8).let { JsonPath.read<String>(it, "$.id") }

        // then
        fakeApiServerProbe.checked.single() shouldBe (FakeOciAccessGateway.DEFAULT_ENDPOINT.apiServer to "default")
        val cluster = clusterRepository.findAll().single()
        cluster.provider shouldBe ClusterProvider.OKE
        OkeCredential.from(credentialCipher.decrypt(cluster.credential)) shouldBe
            OkeCredential(tenancyId = TENANCY, region = "ap-chuncheon-1", clusterId = FakeOciAccessGateway.CLUSTER_ID)
        mockMvc.get("/internal/clusters/$clusterId/connection") {
            internalToken()
            authorization(admin.accessToken)
        }.andExpect {
            status { isOk() }
            jsonPath("$.credential.token") { value("oke-token-${FakeOciAccessGateway.CLUSTER_ID}") }
        }
    }

    @Test
    fun `클러스터에 닿지 못하거나 권한이 아직 퍼지지 않았으면 등록하지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connectionId = connected(admin.accessToken, teamId)

        // when & then
        fakeApiServerProbe.failure = ClusterApiUnreachableException("https://93.184.216.34:6443")
        register(admin.accessToken, connectionId, "a").andExpect {
            status { isBadGateway() }
            jsonPath("$.code") { value("CLUSTER_API_UNREACHABLE") }
        }
        fakeApiServerProbe.failure = ClusterTokenRejectedException()
        register(admin.accessToken, connectionId, "a").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("OKE_ACCESS_PENDING") }
        }
        clusterRepository.findAll().shouldBeEmpty()
    }

    @Test
    fun `구독하지 않은 리전이나 사설 주소의 OKE 는 등록하지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connectionId = connected(admin.accessToken, teamId)

        // when & then
        register(admin.accessToken, connectionId, "a", region = "us-ashburn-1").andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("OKE_REGION_NOT_SUBSCRIBED") }
        }
        fakeOciAccessGateway.endpoint = FakeOciAccessGateway.DEFAULT_ENDPOINT.copy(apiServer = "https://10.0.0.5:6443")
        register(admin.accessToken, connectionId, "a").andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("OKE_ENDPOINT_REJECTED") }
        }
        clusterRepository.findAll().shouldBeEmpty()
    }

    @Test
    fun `다른 팀의 연결은 없는 것과 같다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connectionId = connected(admin.accessToken, teamId)
        val stranger = loggedInUser(UserFixture.user(email = "stranger@example.com"))
        savedTeam(stranger.user.id to TeamRole.ADMIN)

        // when & then
        mockMvc.get("/clusters/oci/connections/$connectionId/candidates") { authorization(stranger.accessToken) }
            .andExpect { status { isNotFound() } }
        mockMvc.delete("/clusters/oci/connections/$connectionId") { authorization(stranger.accessToken) }
            .andExpect { status { isNotFound() } }
    }

    // ── 연결 해제 ────────────────────────────────────────

    @Test
    fun `연결을 해제하면 연결을 지우고 지우기 명령을 주며 등록한 OKE 는 다시 연결할 때까지 쓸 수 없다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connectionId = connected(admin.accessToken, teamId)
        val clusterId = register(admin.accessToken, connectionId, "운영 OKE").andReturn().response
            .getContentAsString(Charsets.UTF_8).let { JsonPath.read<String>(it, "$.id") }
        val name = "kukie-" + teamId.toString().replace("-", "").takeLast(12)

        // when
        mockMvc.delete("/clusters/oci/connections/$connectionId") { authorization(admin.accessToken) }.andExpect {
            status { isOk() }
            jsonPath("$.resourceName") { value(name) }
            jsonPath("$.uninstallCommand") { value("bash <(curl -sS 'http://localhost:5173/api/oci/uninstall/$name/script')") }
        }

        // then
        ociConnectionRepository.findAll().shouldBeEmpty()
        fakeOciAccessGateway.forgotten shouldHaveSize 1
        mockMvc.get("/clusters/oci/connections?teamId=$teamId") { authorization(admin.accessToken) }
            .andExpect { jsonPath("$.length()") { value(0) } }
        mockMvc.get("/internal/clusters/$clusterId/connection") {
            internalToken()
            authorization(admin.accessToken)
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("OCI_CONNECTION_MISSING") }
        }

        // 같은 테넌시를 다시 연결하면 그대로 이어진다
        connected(admin.accessToken, teamId)
        mockMvc.get("/internal/clusters/$clusterId/connection") {
            internalToken()
            authorization(admin.accessToken)
        }.andExpect { status { isOk() } }
    }

    @Test
    fun `지우기 스크립트는 로그인 없이 Kukie 이름에만 주고 bash 로 읽힌다`() {
        // when
        val script = mockMvc.get("/oci/uninstall/kukie-0123456789ab/script").andExpect { status { isOk() } }
            .andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        script shouldContain "NAME='kukie-0123456789ab'\n"
        bashExit("-n", script) shouldBe 0
        mockMvc.get("/oci/uninstall/other-name/script").andExpect { status { isNotFound() } }
    }

    @Test
    fun `팀을 지우면 Oracle 계정 연결도 지운다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        connected(admin.accessToken, teamId)

        // when
        mockMvc.delete("/teams/$teamId") { authorization(admin.accessToken) }.andExpect { status { isNoContent() } }

        // then
        ociConnectionRepository.findAll().shouldBeEmpty()
    }

    // ── 도우미 ────────────────────────────────────────

    private var lastBody: String = ""

    private fun issue(accessToken: String, teamId: UUID): ResultActionsDsl =
        mockMvc.post("/clusters/oci/install-code") {
            authorization(accessToken)
            contentType = MediaType.APPLICATION_JSON
            content = mapOf("teamId" to teamId).toJson()
        }

    private fun ResultActionsDsl.code(): String {
        val response = andReturn().response
        response.status shouldBe 200
        lastBody = response.getContentAsString(Charsets.UTF_8)
        return JsonPath.read(lastBody, "$.code")
    }

    private fun complete(code: String, body: Map<String, Any?>): ResultActionsDsl =
        mockMvc.post("/oci/install/$code/complete") {
            contentType = MediaType.APPLICATION_JSON
            content = body.toJson()
        }

    private fun connected(accessToken: String, teamId: UUID): UUID {
        complete(issue(accessToken, teamId).code(), installBody()).andExpect { status { isOk() } }
        return ociConnectionRepository.findAll().single { it.teamId == teamId }.id
    }

    private fun register(accessToken: String, connectionId: UUID, name: String, region: String = "ap-chuncheon-1"): ResultActionsDsl =
        mockMvc.post("/clusters/oci/connections/$connectionId/clusters") {
            authorization(accessToken)
            contentType = MediaType.APPLICATION_JSON
            content = mapOf(
                "region" to region,
                "clusterId" to FakeOciAccessGateway.CLUSTER_ID,
                "namespace" to "default",
                "name" to name,
            ).toJson()
        }

    private fun installBody(
        tenancyId: String = TENANCY,
        domainUrl: String = "$DOMAIN_URL:443",
        compartmentId: String = TENANCY,
        regions: List<String> = listOf("ap-chuncheon-1", "ap-seoul-1"),
        clientSecret: String = SECRET,
    ): Map<String, Any?> = mapOf(
        "tenancyId" to tenancyId,
        "homeRegion" to "ap-chuncheon-1",
        "regions" to regions,
        "domainUrl" to domainUrl,
        "compartmentId" to compartmentId,
        "serviceUserId" to "ocid1.user.oc1..aaaaaaaauseraaaaaaaaaaaaaaaaaaaa",
        "clientId" to "0123456789abcdef0123456789abcdef",
        "clientSecret" to clientSecret,
        "trustId" to "fedcba9876543210fedcba9876543210",
    )

    private fun bashExit(flag: String, script: String): Int {
        val file = Files.createTempFile("kukie-oci", ".sh")
        try {
            Files.writeString(file, script)
            val args = if (flag == "-n") listOf("bash", "-n", file.toString()) else listOf("bash", file.toString())
            val process = ProcessBuilder(args).redirectErrorStream(true).start()
            check(process.waitFor(30, TimeUnit.SECONDS)) { "bash 가 끝나지 않았습니다" }
            return process.exitValue()
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private companion object {
        const val TENANCY = "ocid1.tenancy.oc1..aaaaaaaatenancyaaaaaaaaaaaaaaaaaa"
        const val COMPARTMENT = "ocid1.compartment.oc1..aaaaaaaacompartmentaaaaaaaaaa"
        const val DOMAIN_URL = "https://idcs-0123456789abcdef0123456789abcdef.identity.oraclecloud.com"
        const val SECRET = "idcscs-test-secret-value"
    }
}
