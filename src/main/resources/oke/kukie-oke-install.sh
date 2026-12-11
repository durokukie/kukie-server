#!/usr/bin/env bash
# Kukie: OCI Cloud Shell 에서 OKE 클러스터 하나를 Kukie 에 연결한다.
# Kukie 서버가 연결 코드마다 이 파일의 칸(중괄호 두 겹)을 채워 준다(코드·주소·고른 권한만 들어 있고 비밀 값은 없다).
#
#  1. 지금 리전에서 볼 수 있는 OKE 클러스터를 찾아 하나를 고른다(KUKIE_CLUSTER_ID=<ocid> 를 주면 묻지 않는다)
#  2. oci ce cluster create-kubeconfig 로 그 클러스터에 붙는다(공개 엔드포인트가 없으면 사설 엔드포인트)
#  3. Kukie 전용 ServiceAccount(kukie-system/kukie-agent)와 만료 없는 토큰을 만들고 고른 권한을 묶는다
#     (sa-token-v1.yaml 과 같은 객체). 그 토큰으로 kubeconfig 를 만들어 권한을 확인한다
#  4. 그 kubeconfig 를 Kukie 에 보내 등록을 마친다
#
# 다시 돌려도 된다(있는 객체는 그대로 두거나 고친다). 토큰은 화면에 찍지 않고, 임시 파일은 끝날 때 지운다.
set -euo pipefail

KUKIE_INSTALL_URL='{{INSTALL_URL}}'
ACCESS_LEVEL='{{ACCESS_LEVEL}}'
NAMESPACES='{{NAMESPACES}}'
DEFAULT_NS='{{DEFAULT_NAMESPACE}}'

SA_NS=kukie-system
SA_NAME=kukie-agent
SA_SECRET=kukie-agent-token

say() { printf 'Kukie: %s\n' "$*"; }
warn() { printf 'Kukie: [주의] %s\n' "$*" >&2; }
die() {
  printf 'Kukie: %s\n' "$*" >&2
  exit 1
}

for tool in oci kubectl curl jq base64; do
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
# 지금 셸의 ~/.kube/config 는 건드리지 않는다
export KUBECONFIG="$WORK/oci-kubeconfig"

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

# ── 1. 클러스터 고르기 ────────────────────────────────────────
# oci 는 목록이 비면 아무것도 찍지 않는다
oci_json() {
  local out
  out=$("$@" </dev/null 2>"$WORK/oci-error") || return 1
  [ -n "$out" ] || out='{}'
  printf '%s' "$out"
}

# 한 컴파트먼트의 ACTIVE 클러스터: id, 이름, 컴파트먼트 id, 버전, 엔드포인트 종류
list_clusters_in() {
  oci_json oci ce cluster list --compartment-id "$1" --lifecycle-state ACTIVE --all |
    jq -r '.data // [] | .[] | [.id, .name, ."compartment-id", (."kubernetes-version" // "?"),
      (if (.endpoints // {})."public-endpoint" then "공개" else "사설만" end)] | @tsv'
}

compartment_name() {
  oci_json oci iam compartment get --compartment-id "$1" | jq -r '.data.name // empty' 2>/dev/null || true
}

find_clusters() {
  local compartments
  # 검색(Search)은 지금 리전 전체 컴파트먼트를 한 번에 본다. 실패하거나 비면 컴파트먼트를 하나씩 본다
  compartments=$(oci_json oci search resource structured-search --query-text 'query ClustersCluster resources' |
    jq -r '.data.items // [] | .[] | ."compartment-id"' 2>/dev/null | sort -u) || compartments=
  if [ -z "$compartments" ] && [ -n "${OCI_TENANCY:-}" ]; then
    compartments=$(
      printf '%s\n' "$OCI_TENANCY"
      oci_json oci iam compartment list --compartment-id "$OCI_TENANCY" --compartment-id-in-subtree true \
        --access-level ACCESSIBLE --lifecycle-state ACTIVE --all | jq -r '.data // [] | .[] | .id' 2>/dev/null || true
    )
  fi
  local compartment
  for compartment in $compartments; do
    list_clusters_in "$compartment" || true
  done
}

CLUSTER_ID="${KUKIE_CLUSTER_ID:-}"
if [ -z "$CLUSTER_ID" ]; then
  say "지금 리전(${OCI_REGION:-Cloud Shell 기본 리전})에서 OKE 클러스터를 찾는 중입니다…"
  find_clusters >"$WORK/clusters.tsv"
  count=$(wc -l <"$WORK/clusters.tsv" | tr -d ' ')
  if [ "$count" -eq 0 ]; then
    die "볼 수 있는 ACTIVE OKE 클러스터가 없습니다. 콘솔 오른쪽 위에서 클러스터가 있는 리전으로 바꾸고 Cloud Shell 을 다시 연 뒤 같은 명령을 붙여 넣어 주세요. 클러스터 OCID 를 알면 KUKIE_CLUSTER_ID=<ocid> 를 앞에 붙여 실행해도 됩니다."
  fi
  # 컴파트먼트 이름은 컴파트먼트마다 한 번만 읽는다
  cut -f3 "$WORK/clusters.tsv" | sort -u | while read -r compartment; do
    name=$(compartment_name "$compartment")
    printf '%s\t%s\n' "$compartment" "${name:-…${compartment: -8}}"
  done >"$WORK/compartments.tsv"
  printf '\n'
  n=0
  while IFS=$'\t' read -r id name compartment version endpoint; do
    n=$((n + 1))
    where=$(awk -F '\t' -v id="$compartment" '$1 == id { print $2; exit }' "$WORK/compartments.tsv")
    printf '  %2d) %s  (컴파트먼트 %s · %s · 엔드포인트 %s)\n' "$n" "$name" "$where" "$version" "$endpoint"
  done <"$WORK/clusters.tsv"
  printf '\n'
  if [ "$count" -eq 1 ]; then
    answer=$(ask "이 클러스터를 Kukie 에 연결할까요? [Y/n] ")
    case "$answer" in
      '' | [Yy] | [Yy][Ee][Ss]) pick=1 ;;
      *) die "연결하지 않고 마쳤습니다." ;;
    esac
  else
    answer=$(ask "연결할 클러스터 번호(1-$count): ")
    case "$answer" in
      '' | *[!0-9]*) die "번호를 고르지 않아 마쳤습니다. 같은 명령을 다시 붙여 넣어 주세요." ;;
    esac
    pick=$((10#$answer))
    { [ "$pick" -ge 1 ] && [ "$pick" -le "$count" ]; } || die "1부터 $count 사이의 번호여야 합니다."
  fi
  CLUSTER_ID=$(sed -n "${pick}p" "$WORK/clusters.tsv" | cut -f1)
fi

case "$CLUSTER_ID" in
  ocid1.cluster.*) ;;
  *) die "OKE 클러스터 OCID(ocid1.cluster.…)가 아닙니다: $CLUSTER_ID" ;;
esac

# ── 2. 클러스터에 붙기 ────────────────────────────────────────
oci_json oci ce cluster get --cluster-id "$CLUSTER_ID" >"$WORK/cluster.json" ||
  die "클러스터 정보를 읽지 못했습니다: $(cat "$WORK/oci-error")"
CLUSTER_NAME=$(jq -r '.data.name // empty' "$WORK/cluster.json")
PUBLIC_ENDPOINT=$(jq -r '.data.endpoints."public-endpoint" // empty' "$WORK/cluster.json")
PRIVATE_ENDPOINT=$(jq -r '.data.endpoints."private-endpoint" // empty' "$WORK/cluster.json")

if [ -n "$PUBLIC_ENDPOINT" ]; then
  ENDPOINT_KIND=PUBLIC_ENDPOINT
else
  [ -n "$PRIVATE_ENDPOINT" ] || die "클러스터 $CLUSTER_NAME 에 API 엔드포인트가 없습니다."
  ENDPOINT_KIND=PRIVATE_ENDPOINT
  warn "클러스터 $CLUSTER_NAME 에는 공개 엔드포인트가 없어 사설 엔드포인트($PRIVATE_ENDPOINT)로 연결합니다."
  warn "Kukie 가 이 사설 주소에 닿아야 등록됩니다(예: Kukie 를 같은 VCN 안에서 돌릴 때). Kukie 클라우드는 사설 주소를 받지 않으니, 그때는 클러스터의 공개 엔드포인트를 켜고 다시 실행하세요."
  warn "Cloud Shell 도 그 주소에 닿아야 합니다(Cloud Shell 네트워크를 그 VCN 의 사설 네트워크로 바꾸기)."
fi

say "클러스터 $CLUSTER_NAME 에 붙는 중입니다…"
oci ce cluster create-kubeconfig --cluster-id "$CLUSTER_ID" --file "$KUBECONFIG" \
  --token-version 2.0.0 --kube-endpoint "$ENDPOINT_KIND" >/dev/null 2>"$WORK/oci-error" ||
  die "kubeconfig 를 만들지 못했습니다: $(cat "$WORK/oci-error")"
kubectl version --request-timeout=20s >/dev/null 2>"$WORK/kubectl-error" ||
  die "클러스터 API 에 닿지 못했습니다. 엔드포인트 보안 규칙(NSG·보안 목록)이 Cloud Shell 을 막고 있지 않은지 확인해 주세요: $(tail -n 1 "$WORK/kubectl-error")"

# ── 3. Kukie 전용 계정과 권한 ──────────────────────────────────
say "Kukie 전용 계정(${SA_NS}/${SA_NAME})을 만드는 중입니다…"
kubectl apply -f - >/dev/null <<'MANIFEST'
apiVersion: v1
kind: Namespace
metadata:
  name: kukie-system
  labels:
    app.kubernetes.io/part-of: kukie
---
# Kukie 가 바깥에서 이 토큰으로 들어오기만 한다. Pod 에 토큰이 자동으로 실리지 않게 끈다.
apiVersion: v1
kind: ServiceAccount
metadata:
  name: kukie-agent
  namespace: kukie-system
  labels:
    app.kubernetes.io/part-of: kukie
automountServiceAccountToken: false
---
# 쿠버네티스가 kukie-agent 용 만료 없는 토큰을 서명해 data.token 에 넣는다.
apiVersion: v1
kind: Secret
metadata:
  name: kukie-agent-token
  namespace: kukie-system
  labels:
    app.kubernetes.io/part-of: kukie
  annotations:
    kubernetes.io/service-account.name: kukie-agent
type: kubernetes.io/service-account-token
MANIFEST

bind_yaml() {
  # $1: ClusterRoleBinding|RoleBinding, $2: 이름, $3: namespace(RoleBinding 만), $4: 묶을 ClusterRole
  printf '%s\n' \
    'apiVersion: rbac.authorization.k8s.io/v1' \
    "kind: $1" \
    'metadata:' \
    "  name: $2" \
    ${3:+"  namespace: $3"} \
    '  labels:' \
    '    app.kubernetes.io/part-of: kukie' \
    'roleRef:' \
    '  apiGroup: rbac.authorization.k8s.io' \
    '  kind: ClusterRole' \
    "  name: $4" \
    'subjects:' \
    '- kind: ServiceAccount' \
    "  name: $SA_NAME" \
    "  namespace: $SA_NS"
}

if [ "$ACCESS_LEVEL" = full ]; then
  say "권한: 클러스터 전체 관리자(cluster-admin)"
  bind_yaml ClusterRoleBinding kukie-agent-full '' cluster-admin | kubectl apply -f - >/dev/null
else
  say "권한: 고른 namespace 안의 edit — $NAMESPACES"
  # 예전에 전체 권한으로 연결했던 클러스터면 그 묶음을 지워 고른 범위로 줄인다
  if kubectl get clusterrolebinding kukie-agent-full >/dev/null 2>&1; then
    kubectl delete clusterrolebinding kukie-agent-full >/dev/null
    say "예전 전체 권한 묶음(kukie-agent-full)을 지웠습니다."
  fi
  for ns in $NAMESPACES; do
    if ! kubectl get namespace "$ns" >/dev/null 2>&1; then
      kubectl create namespace "$ns" >/dev/null
      say "namespace $ns 가 없어 만들었습니다."
    fi
    bind_yaml RoleBinding kukie-agent-edit "$ns" edit | kubectl apply -f - >/dev/null
  done
fi

token=
for _ in $(seq 30); do
  token=$(kubectl get secret "$SA_SECRET" -n "$SA_NS" -o jsonpath='{.data.token}' 2>/dev/null || true)
  [ -n "$token" ] && break
  sleep 1
done
[ -n "$token" ] || die "토큰이 30초 안에 만들어지지 않았습니다. 잠시 뒤 같은 명령을 다시 붙여 넣어 주세요."

SERVER=$(kubectl config view --minify -o jsonpath='{.clusters[0].cluster.server}')
CA=$(kubectl config view --minify --raw -o jsonpath='{.clusters[0].cluster.certificate-authority-data}')
[ -n "$CA" ] || CA=$(kubectl get secret "$SA_SECRET" -n "$SA_NS" -o jsonpath='{.data.ca\.crt}')
[ -n "$SERVER" ] || die "kubeconfig 에서 클러스터 주소를 읽지 못했습니다."

KUKIE_KUBECONFIG="$WORK/kukie-kubeconfig.yaml"
TOKEN=$(printf '%s' "$token" | base64 --decode)
unset token
printf '%s\n' \
  'apiVersion: v1' \
  'kind: Config' \
  "clusters: [{name: target, cluster: {server: '$SERVER'${CA:+, certificate-authority-data: '$CA'}}}]" \
  "users: [{name: kukie-agent, user: {token: '$TOKEN'}}]" \
  "contexts: [{name: kukie, context: {cluster: target, user: kukie-agent, namespace: '$DEFAULT_NS'}}]" \
  'current-context: kukie' >"$KUKIE_KUBECONFIG"
unset TOKEN

# Kukie 와 같은 토큰으로 기본 namespace 를 읽어 본다
can=$(kubectl --kubeconfig "$KUKIE_KUBECONFIG" auth can-i list pods -n "$DEFAULT_NS" 2>/dev/null || true)
[ "$can" = yes ] || die "Kukie 계정이 namespace $DEFAULT_NS 의 Pod 를 읽을 수 없습니다. 권한 묶음이 반영되지 않았습니다. 잠시 뒤 같은 명령을 다시 붙여 넣어 주세요."
kubectl --kubeconfig "$KUKIE_KUBECONFIG" get pods -n "$DEFAULT_NS" --request-timeout=20s >/dev/null ||
  die "Kukie 계정으로 클러스터를 읽지 못했습니다."
say "권한을 확인했습니다. Kukie 에 등록하는 중입니다…"

# ── 4. Kukie 에 등록 ───────────────────────────────────────────
# 토큰이 명령 줄(ps)에 보이지 않게 본문은 표준 입력으로 보낸다
if ! result=$(jq -n --rawfile kubeconfig "$KUKIE_KUBECONFIG" --arg clusterName "$CLUSTER_NAME" \
  '{kubeconfig: $kubeconfig, clusterName: $clusterName}' |
  post_json "$KUKIE_INSTALL_URL/complete" 1); then
  printf '%s\n' "${result:-Kukie: 등록 요청이 실패했습니다. 같은 명령을 다시 붙여 넣어 주세요.}" >&2
  exit 1
fi
printf '%s\n' "$result"
