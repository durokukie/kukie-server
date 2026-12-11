package com.duro.kukie.global.config.properties

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

/** 고객 AWS 계정의 KukieAccess 역할로 EKS 를 연결하는 설정. 역할 이름 규칙은 kukie-infra 의 템플릿과 같아야 한다. */
@Validated
@ConfigurationProperties(prefix = "cluster.aws")
data class ClusterAwsProperties(
    @field:NotBlank val stackName: String = "kukie-access",
    @field:NotBlank val consoleRegion: String = "ap-northeast-2",
    @field:NotEmpty val regions: List<String> = listOf("ap-northeast-2"),
    @field:NotBlank val roleNamePrefix: String = "KukieAccess-",
    @field:Min(900) @field:Max(43200) val sessionSeconds: Int = 900,
    /** 팀 값을 채워 내려줄 CloudFormation 템플릿(kukie-infra 의 kukie-access-v7.yaml 사본). 없으면 내려받기가 503 이다. */
    @field:NotBlank val templateLocation: String = "classpath:aws/kukie-access-v7.yaml",
) {
    /** 한 AWS 계정에 여러 팀이 연결해도 스택 이름이 겹치지 않게 팀마다 다른 ExternalId 를 붙인다. */
    fun stackNameFor(externalId: String): String = "$stackName-$externalId"

    /**
     * 템플릿 파일을 올려 스택을 만드는 CloudFormation 콘솔 화면. 원클릭 링크는 템플릿이 S3 에 있어야 해서 쓰지 않는다.
     * `#/stacks/create/template` 은 '새 리소스 사용(표준)' 화면이다. `#/stacks/create` 만 주면 '리소스 가져오기'를 고를 수 있어
     * 그쪽으로 가면 DeletionPolicy 가 없다는 오류로 막힌다(2026-12-11 시험).
     */
    fun createStackUrl(): String =
        "https://$consoleRegion.console.aws.amazon.com/cloudformation/home?region=$consoleRegion#/stacks/create/template"
}
