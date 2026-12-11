package com.duro.kukie.cluster.application

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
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
}
