#!/usr/bin/env bash
# Kukie: OCI Cloud Shell 에서 이 테넌시를 Kukie 에 연결한다(Oracle 계정 연결). 테넌시·identity domain 관리자가 돌린다.
# Kukie 서버가 연결 코드마다 이 파일의 칸(중괄호 두 겹)을 채워 준다(코드·주소·팀 발급자만 들어 있고 비밀 값은 없다).
#
#  1. 테넌시·홈 리전·구독한 리전·Default identity domain 주소를 읽는다
#  2. 범위: AWS 계정 연결처럼 기본은 묻지 않고 테넌시 전체다. 좁히려면 KUKIE_OCI_COMPARTMENT=<컴파트먼트 OCID>, 목록에서 고르려면 KUKIE_OCI_COMPARTMENT=ask
#  3. Kukie 전용 서비스 사용자·그룹·IAM 정책(OKE 관리, 단 클러스터 만들기·고치기·지우기는 뺀다)을 만든다
#  4. 기밀 앱(client credentials)과, Kukie 팀 토큰을 그 서비스 사용자로 맞바꾸게 하는 Identity Propagation Trust 를 만든다
#  5. Kukie 에 알린다. Kukie 가 실제로 토큰을 맞바꾸고 OKE 목록을 읽어 본 뒤 저장한다
#
# 다시 돌려도 된다(같은 이름이 있으면 그대로 쓰거나 고친다). client secret 은 화면·명령 줄에 내지 않고 표준 입력으로만 보낸다.
# 지울 때는 Kukie 화면의 [연결 해제] 가 주는 명령을 돌린다.
set -euo pipefail

KUKIE_INSTALL_URL='{{INSTALL_URL}}'
NAME='{{NAME}}'
ISSUER='{{ISSUER}}'
SUBJECT='{{SUBJECT}}'
KEY_MODE='{{KEY_MODE}}'
JWKS_URL='{{JWKS_URL}}'
PUBLIC_CERTIFICATE='{{PUBLIC_CERTIFICATE}}'

say() { printf 'Kukie: %s\n' "$*"; }
die() {
  printf 'Kukie: %s\n' "$*" >&2
  exit 1
}

for tool in oci curl jq; do
  command -v "$tool" >/dev/null 2>&1 || die "$tool 명령이 없습니다. OCI 콘솔의 Cloud Shell 에서 실행해 주세요."
done

umask 077
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

# Kukie 에 JSON 을 보낸다. OCI Cloud Shell 의 curl 은 오래돼 --fail-with-body 가 없어, 상태 코드를 직접 보고 503 이면 다시 보낸다.
# 본문(비밀값 포함)은 표준 입력으로만 넘긴다. $1 = 주소, $2 = 최대 시도 횟수
post_json() {
  local body attempt=1 code
  body=$(cat)
  while :; do
    code=$(printf '%s' "$body" | curl -sS -o "$WORK/response" -w '%{http_code}' -H 'Content-Type: application/json' --data-binary @- "$1") || code=000
    if [ "${code:0:1}" = 2 ]; then cat "$WORK/response"; return 0; fi
    if [ "$code" = 503 ] && [ "$attempt" -lt "$2" ]; then attempt=$((attempt + 1)); sleep 5; continue; fi
    cat "$WORK/response" 2>/dev/null; return 1
  done
}

# 사용자에게 묻는다. 스크립트를 <(curl …) 로 받아 돌리므로 터미널(/dev/tty)에서 읽는다
ask() {
  local answer
  if { : </dev/tty; } 2>/dev/null; then
    read -r -p "$1" answer </dev/tty || answer=
  else
    read -r -p "$1" answer || answer=
  fi
  printf '%s' "$answer"
}

# oci 는 목록이 비면 아무것도 찍지 않는다
oci_json() {
  local out
  out=$("$@" </dev/null 2>"$WORK/oci-error") || return 1
  [ -n "$out" ] || out='{}'
  printf '%s' "$out"
}

oci_fail() { die "$1: $(tail -n 3 "$WORK/oci-error")"; }

# ── 1. 테넌시 ────────────────────────────────────────────────
TENANCY="${KUKIE_OCI_TENANCY:-${OCI_TENANCY:-}}"
case "$TENANCY" in
  ocid1.tenancy.*) ;;
  *) die "테넌시 OCID 를 찾지 못했습니다. OCI 콘솔의 Cloud Shell 에서 실행해 주세요." ;;
esac

oci_json oci iam region-subscription list --tenancy-id "$TENANCY" >"$WORK/regions.json" ||
  oci_fail "구독한 리전을 읽지 못했습니다"
HOME_REGION=$(jq -r '[.data // [] | .[] | select(."is-home-region" == true) | ."region-name"][0] // empty' "$WORK/regions.json")
[ -n "$HOME_REGION" ] || die "홈 리전을 찾지 못했습니다."
REGIONS=$(jq -c '[.data // [] | .[] | select((.status // "READY") == "READY") | ."region-name"]' "$WORK/regions.json")

DOMAIN_URL="${KUKIE_OCI_DOMAIN_URL:-}"
if [ -z "$DOMAIN_URL" ]; then
  oci_json oci iam domain list --compartment-id "$TENANCY" --region "$HOME_REGION" --lifecycle-state ACTIVE --all >"$WORK/domains.json" ||
    oci_fail "identity domain 을 읽지 못했습니다"
  DOMAIN_URL=$(jq -r '[.data // [] | .[] | select(."display-name" == "Default") | .url][0] // empty' "$WORK/domains.json")
fi
DOMAIN_URL="${DOMAIN_URL%/}"
DOMAIN_URL="${DOMAIN_URL%:443}"
case "$DOMAIN_URL" in
  https://idcs-*.identity.oraclecloud.com) ;;
  *) die "Default identity domain 을 찾지 못했습니다. identity domain 이 없는 옛 테넌시는 아직 연결할 수 없습니다." ;;
esac
DOMAIN=(--endpoint "$DOMAIN_URL")
IN_HOME=(--region "$HOME_REGION")

# ── 2. 범위 ──────────────────────────────────────────────────
SCOPE="${KUKIE_OCI_COMPARTMENT:-tenancy}"
if [ "$SCOPE" = ask ]; then
  printf '\n'
  say "Kukie 에 줄 범위를 고르세요. 범위 안의 OKE 클러스터를 Kukie 가 관리합니다(클러스터 만들기·고치기·지우기는 빼고)."
  printf '   1) 테넌시 전체 (기본)\n   2) 컴파트먼트 하나\n\n'
  answer=$(ask "번호 [1]: ")
  case "$answer" in
    '' | 1) SCOPE=tenancy ;;
    2)
      oci_json oci iam compartment list --compartment-id "$TENANCY" --compartment-id-in-subtree true \
        --access-level ACCESSIBLE --lifecycle-state ACTIVE --all >"$WORK/compartments.json" ||
        oci_fail "컴파트먼트 목록을 읽지 못했습니다"
      jq -r '.data // [] | .[] | [.id, .name] | @tsv' "$WORK/compartments.json" >"$WORK/compartments.tsv"
      count=$(wc -l <"$WORK/compartments.tsv" | tr -d ' ')
      [ "$count" -gt 0 ] || die "고를 컴파트먼트가 없습니다. 테넌시 전체(1)로 다시 실행해 주세요."
      printf '\n'
      n=0
      while IFS=$'\t' read -r _ name; do
        n=$((n + 1))
        printf '  %3d) %s\n' "$n" "$name"
      done <"$WORK/compartments.tsv"
      printf '\n'
      answer=$(ask "컴파트먼트 번호(1-$count): ")
      case "$answer" in
        '' | *[!0-9]*) die "번호를 고르지 않아 마쳤습니다. 같은 명령을 다시 붙여 넣어 주세요." ;;
      esac
      pick=$((10#$answer))
      { [ "$pick" -ge 1 ] && [ "$pick" -le "$count" ]; } || die "1부터 $count 사이의 번호여야 합니다."
      SCOPE=$(sed -n "${pick}p" "$WORK/compartments.tsv" | cut -f1)
      ;;
    *) die "1 또는 2 를 골라 주세요." ;;
  esac
fi
case "$SCOPE" in
  tenancy | "$TENANCY")
    COMPARTMENT="$TENANCY"
    WHERE=tenancy
    say "범위: 테넌시 전체"
    ;;
  ocid1.compartment.*)
    COMPARTMENT="$SCOPE"
    WHERE="compartment id $COMPARTMENT"
    oci_json oci iam compartment get --compartment-id "$COMPARTMENT" >"$WORK/compartment.json" ||
      oci_fail "컴파트먼트 $COMPARTMENT 를 읽지 못했습니다"
    say "범위: 컴파트먼트 $(jq -r '.data.name // empty' "$WORK/compartment.json")"
    ;;
  *) die "KUKIE_OCI_COMPARTMENT 는 tenancy 또는 컴파트먼트 OCID(ocid1.compartment.…)여야 합니다: $SCOPE" ;;
esac

# ── 3. 서비스 사용자·그룹·정책 ─────────────────────────────────
say "Kukie 전용 서비스 사용자($NAME)를 준비하는 중입니다…"
oci_json oci identity-domains users list "${DOMAIN[@]}" --filter "userName eq \"$NAME\"" --attributes "id,ocid,userName" >"$WORK/user.json" ||
  oci_fail "사용자 목록을 읽지 못했습니다"
USER_ID=$(jq -r '.data.resources[0].id // empty' "$WORK/user.json")
USER_OCID=$(jq -r '.data.resources[0].ocid // empty' "$WORK/user.json")
if [ -z "$USER_ID" ]; then
  oci_json oci identity-domains user create "${DOMAIN[@]}" \
    --schemas '["urn:ietf:params:scim:schemas:core:2.0:User","urn:ietf:params:scim:schemas:oracle:idcs:extension:user:User"]' \
    --user-name "$NAME" --name '{"familyName":"Kukie"}' \
    --description "Kukie 가 OKE 를 관리할 때 쓰는 서비스 사용자(비밀번호·API 키 없음)" \
    --ext-user-user '{"serviceUser": true}' >"$WORK/user.json" || oci_fail "서비스 사용자를 만들지 못했습니다"
  USER_ID=$(jq -r '.data.id // empty' "$WORK/user.json")
  USER_OCID=$(jq -r '.data.ocid // empty' "$WORK/user.json")
fi
[ -n "$USER_ID" ] && [ -n "$USER_OCID" ] || die "서비스 사용자의 ID 를 읽지 못했습니다."

oci_json oci iam group list --compartment-id "$TENANCY" --name "$NAME" --all >"$WORK/group.json" ||
  oci_fail "그룹 목록을 읽지 못했습니다"
GROUP_ID=$(jq -r '.data[0].id // empty' "$WORK/group.json")
if [ -z "$GROUP_ID" ]; then
  oci_json oci iam group create "${IN_HOME[@]}" --compartment-id "$TENANCY" --name "$NAME" \
    --description "Kukie 서비스 사용자 그룹" >"$WORK/group.json" || oci_fail "그룹을 만들지 못했습니다"
  GROUP_ID=$(jq -r '.data.id // empty' "$WORK/group.json")
fi
[ -n "$GROUP_ID" ] || die "그룹 ID 를 읽지 못했습니다."

member=0
for _ in $(seq 10); do
  oci_json oci iam group list-users --compartment-id "$TENANCY" --group-id "$GROUP_ID" --all >"$WORK/members.json" ||
    oci_fail "그룹 구성원을 읽지 못했습니다"
  if [ "$(jq --arg user "$USER_OCID" '[.data // [] | .[] | select(.id == $user)] | length' "$WORK/members.json")" -gt 0 ]; then
    member=1
    break
  fi
  # 방금 만든 사용자는 IAM 에 보이기까지 몇 초 걸린다
  oci iam group add-user "${IN_HOME[@]}" --group-id "$GROUP_ID" --user-id "$USER_OCID" >/dev/null 2>"$WORK/oci-error" && {
    member=1
    break
  }
  sleep 3
done
[ "$member" = 1 ] || oci_fail "서비스 사용자를 그룹에 넣지 못했습니다"

jq -n --arg group "$GROUP_ID" --arg where "$WHERE" '[
  "Allow group id \($group) to manage clusters in \($where) where all {request.permission != '"'"'CLUSTER_DELETE'"'"', request.permission != '"'"'CLUSTER_UPDATE'"'"', request.permission != '"'"'CLUSTER_CREATE'"'"'}",
  "Allow group id \($group) to inspect compartments in \($where)"
]' >"$WORK/statements.json"
oci_json oci iam policy list --compartment-id "$TENANCY" --name "$NAME" --all >"$WORK/policy.json" ||
  oci_fail "정책 목록을 읽지 못했습니다"
POLICY_ID=$(jq -r '.data[0].id // empty' "$WORK/policy.json")
if [ -n "$POLICY_ID" ]; then
  # statements 를 바꿀 때 OCI 는 version-date 도 함께 요구한다(빈 값 = 최신 정책 문법)
  oci_json oci iam policy update "${IN_HOME[@]}" --policy-id "$POLICY_ID" --statements "file://$WORK/statements.json" --version-date "" --force \
    >/dev/null || oci_fail "IAM 정책을 고치지 못했습니다"
else
  oci_json oci iam policy create "${IN_HOME[@]}" --compartment-id "$TENANCY" --name "$NAME" \
    --description "Kukie: OKE 관리(클러스터 만들기·고치기·지우기 제외)" \
    --statements "file://$WORK/statements.json" >/dev/null || oci_fail "IAM 정책을 만들지 못했습니다"
fi
say "IAM 정책 $NAME 을(를) 적용했습니다."

# ── 4. 기밀 앱과 신뢰 설정 ──────────────────────────────────────
oci_json oci identity-domains apps list "${DOMAIN[@]}" --filter "displayName eq \"$NAME\"" --attributes "id,displayName" >"$WORK/app.json" ||
  oci_fail "앱 목록을 읽지 못했습니다"
APP_ID=$(jq -r '.data.resources[0].id // empty' "$WORK/app.json")
if [ -z "$APP_ID" ]; then
  oci_json oci identity-domains app create "${DOMAIN[@]}" \
    --schemas '["urn:ietf:params:scim:schemas:oracle:idcs:App"]' \
    --display-name "$NAME" --description "Kukie 토큰 교환용 기밀 앱(client credentials)" \
    --based-on-template '{"value":"CustomWebAppTemplateId"}' \
    --is-o-auth-client true --client-type confidential --allowed-grants '["client_credentials"]' \
    >"$WORK/app.json" || oci_fail "기밀 앱을 만들지 못했습니다"
  APP_ID=$(jq -r '.data.id // empty' "$WORK/app.json")
fi
[ -n "$APP_ID" ] || die "기밀 앱 ID 를 읽지 못했습니다."
oci_json oci identity-domains app-status-changer put "${DOMAIN[@]}" --app-status-changer-id "$APP_ID" \
  --schemas '["urn:ietf:params:scim:schemas:oracle:idcs:AppStatusChanger"]' --active true --force >/dev/null ||
  oci_fail "기밀 앱을 켜지 못했습니다"
# client secret 은 이 파일에만 두고 셸 변수·명령 줄에 꺼내지 않는다
oci_json oci identity-domains app get "${DOMAIN[@]}" --app-id "$APP_ID" --attributes "name,clientSecret" >"$WORK/app-secret.json" ||
  oci_fail "기밀 앱을 읽지 못했습니다"
CLIENT_ID=$(jq -r '.data.name // empty' "$WORK/app-secret.json")
[ -n "$CLIENT_ID" ] || die "기밀 앱의 client id 를 읽지 못했습니다."
jq -e '(.data."client-secret" // "") | length > 0' "$WORK/app-secret.json" >/dev/null ||
  die "기밀 앱의 client secret 을 읽지 못했습니다."

say "Kukie 토큰을 받아 줄 신뢰 설정(Identity Propagation Trust)을 만드는 중입니다…"
oci_json oci identity-domains identity-propagation-trust list "${DOMAIN[@]}" --filter "name eq \"$NAME\"" >"$WORK/trusts.json" ||
  oci_fail "신뢰 설정 목록을 읽지 못했습니다"
# 값을 바꿨을 수 있어 있던 것은 지우고 새로 만든다
for old in $(jq -r '.data.resources // [] | .[] | .id' "$WORK/trusts.json"); do
  oci identity-domains identity-propagation-trust delete "${DOMAIN[@]}" --identity-propagation-trust-id "$old" --force \
    >/dev/null 2>"$WORK/oci-error" || oci_fail "옛 신뢰 설정을 지우지 못했습니다"
done
if [ "$KEY_MODE" = certificate ]; then
  KEY_ARGS=(--public-certificate "$PUBLIC_CERTIFICATE")
else
  KEY_ARGS=(--public-key-endpoint "$JWKS_URL")
fi
oci_json oci identity-domains identity-propagation-trust create "${DOMAIN[@]}" \
  --schemas '["urn:ietf:params:scim:schemas:oracle:idcs:IdentityPropagationTrust"]' \
  --name "$NAME" --description "Kukie 팀 토큰을 서비스 사용자 $NAME 으로 맞바꾼다" \
  --type JWT --issuer "$ISSUER" --active true --subject-type User \
  --oauth-clients "$(jq -cn --arg client "$CLIENT_ID" '[$client]')" \
  --allow-impersonation true \
  --impersonation-service-users "$(jq -cn --arg sub "$SUBJECT" --arg user "$USER_ID" '[{rule: ("sub eq " + $sub), value: $user}]')" \
  "${KEY_ARGS[@]}" >"$WORK/trust.json" || oci_fail "신뢰 설정을 만들지 못했습니다"
TRUST_ID=$(jq -r '.data.id // empty' "$WORK/trust.json")
[ -n "$TRUST_ID" ] || die "신뢰 설정 ID 를 읽지 못했습니다."

# ── 5. Kukie 에 알리기 ─────────────────────────────────────────
say "Kukie 가 이 테넌시에 들어가 보는 중입니다(정책이 퍼지는 동안 최대 2분 다시 시도합니다)…"
# secret 이 명령 줄(ps)에 보이지 않게 본문은 표준 입력으로 보낸다
if ! result=$(jq -n --slurpfile app "$WORK/app-secret.json" \
  --arg tenancyId "$TENANCY" --arg homeRegion "$HOME_REGION" --argjson regions "$REGIONS" \
  --arg domainUrl "$DOMAIN_URL" --arg compartmentId "$COMPARTMENT" --arg serviceUserId "$USER_OCID" --arg trustId "$TRUST_ID" \
  '{tenancyId: $tenancyId, homeRegion: $homeRegion, regions: $regions, domainUrl: $domainUrl, compartmentId: $compartmentId,
    serviceUserId: $serviceUserId, clientId: $app[0].data.name, clientSecret: $app[0].data."client-secret", trustId: $trustId}' |
  post_json "$KUKIE_INSTALL_URL/complete" 24); then
  printf '%s\n' "${result:-Kukie: 연결 요청이 실패했습니다. 같은 명령을 다시 붙여 넣어 주세요.}" >&2
  exit 1
fi
printf '%s\n' "$result"
