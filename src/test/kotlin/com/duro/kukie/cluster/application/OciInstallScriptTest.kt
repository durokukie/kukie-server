package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.oidc.KukieOidcIssuer
import com.duro.kukie.global.config.properties.KukieOidcProperties
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.TimeUnit

class OciInstallScriptTest {

    private val teamId = UUID.fromString("0190a8c4-0000-7000-8000-0123456789ab")
    private val script = OciInstallScript(KukieOidcIssuer(KukieOidcProperties(issuerBaseUrl = "https://dev.durokukie.com/oidc")))
    private val installUrl = OciInstallScript.installUrl("https://dev.durokukie.com/", "abc_-DEF")

    @TempDir
    lateinit var dir: Path

    @Test
    fun `연결 스크립트에 주소와 이름과 팀 발급자를 채우고 bash 로 읽힌다`() {
        // when
        val rendered = script.install(installUrl, teamId)

        // then
        installUrl shouldBe "https://dev.durokukie.com/api/oci/install/abc_-DEF"
        rendered shouldContain "NAME='kukie-0123456789ab'\n"
        rendered shouldContain "ISSUER='https://dev.durokukie.com/oidc/$teamId'\n"
        rendered shouldContain "SUBJECT='kukie:team:$teamId'\n"
        rendered shouldContain "KEY_MODE='jwks'\n"
        rendered shouldContain "JWKS_URL='https://dev.durokukie.com/oidc/$teamId/jwks.json'\n"
        rendered shouldContain "PUBLIC_CERTIFICATE=''\n"
        rendered shouldNotContain "{{"
        run(listOf("bash", "-n", write("install.sh", rendered).toString())).first shouldBe 0
    }

    @Test
    fun `셸이 특별히 읽는 글자가 든 주소나 Kukie 이름이 아닌 값은 넣지 않는다`() {
        shouldThrow<IllegalArgumentException> { script.install("https://a.com/'; id; '", teamId) }
        shouldThrow<IllegalArgumentException> { script.uninstall("kukie-0123456789ab; id") }
        shouldThrow<IllegalArgumentException> { script.uninstall("other") }
    }

    @Test
    fun `처음 돌리면 사용자·그룹·정책·앱·신뢰 설정을 만들고 secret 은 화면에 내지 않고 본문으로만 보낸다`() {
        assumeTrue(hasJq())

        // when
        val (exit, output) = runInstall(existing = false, scope = "tenancy")

        // then
        exit shouldBe 0
        output shouldContain "Kukie: 연결했습니다"
        output shouldNotContain SECRET
        val calls = log()
        calls shouldContain "identity-domains user create --endpoint $DOMAIN"
        calls shouldContain "--ext-user-user {\"serviceUser\": true}"
        calls shouldContain "iam group create --region ap-chuncheon-1 --compartment-id $TENANCY --name kukie-0123456789ab"
        calls shouldContain "iam group add-user --region ap-chuncheon-1 --group-id ocid1.group.oc1..group --user-id ocid1.user.oc1..user"
        calls shouldContain "iam policy create --region ap-chuncheon-1 --compartment-id $TENANCY --name kukie-0123456789ab"
        calls shouldContain "app-status-changer put --endpoint $DOMAIN --app-status-changer-id app-scim-id"
        calls shouldContain "--public-key-endpoint https://dev.durokukie.com/oidc/$teamId/jwks.json"
        calls shouldContain "--oauth-clients [\"client-id-123\"]"
        calls shouldContain "--impersonation-service-users [{\"rule\":\"sub eq kukie:team:$teamId\",\"value\":\"user-scim-id\"}]"
        calls shouldNotContain SECRET
        Files.readString(dir.resolve("statements.json")) shouldContain
            "Allow group id ocid1.group.oc1..group to manage clusters in tenancy where all {request.permission != 'CLUSTER_DELETE', " +
            "request.permission != 'CLUSTER_UPDATE', request.permission != 'CLUSTER_CREATE'}"
        val body = JsonMapper.builder().build().readTree(Files.readString(dir.resolve("body.json")))
        body.path("tenancyId").asString() shouldBe TENANCY
        body.path("homeRegion").asString() shouldBe "ap-chuncheon-1"
        body.path("regions").toList().map { it.asString() } shouldBe listOf("ap-chuncheon-1", "ap-seoul-1")
        body.path("domainUrl").asString() shouldBe DOMAIN
        body.path("compartmentId").asString() shouldBe TENANCY
        body.path("serviceUserId").asString() shouldBe "ocid1.user.oc1..user"
        body.path("clientId").asString() shouldBe "client-id-123"
        body.path("clientSecret").asString() shouldBe SECRET
        body.path("trustId").asString() shouldBe "trust-new"
        Files.readString(dir.resolve("curl-args")) shouldNotContain SECRET
    }

    @Test
    fun `다시 돌리면 있는 것을 쓰고 정책은 고치며 신뢰 설정은 지우고 새로 만든다`() {
        assumeTrue(hasJq())

        // when
        val (exit, _) = runInstall(existing = true, scope = COMPARTMENT)

        // then
        exit shouldBe 0
        val calls = log()
        calls shouldNotContain "user create"
        calls shouldNotContain "group create"
        calls shouldNotContain "group add-user"
        calls shouldNotContain "app create"
        calls shouldContain "iam policy update --region ap-chuncheon-1 --policy-id ocid1.policy.oc1..policy"
        // OCI 는 statements 를 바꿀 때 version-date 도 함께 요구한다(2026-12-12 실제 Cloud Shell 에서 거절됨)
        calls shouldContain "--version-date"
        calls shouldContain "identity-propagation-trust delete --endpoint $DOMAIN --identity-propagation-trust-id trust-old"
        Files.readString(dir.resolve("statements.json")) shouldContain "to inspect compartments in compartment id $COMPARTMENT"
        JsonMapper.builder().build().readTree(Files.readString(dir.resolve("body.json"))).path("compartmentId").asString() shouldBe COMPARTMENT
    }

    @Test
    fun `지우기 스크립트는 이름이 같은 신뢰 설정·앱·정책·그룹·사용자를 지운다`() {
        assumeTrue(hasJq())

        // when
        val (exit, output) = runScript(script.uninstall("kukie-0123456789ab"), existing = true, scope = "tenancy")

        // then
        exit shouldBe 0
        output shouldContain "모두 지웠습니다"
        val calls = log()
        calls shouldContain "identity-propagation-trust delete --endpoint $DOMAIN --identity-propagation-trust-id trust-old"
        calls shouldContain "app-status-changer put --endpoint $DOMAIN --app-status-changer-id app-scim-id --schemas"
        calls shouldContain "--active false"
        calls shouldContain "app delete --endpoint $DOMAIN --app-id app-scim-id"
        calls shouldContain "iam policy delete --region ap-chuncheon-1 --policy-id ocid1.policy.oc1..policy"
        calls shouldContain "iam group remove-user --region ap-chuncheon-1 --group-id ocid1.group.oc1..group --user-id ocid1.user.oc1..user"
        calls shouldContain "iam group delete --region ap-chuncheon-1 --group-id ocid1.group.oc1..group"
        calls shouldContain "identity-domains user delete --endpoint $DOMAIN --user-id user-scim-id"
    }

    private fun runInstall(existing: Boolean, scope: String) = runScript(script.install(installUrl, teamId), existing, scope)

    /** oci·curl 을 가짜로 두고(jq 는 진짜) 스크립트를 끝까지 돌린다. 가짜 oci 는 부른 인자를 oci.log 에 남긴다. */
    private fun runScript(rendered: String, existing: Boolean, scope: String): Pair<Int, String> {
        val bin = Files.createDirectories(dir.resolve("bin"))
        write("bin/oci", fakeOci(existing), executable = true)
        write("bin/curl", FAKE_CURL, executable = true)
        val file = write("script.sh", rendered)
        val env = mapOf(
            "PATH" to "$bin:${System.getenv("PATH")}",
            "FAKE" to dir.toString(),
            "KUKIE_OCI_TENANCY" to TENANCY,
            "KUKIE_OCI_COMPARTMENT" to scope,
        )
        return run(listOf("bash", file.toString()), env)
    }

    private fun fakeOci(existing: Boolean): String {
        val found = if (existing) "true" else "false"
        return """
            |#!/usr/bin/env bash
            |printf '%s\n' "${'$'}*" >>"${'$'}FAKE/oci.log"
            |existing=$found
            |args="${'$'}*"
            |case "${'$'}args" in
            |  "iam region-subscription list"*) echo '{"data":[{"region-name":"ap-chuncheon-1","is-home-region":true,"status":"READY"},{"region-name":"ap-seoul-1","is-home-region":false,"status":"READY"}]}' ;;
            |  "iam domain list"*) echo '{"data":[{"display-name":"Default","url":"$DOMAIN:443"}]}' ;;
            |  "iam compartment get"*) echo '{"data":{"name":"prod"}}' ;;
            |  "identity-domains users list"*) ${'$'}existing && echo '{"data":{"resources":[{"id":"user-scim-id","ocid":"ocid1.user.oc1..user"}]}}' || echo '{"data":{"resources":[]}}' ;;
            |  "identity-domains user create"*) echo '{"data":{"id":"user-scim-id","ocid":"ocid1.user.oc1..user"}}' ;;
            |  "iam group list-users"*) ${'$'}existing && echo '{"data":[{"id":"ocid1.user.oc1..user"}]}' || true ;;
            |  "iam group list"*) ${'$'}existing && echo '{"data":[{"id":"ocid1.group.oc1..group"}]}' || true ;;
            |  "iam group create"*) echo '{"data":{"id":"ocid1.group.oc1..group"}}' ;;
            |  "iam policy list"*) ${'$'}existing && echo '{"data":[{"id":"ocid1.policy.oc1..policy"}]}' || true ;;
            |  "iam policy create"* | "iam policy update"*)
            |    for a in "${'$'}@"; do case "${'$'}a" in file://*) cp "${'$'}{a#file://}" "${'$'}FAKE/statements.json" ;; esac; done
            |    echo '{"data":{}}' ;;
            |  "identity-domains apps list"*) ${'$'}existing && echo '{"data":{"resources":[{"id":"app-scim-id"}]}}' || echo '{"data":{"resources":[]}}' ;;
            |  "identity-domains app create"*) echo '{"data":{"id":"app-scim-id"}}' ;;
            |  "identity-domains app get"*) echo '{"data":{"name":"client-id-123","client-secret":"$SECRET"}}' ;;
            |  "identity-domains identity-propagation-trust list"*) ${'$'}existing && echo '{"data":{"resources":[{"id":"trust-old"}]}}' || echo '{"data":{"resources":[]}}' ;;
            |  "identity-domains identity-propagation-trust create"*) echo '{"data":{"id":"trust-new"}}' ;;
            |  *) ;;
            |esac
            |""".trimMargin()
    }

    private fun log(): String = Files.readString(dir.resolve("oci.log"))

    private fun write(name: String, content: String, executable: Boolean = false): Path {
        val file = dir.resolve(name)
        Files.writeString(file, content)
        if (executable) Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"))
        return file
    }

    private fun run(command: List<String>, env: Map<String, String> = emptyMap()): Pair<Int, String> {
        val builder = ProcessBuilder(command).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.from(java.io.File("/dev/null")))
        builder.environment().putAll(env)
        val process = builder.start()
        val output = process.inputStream.readAllBytes().decodeToString()
        check(process.waitFor(60, TimeUnit.SECONDS)) { "bash 가 끝나지 않았습니다" }
        return process.exitValue() to output
    }

    private fun hasJq(): Boolean = runCatching { run(listOf("jq", "--version")).first == 0 }.getOrDefault(false)

    private companion object {
        const val TENANCY = "ocid1.tenancy.oc1..aaaaaaaatenancy"
        const val COMPARTMENT = "ocid1.compartment.oc1..aaaaaaaacompartment"
        const val DOMAIN = "https://idcs-0123456789abcdef0123456789abcdef.identity.oraclecloud.com"
        const val SECRET = "idcscs-super-secret"

        // 표준 입력(본문)을 남기고, 명령 줄 인자를 따로 남겨 secret 이 없는지 본다
        // 스크립트는 -o <파일> -w '%{http_code}' 로 응답 본문과 상태 코드를 따로 받는다(Cloud Shell 의 오래된 curl 에 --fail-with-body 가 없다)
        val FAKE_CURL = """
            |#!/usr/bin/env bash
            |printf '%s\n' "${'$'}*" >"${'$'}FAKE/curl-args"
            |out=
            |while [ "${'$'}#" -gt 0 ]; do [ "${'$'}1" = -o ] && out="${'$'}2"; shift; done
            |cat >"${'$'}FAKE/body.json"
            |echo 'Kukie: 연결했습니다' >"${'$'}out"
            |printf 200
            |""".trimMargin()
    }
}
