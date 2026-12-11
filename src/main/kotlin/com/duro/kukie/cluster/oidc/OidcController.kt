package com.duro.kukie.cluster.oidc

import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.util.UUID

/**
 * AWS STS 가 웹 아이덴티티 토큰의 서명을 확인하러 오는 주소. 인증 없이 열려 있고 공개 키만 낸다.
 * 경로 변수 이름을 teamId 로 두지 않는다 — 팀 권한 검사(TeamRoleRequired) 대상이 아닌 공개 경로다. 팀 ID 는 확인하지 않는다 — 어느 경로든 같은 공개 키라, 팀이 있는지 알려 주지 않는 편이 낫다.
 */
@RestController
@RequestMapping("/oidc/{issuerTeamId}")
class OidcController(
    private val kukieOidcIssuer: KukieOidcIssuer,
) {

    @GetMapping("/.well-known/openid-configuration", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun discovery(@PathVariable issuerTeamId: UUID): ResponseEntity<Map<String, Any>> =
        ResponseEntity.ok().cacheControl(CACHE).body(kukieOidcIssuer.discovery(issuerTeamId))

    @GetMapping("/${KukieOidcIssuer.JWKS_PATH}", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun jwks(@PathVariable issuerTeamId: UUID): ResponseEntity<Map<String, Any>> =
        ResponseEntity.ok().cacheControl(CACHE).body(kukieOidcIssuer.jwks())

    companion object {
        /** 키를 교체할 때 새 공개 키가 금방 보이도록 짧게 둔다(Cloudflare 도 이 값을 따른다). */
        private val CACHE: CacheControl = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic()
    }
}
