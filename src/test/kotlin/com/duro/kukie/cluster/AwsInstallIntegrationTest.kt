package com.duro.kukie.cluster

import com.duro.kukie.cluster.application.AwsInstallCodes
import com.duro.kukie.cluster.application.EksCredential
import com.duro.kukie.cluster.application.port.out.AwsTarget
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsConnection
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.exception.AwsRoleNotAssumableException
import com.duro.kukie.support.FakeEksAccessGateway
import com.duro.kukie.support.FakeEksAccessGateway.Companion.DEFAULT_CLUSTER_NAME
import com.duro.kukie.support.FakeEksAccessGateway.Companion.DEFAULT_REGION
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
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

class AwsInstallIntegrationTest : IntegrationTest() {

    @Autowired
    private lateinit var awsConnectionRepository: AwsConnectionRepository

    @Autowired
    private lateinit var fakeEksAccessGateway: FakeEksAccessGateway

    @Autowired
    private lateinit var clusterRepository: ClusterRepository

    @Autowired
    private lateinit var credentialCipher: CredentialCipher

    @Autowired
    private lateinit var teamMembershipRepository: TeamMembershipRepository

    @Autowired
    private lateinit var redis: StringRedisTemplate

    // ── 명령 만들기 ────────────────────────────────────────

    @Test
    fun `연결 명령을 만들면 코드와 CloudShell 한 줄 명령과 만료 시각을 준다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val before = Instant.now()

        // when
        val issued = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).andExpect {
            status { isOk() }
            jsonPath("$.stackName") { value("kukie-access-${connection.externalId}") }
            jsonPath("$.cloudShellUrl") {
                value("https://ap-northeast-2.console.aws.amazon.com/cloudshell/home?region=ap-northeast-2")
            }
        }.issued()

        // then
        issued.code shouldMatch Regex("^[A-Za-z0-9_-]{43}$")
        val base = "http://localhost:5173/api/aws/install/${issued.code}"
        val stack = "kukie-access-${connection.externalId}"
        issued.command shouldBe
            "curl -fsS -o $stack.yaml '$base/template'" +
            " && aws cloudformation deploy --region ap-northeast-2 --stack-name $stack --template-file $stack.yaml" +
            " --capabilities CAPABILITY_NAMED_IAM --no-fail-on-empty-changeset" +
            " && curl -sS --fail-with-body --retry 12 --retry-delay 5 -H 'Content-Type: application/json'" +
            " -d \"{\\\"accountId\\\":\\\"\$(aws sts get-caller-identity --query Account --output text)\\\"}\" '$base/complete'"
        issued.command shouldNotContain "\n"
        val expiresAt = Instant.parse(issued.expiresAt)
        (expiresAt.epochSecond - before.epochSecond) shouldBeGreaterThan 3590
        (expiresAt.epochSecond - before.epochSecond) shouldBeLessThanOrEqual 3610
        // 저장소에는 코드 원문이 없고 해시만 1시간 동안 있다
        redis.hasKey("aws-install-code:${issued.code}") shouldBe false
        val ttl = redis.getExpire("aws-install-code:${AwsInstallCodes.hash(issued.code)}")
        ttl shouldBeGreaterThan 3500
        ttl shouldBeLessThanOrEqual 3600
    }

    @Test
    fun `GPU 노드 조작을 켜고 클러스터 패턴을 비우면 명령을 만들지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        for (body in listOf(
            mapOf("accessLevel" to "full", "gpuNodeControl" to true),
            mapOf("accessLevel" to "full", "gpuNodeControl" to true, "gpuClusterPattern" to " "),
            mapOf("accessLevel" to "limited", "allowedNamespaces" to "Kukie"),
            mapOf("accessLevel" to "full", "gpuClusterPattern" to "a/b"),
            mapOf("accessLevel" to "admin"),
        )) {
            // when & then
            issue(admin.accessToken, connection.id, body).andExpect { status { isBadRequest() } }
        }
    }

    @Test
    fun `팀 관리자가 아니면 연결 명령을 만들 수 없다`() {
        // given
        val admin = loggedInUser()
        val member = loggedInUser(UserFixture.user(email = "member@example.com"))
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN, member.user.id to TeamRole.MEMBER)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when & then
        issue(member.accessToken, connection.id, mapOf("accessLevel" to "full")).andExpect { status { isForbidden() } }
    }

    // ── 템플릿 받기 (공개) ────────────────────────────────────────

    @Test
    fun `로그인 없이 코드로 받은 템플릿에는 고른 값까지 모두 기본값으로 들어 있다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(
            admin.accessToken,
            connection.id,
            mapOf("accessLevel" to "limited", "allowedNamespaces" to "team-*", "gpuNodeControl" to true, "gpuClusterPattern" to "gpu-*"),
        ).issued().code

        // when
        val response = mockMvc.get("/aws/install/$code/template").andExpect {
            status { isOk() }
            header { string("Cache-Control", "no-store") }
        }.andReturn().response

        // then
        response.contentType!! shouldContain "application/yaml"
        val body = response.getContentAsString(Charsets.UTF_8)
        body shouldContain "  KukieIssuerUrl:\n    Type: String\n    Default: \"http://localhost:5173/oidc/$teamId\"\n"
        body shouldContain "  KukieSubject:\n    Type: String\n    Default: \"kukie:team:$teamId\"\n"
        body shouldContain "  ExternalId:\n    Type: String\n    Default: \"${connection.externalId}\"\n"
        body shouldContain "  AccessLevel:\n    Type: String\n    Default: \"limited\"\n"
        body shouldContain "  AllowedNamespaces:\n    Type: String\n    Default: \"team-*\"\n"
        body shouldContain "  GpuNodeControl:\n    Type: String\n    Default: \"true\"\n"
        body shouldContain "    Default: \"gpu-*\"\n    MaxLength: 100\n"
        body shouldContain "  RoleArn:\n"
        // 템플릿을 받아도 코드는 남는다
        mockMvc.get("/aws/install/$code/template").andExpect { status { isOk() } }
    }

    @Test
    fun `GPU 클러스터 패턴을 적지 않으면 템플릿의 빈 기본값 그대로다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code

        // when
        val body = mockMvc.get("/aws/install/$code/template").andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        body shouldContain "  AccessLevel:\n    Type: String\n    Default: \"full\"\n"
        body shouldContain "  AllowedNamespaces:\n    Type: String\n    Default: \"kukie-*\"\n"
        body shouldContain "  GpuNodeControl:\n    Type: String\n    Default: \"false\"\n"
        body shouldContain "    Default: \"\"\n    MaxLength: 100\n"
    }

    @Test
    fun `없거나 만료된 코드로는 템플릿을 받을 수 없고 한 줄 글로 알린다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code
        // 만료와 같다
        redis.delete("aws-install-code:${AwsInstallCodes.hash(code)}")

        for (wrong in listOf(code, AwsInstallCodes.newCode(), "short", "x".repeat(43) + "/")) {
            // when & then
            mockMvc.get("/aws/install/$wrong/template").andExpect {
                status { isNotFound() }
                content { contentTypeCompatibleWith(MediaType.TEXT_PLAIN) }
                content { string(containsString("AWS_INSTALL_CODE_NOT_FOUND")) }
            }
        }
    }

    @Test
    fun `명령을 다시 만들면 앞 코드는 쓸 수 없다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val first = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code

        // when
        val second = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "limited")).issued().code

        // then
        second shouldNotBe first
        mockMvc.get("/aws/install/$first/template").andExpect { status { isNotFound() } }
        complete(first).andExpect { status { isNotFound() } }
        mockMvc.get("/aws/install/$second/template").andExpect { status { isOk() } }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    // ── 연결 마치기 (공개) ────────────────────────────────────────

    @Test
    fun `계정 번호를 알리면 역할 붙여 넣기처럼 역할을 맡아 보고 고른 값으로 연결한 뒤 코드를 지운다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(
            admin.accessToken,
            connection.id,
            mapOf("accessLevel" to "full", "gpuNodeControl" to true, "gpuClusterPattern" to "de*"),
        ).issued().code

        // when
        complete(code).andExpect {
            status { isOk() }
            content { contentTypeCompatibleWith(MediaType.TEXT_PLAIN) }
            content { string(containsString(ACCOUNT_ID)) }
        }

        // then
        fakeEksAccessGateway.targets shouldBe listOf(AwsTarget(accountId = ACCOUNT_ID, externalId = connection.externalId))
        awsConnectionRepository.findByExternalId(connection.externalId)!!.run {
            accountId shouldBe ACCOUNT_ID
            accessLevel shouldBe AccessLevel.FULL
            gpuControlOn(DEFAULT_CLUSTER_NAME) shouldBe true
        }
        // 화면이 읽는 연결 목록에도 연결됨으로 나온다
        mockMvc.get("/clusters/aws/connections?teamId=$teamId") { authorization(admin.accessToken) }.andExpect {
            jsonPath("$[0].accountId") { value(ACCOUNT_ID) }
            jsonPath("$[0].accessLevel") { value("full") }
        }
        // 코드는 한 번만 쓴다
        complete(code).andExpect { status { isNotFound() } }
        mockMvc.get("/aws/install/$code/template").andExpect { status { isNotFound() } }
        redis.hasKey("aws-install-code:connection:${connection.id}") shouldBe false
    }

    @Test
    fun `해제한 뒤 다시 연결하면 등록해 둔 EKS 의 access entry 를 다시 붙인다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = AwsConnection(teamId = teamId, createdBy = admin.user.id)
        connection.connect(ACCOUNT_ID, LocalDateTime.now(), null, AccessLevel.LIMITED)
        connection.disconnect()
        awsConnectionRepository.save(connection)
        saveEks(teamId, admin.user.id, connection.externalId)
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "limited")).issued().code

        // when
        complete(code).andExpect { status { isOk() } }

        // then — 역할 붙여 넣기와 같은 일을 한다
        fakeEksAccessGateway.unregistrations shouldHaveSize 1
        fakeEksAccessGateway.registrations shouldHaveSize 1
        awsConnectionRepository.findByExternalId(connection.externalId)!!.accountId shouldBe ACCOUNT_ID
    }

    @Test
    fun `방금 만든 역할을 아직 맡을 수 없으면 503 으로 다시 부르게 하고 코드는 남긴다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "limited")).issued().code
        fakeEksAccessGateway.failure = AwsRoleNotAssumableException()

        // when & then
        complete(code).andExpect {
            status { isServiceUnavailable() }
            content { contentTypeCompatibleWith(MediaType.TEXT_PLAIN) }
            content { string(startsWith("Kukie: ")) }
            content { string(containsString("AWS_ROLE_NOT_ASSUMABLE")) }
        }
        awsConnectionRepository.findByExternalId(connection.externalId)!!.accountId.shouldBeNull()

        fakeEksAccessGateway.failure = null
        complete(code).andExpect { status { isOk() } }
        awsConnectionRepository.findByExternalId(connection.externalId)!!.accessLevel shouldBe AccessLevel.LIMITED
    }

    @Test
    fun `다른 계정에 연결했던 연결이면 맡아 보지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = AwsConnection(teamId = teamId, createdBy = admin.user.id)
        connection.connect(OTHER_ACCOUNT_ID, LocalDateTime.now(), null, AccessLevel.FULL)
        awsConnectionRepository.save(connection)
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code

        // when & then
        complete(code).andExpect {
            status { isConflict() }
            content { string(containsString("AWS_ACCOUNT_MISMATCH")) }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    @Test
    fun `코드를 만든 사람이 더는 팀 관리자가 아니면 연결하지 않는다`() {
        // given
        val admin = loggedInUser()
        val other = loggedInUser(UserFixture.user(email = "other@example.com"))
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN, other.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code
        val membership = teamMembershipRepository.findByTeamIdAndUserIdOrThrow(teamId, admin.user.id)
        membership.changeRole(TeamRole.MEMBER)
        teamMembershipRepository.save(membership)

        // when & then
        complete(code).andExpect { status { isForbidden() } }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    @Test
    fun `계정 번호가 12자리 숫자가 아니면 받지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code

        for (body in listOf("""{"accountId":"12345"}""", """{"accountId":"12345678901a"}""", "{}", "nope")) {
            // when & then
            mockMvc.post("/aws/install/$code/complete") {
                contentType = MediaType.APPLICATION_JSON
                content = body
            }.andExpect {
                status { isBadRequest() }
                content { contentTypeCompatibleWith(MediaType.TEXT_PLAIN) }
            }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    @Test
    fun `한 코드로 너무 많이 시도하면 더 맡아 보지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        val code = issue(admin.accessToken, connection.id, mapOf("accessLevel" to "full")).issued().code
        redis.opsForValue().set("aws-install-code:attempts:${AwsInstallCodes.hash(code)}", AwsInstallCodes.MAX_ATTEMPTS.toString())

        // when & then
        complete(code).andExpect {
            status { isTooManyRequests() }
            content { string(containsString("AWS_INSTALL_TOO_MANY_ATTEMPTS")) }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    // ── 파일 내려받기에 고른 값 채우기 ────────────────────────────────────────

    @Test
    fun `템플릿 내려받기에 고른 값을 주면 그 값도 기본값으로 채운다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when
        val body = mockMvc.get("/clusters/aws/connections/${connection.id}/template") {
            authorization(admin.accessToken)
            param("accessLevel", "limited")
            param("allowedNamespaces", "ml")
        }.andExpect { status { isOk() } }.andReturn().response.getContentAsString(Charsets.UTF_8)

        // then
        body shouldContain "  ExternalId:\n    Type: String\n    Default: \"${connection.externalId}\"\n"
        body shouldContain "  AccessLevel:\n    Type: String\n    Default: \"limited\"\n"
        body shouldContain "  AllowedNamespaces:\n    Type: String\n    Default: \"ml\"\n"
        body shouldContain "  GpuNodeControl:\n    Type: String\n    Default: \"false\"\n"
    }

    @Test
    fun `템플릿 내려받기에 잘못된 값을 주면 받지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        for (params in listOf(
            mapOf("accessLevel" to "admin"),
            mapOf("accessLevel" to "full", "gpuNodeControl" to "true"),
            mapOf("accessLevel" to "limited", "allowedNamespaces" to "a\"b"),
        )) {
            // when & then
            mockMvc.get("/clusters/aws/connections/${connection.id}/template") {
                authorization(admin.accessToken)
                params.forEach { (name, value) -> param(name, value) }
            }.andExpect { status { isBadRequest() } }
        }
    }

    private fun issue(accessToken: String, connectionId: UUID, body: Map<String, Any?>): ResultActionsDsl =
        mockMvc.post("/clusters/aws/connections/$connectionId/install-code") {
            authorization(accessToken)
            contentType = MediaType.APPLICATION_JSON
            content = body.toJson()
        }

    private fun complete(code: String, accountId: String = ACCOUNT_ID): ResultActionsDsl =
        mockMvc.post("/aws/install/$code/complete") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"accountId":"$accountId"}"""
        }

    private fun ResultActionsDsl.issued(): Issued {
        val response = andReturn().response
        response.status shouldBe 200
        val json = response.getContentAsString(Charsets.UTF_8)
        fun field(name: String): String = JsonPath.read(json, "$.$name")
        return Issued(code = field("code"), command = field("command"), expiresAt = field("expiresAt"))
    }

    private fun saveEks(teamId: UUID, userId: UUID, externalId: String) {
        clusterRepository.save(
            ClusterFixture.cluster(
                registeredBy = userId,
                teamId = teamId,
                name = "prod",
                credential = credentialCipher.encrypt(
                    EksCredential(accountId = ACCOUNT_ID, externalId = externalId, region = DEFAULT_REGION, clusterName = DEFAULT_CLUSTER_NAME)
                        .toMap(),
                ),
                defaultNamespace = "kukie-app",
                provider = ClusterProvider.EKS,
                accessLevel = AccessLevel.LIMITED,
            ),
        )
    }

    private data class Issued(val code: String, val command: String, val expiresAt: String)

    companion object {
        private const val ACCOUNT_ID = "123456789012"
        private const val OTHER_ACCOUNT_ID = "210987654321"
    }
}
