#!/usr/bin/env bash
# Kukie: OCI Cloud Shell 에서 Oracle 계정 연결 때 만든 것을 지운다(테넌시·identity domain 관리자가 돌린다).
# 지우는 것: 신뢰 설정(Identity Propagation Trust), 기밀 앱, IAM 정책, 그룹, 서비스 사용자 — 모두 이름이 {{NAME}} 인 것만.
# 먼저 Kukie 화면에서 연결을 해제한다. 이 스크립트를 돌린 뒤에는 Kukie 가 이 테넌시에 들어갈 수 없다.
set -euo pipefail

NAME='{{NAME}}'

say() { printf 'Kukie: %s\n' "$*"; }
die() {
  printf 'Kukie: %s\n' "$*" >&2
  exit 1
}

for tool in oci jq; do
  command -v "$tool" >/dev/null 2>&1 || die "$tool 명령이 없습니다. OCI 콘솔의 Cloud Shell 에서 실행해 주세요."
done

umask 077
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

oci_json() {
  local out
  out=$("$@" </dev/null 2>"$WORK/oci-error") || return 1
  [ -n "$out" ] || out='{}'
  printf '%s' "$out"
}

oci_fail() { die "$1: $(tail -n 3 "$WORK/oci-error")"; }

TENANCY="${KUKIE_OCI_TENANCY:-${OCI_TENANCY:-}}"
case "$TENANCY" in
  ocid1.tenancy.*) ;;
  *) die "테넌시 OCID 를 찾지 못했습니다. OCI 콘솔의 Cloud Shell 에서 실행해 주세요." ;;
esac
oci_json oci iam region-subscription list --tenancy-id "$TENANCY" >"$WORK/regions.json" || oci_fail "구독한 리전을 읽지 못했습니다"
HOME_REGION=$(jq -r '[.data // [] | .[] | select(."is-home-region" == true) | ."region-name"][0] // empty' "$WORK/regions.json")
[ -n "$HOME_REGION" ] || die "홈 리전을 찾지 못했습니다."
IN_HOME=(--region "$HOME_REGION")

DOMAIN_URL="${KUKIE_OCI_DOMAIN_URL:-}"
if [ -z "$DOMAIN_URL" ]; then
  oci_json oci iam domain list --compartment-id "$TENANCY" "${IN_HOME[@]}" --lifecycle-state ACTIVE --all >"$WORK/domains.json" ||
    oci_fail "identity domain 을 읽지 못했습니다"
  DOMAIN_URL=$(jq -r '[.data // [] | .[] | select(."display-name" == "Default") | .url][0] // empty' "$WORK/domains.json")
fi
DOMAIN_URL="${DOMAIN_URL%/}"
DOMAIN_URL="${DOMAIN_URL%:443}"
[ -n "$DOMAIN_URL" ] || die "Default identity domain 을 찾지 못했습니다."
DOMAIN=(--endpoint "$DOMAIN_URL")

oci_json oci identity-domains identity-propagation-trust list "${DOMAIN[@]}" --filter "name eq \"$NAME\"" >"$WORK/trusts.json" ||
  oci_fail "신뢰 설정 목록을 읽지 못했습니다"
for id in $(jq -r '.data.resources // [] | .[] | .id' "$WORK/trusts.json"); do
  oci identity-domains identity-propagation-trust delete "${DOMAIN[@]}" --identity-propagation-trust-id "$id" --force \
    >/dev/null 2>"$WORK/oci-error" || oci_fail "신뢰 설정을 지우지 못했습니다"
  say "신뢰 설정 $NAME 을(를) 지웠습니다."
done

oci_json oci identity-domains apps list "${DOMAIN[@]}" --filter "displayName eq \"$NAME\"" --attributes "id" >"$WORK/apps.json" ||
  oci_fail "앱 목록을 읽지 못했습니다"
for id in $(jq -r '.data.resources // [] | .[] | .id' "$WORK/apps.json"); do
  # 켜져 있는 앱은 지울 수 없다
  oci identity-domains app-status-changer put "${DOMAIN[@]}" --app-status-changer-id "$id" \
    --schemas '["urn:ietf:params:scim:schemas:oracle:idcs:AppStatusChanger"]' --active false --force >/dev/null 2>"$WORK/oci-error" ||
    oci_fail "기밀 앱을 끄지 못했습니다"
  oci identity-domains app delete "${DOMAIN[@]}" --app-id "$id" --force >/dev/null 2>"$WORK/oci-error" ||
    oci_fail "기밀 앱을 지우지 못했습니다"
  say "기밀 앱 $NAME 을(를) 지웠습니다."
done

oci_json oci iam policy list --compartment-id "$TENANCY" --name "$NAME" --all >"$WORK/policies.json" || oci_fail "정책 목록을 읽지 못했습니다"
for id in $(jq -r '.data // [] | .[] | .id' "$WORK/policies.json"); do
  oci iam policy delete "${IN_HOME[@]}" --policy-id "$id" --force >/dev/null 2>"$WORK/oci-error" || oci_fail "IAM 정책을 지우지 못했습니다"
  say "IAM 정책 $NAME 을(를) 지웠습니다."
done

oci_json oci iam group list --compartment-id "$TENANCY" --name "$NAME" --all >"$WORK/groups.json" || oci_fail "그룹 목록을 읽지 못했습니다"
for id in $(jq -r '.data // [] | .[] | .id' "$WORK/groups.json"); do
  oci_json oci iam group list-users --compartment-id "$TENANCY" --group-id "$id" --all >"$WORK/members.json" ||
    oci_fail "그룹 구성원을 읽지 못했습니다"
  for user in $(jq -r '.data // [] | .[] | .id' "$WORK/members.json"); do
    oci iam group remove-user "${IN_HOME[@]}" --group-id "$id" --user-id "$user" --force >/dev/null 2>"$WORK/oci-error" ||
      oci_fail "그룹에서 사용자를 빼지 못했습니다"
  done
  oci iam group delete "${IN_HOME[@]}" --group-id "$id" --force >/dev/null 2>"$WORK/oci-error" || oci_fail "그룹을 지우지 못했습니다"
  say "그룹 $NAME 을(를) 지웠습니다."
done

oci_json oci identity-domains users list "${DOMAIN[@]}" --filter "userName eq \"$NAME\"" --attributes "id" >"$WORK/users.json" ||
  oci_fail "사용자 목록을 읽지 못했습니다"
for id in $(jq -r '.data.resources // [] | .[] | .id' "$WORK/users.json"); do
  oci identity-domains user delete "${DOMAIN[@]}" --user-id "$id" --force-delete true --force >/dev/null 2>"$WORK/oci-error" ||
    oci_fail "서비스 사용자를 지우지 못했습니다"
  say "서비스 사용자 $NAME 을(를) 지웠습니다."
done

say "이 테넌시에서 Kukie 연결($NAME)을 모두 지웠습니다."
