package com.duro.kukie.cluster

import com.duro.kukie.cluster.application.EksCredential
import com.duro.kukie.cluster.application.port.out.AwsTarget
import com.duro.kukie.cluster.application.port.out.CredentialCipher
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.AwsConnection
import com.duro.kukie.cluster.domain.AwsConnectionRepository
import com.duro.kukie.cluster.domain.ClusterProvider
import com.duro.kukie.cluster.domain.ClusterRepository
import com.duro.kukie.cluster.exception.AwsRoleNotAssumableException
import com.duro.kukie.cluster.exception.ClusterErrorCode
import com.duro.kukie.cluster.exception.EksAccessDeniedException
import com.duro.kukie.support.FakeEksAccessGateway
import com.duro.kukie.support.FakeEksAccessGateway.Companion.DEFAULT_CLUSTER_NAME
import com.duro.kukie.support.FakeEksAccessGateway.Companion.DEFAULT_REGION
import com.duro.kukie.support.IntegrationTest
import com.duro.kukie.team.domain.TeamRole
import com.duro.kukie.team.exception.TeamErrorCode
import com.duro.kukie.user.UserFixture
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.time.LocalDateTime
import java.util.UUID

class ConnectAwsRoleIntegrationTest : IntegrationTest() {

    @Autowired
    private lateinit var awsConnectionRepository: AwsConnectionRepository

    @Autowired
    private lateinit var fakeEksAccessGateway: FakeEksAccessGateway

    @Autowired
    private lateinit var clusterRepository: ClusterRepository

    @Autowired
    private lateinit var credentialCipher: CredentialCipher

    // ── 역할 ARN 붙여 넣기 ────────────────────────────────────────

    @Test
    fun `역할 ARN 을 붙여 넣으면 역할을 맡아 본 뒤 계정과 고른 값을 저장한다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when
        connectRole(
            admin.accessToken,
            connection.id,
            roleArnOf(connection.externalId),
            accessLevel = "full",
            gpuNodeControl = true,
            gpuClusterPattern = "de*",
        ).andExpect {
            status { isOk() }
            jsonPath("$.accountId") { value(ACCOUNT_ID) }
            jsonPath("$.accessLevel") { value("full") }
            jsonPath("$.templatePath") { value("/clusters/aws/connections/${connection.id}/template") }
            jsonPath("$.stackConsoleUrl") {
                value(
                    "https://ap-northeast-2.console.aws.amazon.com/cloudformation/home?region=ap-northeast-2" +
                        "#/stacks?filteringText=kukie-access-${connection.externalId}&filteringStatus=active&viewNested=true",
                )
            }
        }

        // then
        fakeEksAccessGateway.targets shouldBe listOf(AwsTarget(accountId = ACCOUNT_ID, externalId = connection.externalId))
        awsConnectionRepository.findByExternalId(connection.externalId)!!.run {
            accountId shouldBe ACCOUNT_ID
            connectedAt.shouldNotBeNull()
            stackId.shouldBeNull()
            accessLevel shouldBe AccessLevel.FULL
            gpuControlOn(DEFAULT_CLUSTER_NAME) shouldBe true
        }
        // 이 팀에는 아직 EKS 가 없다
        fakeEksAccessGateway.accessChanges.shouldBeEmpty()
    }

    @Test
    fun `GpuNodeControl 이 true 여도 권한 레벨이 full 이 아니면 켜지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when
        connectRole(admin.accessToken, connection.id, roleArnOf(connection.externalId), "limited", true, "*")
            .andExpect { status { isOk() } }

        // then
        awsConnectionRepository.findByExternalId(connection.externalId)!!.gpuControlOn(DEFAULT_CLUSTER_NAME) shouldBe false
    }

    @Test
    fun `역할 이름이 이 연결의 ExternalId 와 다르면 맡아 보지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        for (roleArn in listOf(roleArnOf("kukie-ffffffffffffffff"), "arn:aws:iam::$ACCOUNT_ID:role/x/KukieAccess-${connection.externalId}", "nope")) {
            // when & then
            connectRole(admin.accessToken, connection.id, roleArn).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value(ClusterErrorCode.AWS_ROLE_ARN_MISMATCH.name) }
            }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
        awsConnectionRepository.findByExternalId(connection.externalId)!!.accountId.shouldBeNull()
    }

    @Test
    fun `역할을 아직 맡을 수 없으면 연결하지 않고 다시 부르면 연결한다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))
        fakeEksAccessGateway.failure = AwsRoleNotAssumableException()

        // when & then
        connectRole(admin.accessToken, connection.id, roleArnOf(connection.externalId)).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value(ClusterErrorCode.AWS_ROLE_NOT_ASSUMABLE.name) }
        }
        awsConnectionRepository.findByExternalId(connection.externalId)!!.accountId.shouldBeNull()

        // when — IAM 에 퍼진 뒤 다시
        fakeEksAccessGateway.failure = null
        connectRole(admin.accessToken, connection.id, roleArnOf(connection.externalId)).andExpect { status { isOk() } }

        // then
        awsConnectionRepository.findByExternalId(connection.externalId)!!.accountId shouldBe ACCOUNT_ID
    }

    @Test
    fun `다른 계정에 연결했던 연결이면 맡아 보지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = connected(teamId, admin.user.id, AccessLevel.LIMITED)
        connection.disconnect()
        awsConnectionRepository.save(connection)

        // when & then
        connectRole(admin.accessToken, connection.id, roleArnOf(connection.externalId, OTHER_ACCOUNT_ID)).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value(ClusterErrorCode.AWS_ACCOUNT_MISMATCH.name) }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
        awsConnectionRepository.findByExternalId(connection.externalId)!!.lastAccountId shouldBe ACCOUNT_ID
    }

    @Test
    fun `팀의 다른 연결이 이미 쓰는 계정이면 맡아 보지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        connected(teamId, admin.user.id, AccessLevel.LIMITED)
        val pending = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when & then
        connectRole(admin.accessToken, pending.id, roleArnOf(pending.externalId)).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value(ClusterErrorCode.AWS_ACCOUNT_ALREADY_CONNECTED.name) }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    @Test
    fun `팀 관리자가 아니면 연결할 수 없다`() {
        // given
        val admin = loggedInUser()
        val member = loggedInUser(UserFixture.user(email = "member@example.com"))
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN, member.user.id to TeamRole.MEMBER)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when & then
        connectRole(member.accessToken, connection.id, roleArnOf(connection.externalId)).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value(TeamErrorCode.NOT_TEAM_ADMIN.name) }
        }
        fakeEksAccessGateway.targets.shouldBeEmpty()
    }

    @Test
    fun `해제한 뒤 스택을 다시 만들면 등록해 둔 EKS 마다 옛 access entry 를 지우고 다시 붙인다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = connected(teamId, admin.user.id, AccessLevel.LIMITED)
        val externalId = connection.externalId
        connection.disconnect()
        awsConnectionRepository.save(connection)
        saveEks(teamId, admin.user.id, "데모", eksCredential(externalId), "kukie-demo")
        saveEks(teamId, admin.user.id, "앱", eksCredential(externalId), "kukie-app")
        // 다른 계정의 EKS 는 건드리지 않는다
        saveEks(teamId, admin.user.id, "다른 계정", eksCredential(externalId, accountId = OTHER_ACCOUNT_ID), "kukie-demo")
        fakeEksAccessGateway.unregisterFailure = EksAccessDeniedException()

        // when
        connectRole(admin.accessToken, connection.id, roleArnOf(externalId)).andExpect { status { isOk() } }

        // then
        val target = AwsTarget(accountId = ACCOUNT_ID, externalId = externalId)
        val changes = fakeEksAccessGateway.accessChanges
        val unregisterAt = changes.indexOf(FakeEksAccessGateway.Unregistration(target, DEFAULT_REGION, DEFAULT_CLUSTER_NAME, emptySet()))
        // 옛 entry 지우기가 거부되어도(이미 지웠다) 다시 붙인다
        fakeEksAccessGateway.registrations shouldContainExactlyInAnyOrder listOf(
            FakeEksAccessGateway.Registration(target, DEFAULT_REGION, DEFAULT_CLUSTER_NAME, "kukie-demo"),
            FakeEksAccessGateway.Registration(target, DEFAULT_REGION, DEFAULT_CLUSTER_NAME, "kukie-app"),
        )
        changes.withIndex().filter { it.value is FakeEksAccessGateway.Registration }.forEach { (it.index > unregisterAt) shouldBe true }
        awsConnectionRepository.findByExternalId(externalId)!!.run {
            accountId shouldBe ACCOUNT_ID
            lastAccountId.shouldBeNull()
        }
    }

    @Test
    fun `연결된 연결에 다른 레벨로 다시 붙여 넣으면 등록된 EKS 마다 정책을 바꿔 붙인다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = connected(teamId, admin.user.id, AccessLevel.LIMITED)
        val externalId = connection.externalId
        val demo = saveEks(teamId, admin.user.id, "데모", eksCredential(externalId), "kukie-demo")
        val other = saveEks(teamId, admin.user.id, "다른 EKS", eksCredential(externalId, clusterName = "other"), "kukie-demo")

        // when
        connectRole(admin.accessToken, connection.id, roleArnOf(externalId), accessLevel = "full").andExpect { status { isOk() } }

        // then
        val target = AwsTarget(accountId = ACCOUNT_ID, externalId = externalId)
        fakeEksAccessGateway.levelChanges shouldContainExactlyInAnyOrder listOf(
            FakeEksAccessGateway.LevelChange(target, DEFAULT_REGION, DEFAULT_CLUSTER_NAME, setOf("kukie-demo"), AccessLevel.FULL),
            FakeEksAccessGateway.LevelChange(target, DEFAULT_REGION, "other", setOf("kukie-demo"), AccessLevel.FULL),
        )
        fakeEksAccessGateway.registrations.shouldBeEmpty()
        listOf(demo, other).map { clusterRepository.findByIdOrNull(it)!!.accessLevel } shouldBe listOf(AccessLevel.FULL, AccessLevel.FULL)
    }

    @Test
    fun `레벨이 그대로면 다시 붙여 넣어도 access entry 를 건드리지 않는다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = connected(teamId, admin.user.id, AccessLevel.LIMITED)
        saveEks(teamId, admin.user.id, "데모", eksCredential(connection.externalId), "kukie-demo")

        // when
        connectRole(admin.accessToken, connection.id, roleArnOf(connection.externalId)).andExpect { status { isOk() } }

        // then
        fakeEksAccessGateway.accessChanges.shouldBeEmpty()
        fakeEksAccessGateway.levelChanges.shouldBeEmpty()
    }

    // ── 템플릿 내려받기 ────────────────────────────────────────

    @Test
    fun `팀 값을 기본값으로 채운 템플릿 파일을 내려준다`() {
        // given
        val admin = loggedInUser()
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when
        val response = mockMvc.get("/clusters/aws/connections/${connection.id}/template") {
            authorization(admin.accessToken)
        }.andExpect {
            status { isOk() }
            header { string("Content-Disposition", "attachment; filename=\"kukie-access-${connection.externalId}.yaml\"") }
        }.andReturn().response

        // then
        response.contentType!! shouldContain "application/yaml"
        val body = response.getContentAsString(Charsets.UTF_8)
        body shouldContain "  KukieIssuerUrl:\n    Type: String\n    Default: \"http://localhost:5173/oidc/$teamId\"\n"
        body shouldContain "  KukieSubject:\n    Type: String\n    Default: \"kukie:team:$teamId\"\n"
        body shouldContain "  ExternalId:\n    Type: String\n    Default: \"${connection.externalId}\"\n"
        // 실제 v7 템플릿이다. 다른 파라미터와 출력은 그대로다
        body shouldContain "    Default: \"full\"\n"
        body shouldContain "  RoleArn:\n"
    }

    @Test
    fun `팀 관리자가 아니면 템플릿을 받을 수 없다`() {
        // given
        val admin = loggedInUser()
        val member = loggedInUser(UserFixture.user(email = "member@example.com"))
        val teamId = savedTeam(admin.user.id to TeamRole.ADMIN, member.user.id to TeamRole.MEMBER)
        val connection = awsConnectionRepository.save(AwsConnection(teamId = teamId, createdBy = admin.user.id))

        // when & then
        mockMvc.get("/clusters/aws/connections/${connection.id}/template") {
            authorization(member.accessToken)
        }.andExpect { status { isForbidden() } }
    }

    // ── OIDC discovery ────────────────────────────────────────

    @Test
    fun `OIDC discovery 와 JWKS 는 로그인 없이 팀 주소로 열린다`() {
        val teamId = UUID.randomUUID()

        mockMvc.get("/oidc/$teamId/.well-known/openid-configuration").andExpect {
            status { isOk() }
            header { string("Cache-Control", "max-age=300, public") }
            jsonPath("$.issuer") { value("http://localhost:5173/oidc/$teamId") }
            jsonPath("$.jwks_uri") { value("http://localhost:5173/oidc/$teamId/jwks.json") }
            jsonPath("$.id_token_signing_alg_values_supported[0]") { value("ES256") }
        }
        mockMvc.get("/oidc/$teamId/jwks.json").andExpect {
            status { isOk() }
            jsonPath("$.keys[0].kty") { value("EC") }
            jsonPath("$.keys[0].alg") { value("ES256") }
            jsonPath("$.keys[0].use") { value("sig") }
            jsonPath("$.keys[0].d") { doesNotExist() }
        }
        mockMvc.get("/oidc/not-a-team/jwks.json").andExpect { status { isBadRequest() } }
    }

    private fun connectRole(
        accessToken: String,
        connectionId: UUID,
        roleArn: String,
        accessLevel: String = "limited",
        gpuNodeControl: Boolean = false,
        gpuClusterPattern: String? = null,
    ): ResultActionsDsl = mockMvc.post("/clusters/aws/connections/$connectionId/role") {
        authorization(accessToken)
        contentType = MediaType.APPLICATION_JSON
        content = mapOf(
            "roleArn" to roleArn,
            "accessLevel" to accessLevel,
            "gpuNodeControl" to gpuNodeControl,
            "gpuClusterPattern" to gpuClusterPattern,
        ).toJson()
    }

    private fun roleArnOf(externalId: String, accountId: String = ACCOUNT_ID) = "arn:aws:iam::$accountId:role/KukieAccess-$externalId"

    private fun eksCredential(
        externalId: String,
        accountId: String = ACCOUNT_ID,
        clusterName: String = DEFAULT_CLUSTER_NAME,
    ) = EksCredential(accountId = accountId, externalId = externalId, region = DEFAULT_REGION, clusterName = clusterName)

    private fun saveEks(teamId: UUID, userId: UUID, name: String, credential: EksCredential, namespace: String): UUID =
        clusterRepository.save(
            ClusterFixture.cluster(
                registeredBy = userId,
                teamId = teamId,
                name = name,
                credential = credentialCipher.encrypt(credential.toMap()),
                defaultNamespace = namespace,
                provider = ClusterProvider.EKS,
                accessLevel = AccessLevel.LIMITED,
            ),
        ).id

    /** 역할 ARN 으로 연결을 마친 것처럼 계정·레벨을 채운다. */
    private fun connected(teamId: UUID, userId: UUID, accessLevel: AccessLevel): AwsConnection {
        val connection = AwsConnection(teamId = teamId, createdBy = userId)
        connection.connect(ACCOUNT_ID, LocalDateTime.now(), null, accessLevel)
        return awsConnectionRepository.save(connection)
    }

    companion object {
        private const val ACCOUNT_ID = "123456789012"
        private const val OTHER_ACCOUNT_ID = "210987654321"
    }
}
