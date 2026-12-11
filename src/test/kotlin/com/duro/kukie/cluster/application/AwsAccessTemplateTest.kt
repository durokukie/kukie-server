package com.duro.kukie.cluster.application

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test

class AwsAccessTemplateTest {

    private val defaults = mapOf(
        "KukieIssuerUrl" to "https://durokukie.com/oidc/0190a8c4-0000-7000-8000-000000000001",
        "KukieSubject" to "kukie:team:0190a8c4-0000-7000-8000-000000000001",
        "ExternalId" to "kukie-0123456789abcdef",
    )

    @Test
    fun `있는 Default 는 바꾸고 없으면 Type 뒤에 넣고 나머지 글자는 그대로 둔다`() {
        val template = """
            |AWSTemplateFormatVersion: "2010-09-09"
            |Parameters:
            |  ExternalId:
            |    Type: String
            |    AllowedPattern: "^kukie-[a-z0-9]{8,40}${'$'}"
            |  KukieIssuerUrl:
            |    Type: String
            |    Default: "https://example.invalid"
            |    Description: >-
            |      여러 줄 설명
            |      Default: 처럼 보이는 줄
            |  # 주석
            |  KukieSubject: # 끝 주석
            |    Description: sub
            |    Type: String
            |  AccessLevel:
            |    Type: String
            |    Default: "full"
            |Resources:
            |  Role:
            |    Type: AWS::IAM::Role
            |    Properties:
            |      Default: 리소스 안의 같은 이름은 건드리지 않는다
            |
        """.trimMargin()

        AwsAccessTemplate.fill(template, defaults) shouldBe """
            |AWSTemplateFormatVersion: "2010-09-09"
            |Parameters:
            |  ExternalId:
            |    Type: String
            |    Default: "kukie-0123456789abcdef"
            |    AllowedPattern: "^kukie-[a-z0-9]{8,40}${'$'}"
            |  KukieIssuerUrl:
            |    Type: String
            |    Default: "https://durokukie.com/oidc/0190a8c4-0000-7000-8000-000000000001"
            |    Description: >-
            |      여러 줄 설명
            |      Default: 처럼 보이는 줄
            |  # 주석
            |  KukieSubject: # 끝 주석
            |    Description: sub
            |    Type: String
            |    Default: "kukie:team:0190a8c4-0000-7000-8000-000000000001"
            |  AccessLevel:
            |    Type: String
            |    Default: "full"
            |Resources:
            |  Role:
            |    Type: AWS::IAM::Role
            |    Properties:
            |      Default: 리소스 안의 같은 이름은 건드리지 않는다
            |
        """.trimMargin()
    }

    @Test
    fun `템플릿에 없는 파라미터가 있으면 내려주지 않는다`() {
        val template = "Parameters:\n  ExternalId:\n    Type: String\nResources: {}\n"

        shouldThrow<IllegalArgumentException> { AwsAccessTemplate.fill(template, defaults) }
    }

    @Test
    fun `YAML 을 깰 수 있는 값은 넣지 않는다`() {
        val template = "Parameters:\n  ExternalId:\n    Type: String\n"

        shouldThrow<IllegalArgumentException> { AwsAccessTemplate.fill(template, mapOf("ExternalId" to "a\"\nb")) }
    }

    @Test
    fun `패턴 값과 빈 값은 넣을 수 있다`() {
        val template = "Parameters:\n  AllowedNamespaces:\n    Type: String\n    Default: \"kukie-*\"\n" +
            "  GpuClusterPattern:\n    Type: String\n    Default: \"\"\n"

        AwsAccessTemplate.fill(template, mapOf("AllowedNamespaces" to "team-*", "GpuClusterPattern" to "")) shouldBe
            "Parameters:\n  AllowedNamespaces:\n    Type: String\n    Default: \"team-*\"\n" +
            "  GpuClusterPattern:\n    Type: String\n    Default: \"\"\n"
        AwsAccessTemplate.fill(template, mapOf("GpuClusterPattern" to "gpu-?")) shouldContain "    Default: \"gpu-?\"\n"
    }

    @Test
    fun `실제 v7 템플릿의 고른 값 파라미터는 Default 줄만 바뀐다`() {
        // given
        val original = checkNotNull(javaClass.getResource("/aws/kukie-access-v7.yaml")).readText()
        val values = mapOf(
            "AccessLevel" to "limited",
            "AllowedNamespaces" to "team-*",
            "GpuNodeControl" to "true",
            "GpuClusterPattern" to "gpu-*",
        )

        // when
        val filled = AwsAccessTemplate.fill(original, values).lines()

        // then — 네 파라미터에는 모두 Default 가 있어 줄 수는 그대로이고, 바뀐 줄은 넷뿐이다
        val originalLines = original.lines()
        filled.size shouldBe originalLines.size
        val changed = filled.indices.filter { filled[it] != originalLines[it] }
        changed.map { filled[it] } shouldBe values.values.map { "    Default: \"$it\"" }
    }

    @Test
    fun `실제 v7 템플릿에는 세 파라미터의 Type 뒤에 Default 한 줄씩만 들어가고 나머지 줄은 그대로다`() {
        // given
        val original = checkNotNull(javaClass.getResource("/aws/kukie-access-v7.yaml")).readText()
        val teamId = "5f0c2a1e-8b7d-4c3a-9e21-0a1b2c3d4e5f"
        val values = mapOf(
            "KukieIssuerUrl" to "https://durokukie.com/oidc/$teamId",
            "KukieSubject" to "kukie:team:$teamId",
            "ExternalId" to "kukie-0123456789abcdef",
        )

        // when
        val filled = AwsAccessTemplate.fill(original, values).lines()

        // then
        val originalLines = original.lines()
        filled.size shouldBe originalLines.size + 3
        val inserted = mutableListOf<Int>()
        for ((name, value) in values) {
            val typeAt = originalLines.indexOf("  $name:") + 1
            originalLines[typeAt] shouldBe "    Type: String"
            // 원본에는 Default 가 없다
            originalLines.subList(typeAt, typeAt + 4).none { it.startsWith("    Default:") } shouldBe true
            val filledTypeAt = filled.indexOf("  $name:") + 1
            filled[filledTypeAt] shouldBe "    Type: String"
            filled[filledTypeAt + 1] shouldBe "    Default: \"$value\""
            inserted += filledTypeAt + 1
        }
        // 넣은 세 줄을 빼면 원본과 글자 하나까지 같다
        filled.filterIndexed { index, _ -> index !in inserted } shouldBe originalLines
        // 템플릿의 AllowedPattern 에도 맞는다
        values.getValue("KukieIssuerUrl") shouldMatch
            Regex("^https://((dev|oci)\\.)?durokukie\\.com/oidc/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    }
}
