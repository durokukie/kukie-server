package com.duro.kukie.global.config.properties

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class ClusterPropertiesTest {

    @EnableConfigurationProperties(ClusterProperties::class)
    class Config

    private val runner = ApplicationContextRunner()
        .withUserConfiguration(Config::class.java)
        .withPropertyValues("cluster.credential-key=key")

    @Test
    fun `나가는 주소를 주지 않거나 빈 값이면 빈 목록이다`() {
        runner.run { context ->
            context.getBean(ClusterProperties::class.java).egressCidrs shouldBe emptyList()
        }
        // application.yaml 의 ${KUKIE_EGRESS_CIDRS:} 가 빈 글자로 들어온다
        runner.withPropertyValues("cluster.egress-cidrs=").run { context ->
            context.startupFailure.shouldBeNull()
            context.getBean(ClusterProperties::class.java).egressCidrs shouldBe emptyList()
        }
    }

    @Test
    fun `쉼표로 나눈 CIDR 을 목록으로 받는다`() {
        runner.withPropertyValues("cluster.egress-cidrs=147.224.209.73/32,2001:db8::1/128").run { context ->
            context.getBean(ClusterProperties::class.java).egressCidrs shouldBe listOf("147.224.209.73/32", "2001:db8::1/128")
        }
    }

    @Test
    fun `CIDR 이 아니면 서버가 뜨지 않는다`() {
        runner.withPropertyValues("cluster.egress-cidrs=147.224.209.73").run { context ->
            context.startupFailure.shouldNotBeNull()
        }
    }
}
