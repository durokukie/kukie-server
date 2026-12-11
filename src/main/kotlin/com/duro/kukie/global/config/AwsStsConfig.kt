package com.duro.kukie.global.config

import com.duro.kukie.global.config.properties.AwsProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.sts.StsClient
import java.time.Duration

/**
 * 고객 역할을 맡는 STS 클라이언트. AssumeRoleWithWebIdentity 는 서명하지 않는 호출이라 우리 AWS 자격 증명이 없어도 된다 —
 * 익명으로 두어 기본 자격 증명 체인(IRSA 등)을 찾지 않게 한다.
 */
@Configuration
class AwsStsConfig {

    @Bean
    fun stsClient(awsProperties: AwsProperties): StsClient =
        StsClient.builder()
            .region(Region.of(awsProperties.region))
            .credentialsProvider(AnonymousCredentialsProvider.create())
            .overrideConfiguration { it.apiCallTimeout(API_CALL_TIMEOUT) }
            .build()

    companion object {
        private val API_CALL_TIMEOUT: Duration = Duration.ofSeconds(10)
    }
}
