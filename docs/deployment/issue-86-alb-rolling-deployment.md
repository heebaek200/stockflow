# #86 AWS Application Load Balancer와 무중단 배포 검증

[이슈 #86](https://github.com/heebaek200/stockflow/issues/86) · [#84 배포와 복구](issue-84-aws-demo-cicd.md#deploy-and-recover) · [#85 두 서버 구성](issue-85-aws-two-app-servers.md) · [시연 환경](aws-demo-operations.md#적용-환경)

## 00. 전환 범위와 완료 기준

2026-12-15 작업 시작 시점에 시연용 도메인은 DuckDNS 하나이며 A의 탄력적 IPv4를 가리킨다. 별도로 DNS 레코드를 관리할 수 있는 도메인은 없다. A의 Nginx가 HTTPS와 화면을 제공하고 `/api`를 A의 백엔드로 전달한다. B의 백엔드는 `127.0.0.1:8080`에만 바인딩되어 있었다. A·B는 RDS와 A의 Redis를 공유한다. [기존 HTTPS 설정](issue-89-demo-email-social-login.md#16-duckdns를-시연-탄력적-ipv4에-연결)

화면과 `/api`는 [동일한 HTTPS 출처](../convention.md#프로파일과-환경변수)를 유지한다. 신·구 버전이 같은 DB 스키마를 사용할 수 있을 때만 순차 배포한다. 다른 대상이 정상인지 확인한 뒤 한 대씩 신규 요청을 차단하고 [처리 중인 요청이 끝날 때까지 기다린다](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/edit-target-group-attributes.html#deregistration-delay). 교체한 대상이 [상태 검사](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/target-group-health-checks.html)를 통과해 요청을 다시 처리할 때 다음 서버를 배포한다.

| 검증 | 통과 증거 |
|---|---|
| 요청 분산 | 같은 HTTPS 주소에 보낸 반복 요청을 A와 B가 각각 처리한 기록 |
| 순차 배포 | 배포 전·중·후 화면과 인증된 핵심 API의 연속 요청 기록. 로그인 유지, 배포로 인한 연결 실패·타임아웃·5xx 각 0건 |
| 첫 대상 상태 검사 실패 | 다음 서버의 배포가 중단된 실행 기록과 같은 HTTPS 주소에서 정상 서버가 계속 응답한 기록 |

[#80](https://github.com/heebaek200/stockflow/issues/80)에서는 대상 그룹의 인스턴스 ID를 EC2 이름과 대조해 A·B를 구분하고 [#85의 서버별 로그 확인 절차](issue-85-aws-two-app-servers.md#20-알림-중복-검증을-위한-실행-조건과-서버별-로그)를 사용한다.

## 01. 기존 서브넷의 ALB 사용 가능 여부 확인

시드니 리전(`ap-southeast-2`)의 **AWS CloudShell**에 아래 블록의 첫 줄 `python3 - <<'PY'`부터 마지막 줄 `PY`까지 한 번에 붙여넣고 Enter를 누른다. A·B의 현재 서브넷을 조회하며 [명시적으로 연결된 라우팅 테이블이 없으면 VPC 기본 테이블](https://docs.aws.amazon.com/vpc/latest/userguide/subnet-route-tables.html)을 확인한다. 중지된 EC2도 조회할 수 있다.

```bash
python3 - <<'PY'
import boto3

ec2 = boto3.client("ec2", region_name="ap-southeast-2")
vpcs = set()
for label, name in [("A", "stockflow-server-1"), ("B", "stockflow-server-2")]:
    rows = ec2.describe_instances(Filters=[
        {"Name": "tag:Name", "Values": [name]},
        {"Name": "instance-state-name", "Values": ["pending", "running", "stopping", "stopped"]}
    ])["Reservations"]
    nodes = [i for row in rows for i in row["Instances"]]
    if len(nodes) != 1:
        raise SystemExit(f"{label} instances={len(nodes)}")
    node = nodes[0]
    s = ec2.describe_subnets(SubnetIds=[node["SubnetId"]])["Subnets"][0]
    vpcs.add(s["VpcId"])
    tables = ec2.describe_route_tables(Filters=[
        {"Name": "association.subnet-id", "Values": [s["SubnetId"]]}
    ])["RouteTables"]
    if not tables:
        tables = ec2.describe_route_tables(Filters=[
            {"Name": "vpc-id", "Values": [s["VpcId"]]},
            {"Name": "association.main", "Values": ["true"]}
        ])["RouteTables"]
    if len(tables) != 1:
        raise SystemExit(f"{label} route_tables={len(tables)}")
    igw = any(r.get("DestinationCidrBlock") == "0.0.0.0/0"
              and r.get("GatewayId", "").startswith("igw-") and r.get("State") == "active"
              for r in tables[0]["Routes"])
    print(label, node["State"]["Name"], s["AvailabilityZone"], "/" + s["CidrBlock"].split("/")[1],
          "free_ipv4", s["AvailableIpAddressCount"], "igw_default", igw)
print("same_vpc", len(vpcs) == 1)
PY
```

- **공통 조건** · `same_vpc True`, 서로 다른 가용 영역, 각 서브넷의 IPv4 접두사 길이 27 이하(`/27`, `/24` 등), `free_ipv4` 8 이상. [AWS ALB 서브넷 기준](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/application-load-balancers.html#subnets-load-balancer)
- **인터넷 경계 ALB 후보** · 두 서브넷 모두 `igw_default True`이면 인터넷 게이트웨이로 향하는 활성 IPv4 기본 경로가 있다. [퍼블릭 서브넷과 인터넷 게이트웨이](https://docs.aws.amazon.com/vpc/latest/userguide/VPC_Internet_Gateway.html)

**2026-12-15 CloudShell 조회 결과.** `same_vpc True`로 두 인스턴스가 같은 VPC에 있음을 확인했다. 두 서브넷은 가용 영역과 주소 공간 조건을 충족하므로 기존 서브넷을 ALB에 사용할 수 있다.

| 서버 | EC2 상태 | 가용 영역 | IPv4 접두사 | 사용 가능 IPv4 | `igw_default` |
|---|---|---|---|---:|---|
| A | `running` | `ap-southeast-2a` | `/20` | 4,090 | `True` |
| B | `running` | `ap-southeast-2b` | `/20` | 4,090 | `True` |

## 02. 기존 DuckDNS와 내부 ALB를 선택한 이유

**2026-12-15 결정.** 외부 HTTPS 접속과 정적 파일 제공은 A의 Nginx가 계속 담당한다. Nginx는 `/api/` 요청을 내부 ALB에 전달하고, ALB는 같은 대상 그룹에 등록된 A·B 백엔드로 요청을 분산한다. 이 구성을 통해 공개 주소를 그대로 두고 백엔드별로 신규 요청 차단, 진행 중인 요청의 종료 대기, 상태 검사 후 복귀를 제어한다.

```text
브라우저 → 기존 DuckDNS 주소(HTTPS)
  └─ A의 Nginx
     ├─ 화면·정적 파일 → A의 배포 디렉터리
     └─ /api/ → 내부 ALB → A 또는 B의 백엔드
```

### 02-1. 공개 주소와 인증을 유지하는 이유

[기존 DuckDNS 설정](issue-89-demo-email-social-login.md#16-duckdns를-시연-탄력적-ipv4에-연결)은 A의 탄력적 IPv4를 A 레코드에 등록하는 방식이다. [ALB는 확장 과정에서 DNS가 가리키는 IP를 바꿀 수 있다](https://docs.aws.amazon.com/elasticloadbalancing/latest/userguide/how-elastic-load-balancing-works.html). 조회 시점의 ALB IP를 DuckDNS에 직접 입력하면 주소가 바뀌었을 때 사용자가 서비스에 접속하지 못할 수 있다. 기존 주소를 유지하고 A의 Nginx가 내부 ALB의 DNS 이름을 [주기적으로 다시 해석](https://nginx.org/en/docs/http/ngx_http_proxy_module.html#proxy_pass)하도록 구성한다.

시연 주소는 [Google·네이버 로그인과 인증서 갱신](issue-89-demo-email-social-login.md), [PortOne 테스트 결제](issue-114-demo-pg-testing.md), [배포 후 HTTPS 검사](issue-84-aws-demo-cicd.md#deploy-and-recover)에 이미 사용 중이다. 공개 호스트를 유지하면 도메인 구매나 인증서 이전 없이 기존 `APP_ORIGIN`, OAuth 콜백, 결제 복귀 주소를 유지할 수 있다. 소셜 로그인 콜백도 일반 API와 같은 ALB 경로로 보내고 쿼리 문자열은 로그에서 제외한다.

### 02-2. 배포 중 유지할 서비스와 장애 범위

[#85의 검증](issue-85-aws-two-app-servers.md#19-점원-대시보드-조회-권한-회수-검증)에서 A가 발급한 JWT를 B가 받아들이고 같은 권한 변경을 두 서버가 즉시 반영했다. 이 공유 인증 상태를 이용해 배포 중 한 백엔드의 요청을 다른 백엔드가 이어받는다. 서버 고정 세션은 사용하지 않는다.

| 상황 | 처리와 검증 범위 |
|---|---|
| 백엔드 한 대 교체 | B부터 교체한다. B가 상태 검사를 통과하고 실제 요청을 처리할 때까지 A가 서비스를 유지한다. B가 상태 검사에 실패하면 A의 배포를 시작하지 않는다. |
| A의 프런트엔드 교체 | 화면 요청은 ALB를 거치지 않는다. 배포 중에도 진입 HTML을 계속 제공하고, 교체 직전에 받은 HTML이 참조하는 이전 JS·CSS도 읽을 수 있게 한다. |
| A 인스턴스 전체 장애 | 공개 Nginx와 공유 Redis가 함께 중단된다. B가 실행 중이어도 기존 주소의 접속과 로그인 유지가 보장되지 않는다. 이 장애까지 수용하려면 공개 진입점과 Redis를 A에서 분리해야 한다. |

최초 구성에서는 A의 백엔드 포트를 먼저 바꾸면 컨테이너를 재생성하는 동안 현재 API 경로가 끊길 수 있다. Nginx가 A의 로컬 백엔드에 연결된 상태에서 B를 ALB에 먼저 등록한다. ALB를 거쳐 B가 인증 요청을 처리하는 것을 확인한 뒤 Nginx를 ALB로 전환하고 A를 추가한다. 전환 중 문제가 생기면 A 백엔드가 정상인지 확인하고 Nginx의 API 전달 대상을 기존 로컬 주소로 복원한다. DNS 변경이나 전파 대기가 필요 없다.

### 02-3. 추가 비용

[내부 ALB](https://docs.aws.amazon.com/elasticloadbalancing/latest/userguide/how-elastic-load-balancing-works.html)는 사설 IP만 사용한다. 01절의 두 서브넷을 재사용하며 외부 접속용 공인 IP를 ALB에 추가하지 않는다.

2026-12-15 확인한 [시드니 AWS 가격표](https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws/AWSELB/current/ap-southeast-2/index.json) 기준 ALB 한 대의 기본료는 시간당 US$0.0252이며, 사용량 요금은 LCU 시간당 US$0.008이다. 8시간의 기본료는 US$0.2016, 730시간은 약 US$18.40이다. 사용량·데이터 전송·세금·크레딧은 이 예시에서 제외했다. [AWS 과금 기준](https://aws.amazon.com/elasticloadbalancing/pricing/)에 따라 한 시간 미만의 사용분도 한 시간으로 계산한다. 퇴근 시 EC2 두 대를 중지해도 ALB를 유지하면 기본료가 계속 발생한다.

## 03. ALB에서 두 백엔드로 연결할 경로 준비

[인스턴스 ID로 등록한 대상](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/load-balancer-target-groups.html)은 기본 사설 IPv4로 요청을 받는다. 기존 `127.0.0.1:8080`은 배포 전후의 로컬 점검에 유지하고, ALB가 사용할 사설 IPv4의 TCP 8080을 별도로 연결한다. 대상 포트의 인바운드 소스는 [ALB 보안 그룹으로 제한](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/load-balancer-update-security-groups.html)한다.

### 03-1. 기존 인바운드 규칙과 VPC DNS 확인

[연결된 보안 그룹의 허용 규칙이 합산](https://docs.aws.amazon.com/vpc/latest/userguide/security-group-rules.html)되므로 사설 포트를 연결하기 전에 A·B에 기존 TCP 8080 허용 규칙이 있는지 확인한다. Nginx가 ALB DNS 이름을 조회할 때 사용할 [VPC DNS 지원](https://docs.aws.amazon.com/vpc/latest/userguide/AmazonDNS-concepts.html)도 확인한다.

시드니 리전 **AWS CloudShell**에서 아래 블록 전체를 한 번 실행한다. 모든 프로토콜 허용 규칙과 TCP 8080이 포함된 포트 범위도 검사한다.

```bash
python3 - <<'PY'
import boto3

ec2 = boto3.client("ec2", region_name="ap-southeast-2")
vpcs = set()
for label, name in [("A", "stockflow-server-1"), ("B", "stockflow-server-2")]:
    rows = ec2.describe_instances(Filters=[
        {"Name": "tag:Name", "Values": [name]},
        {"Name": "instance-state-name", "Values": ["running"]}
    ])["Reservations"]
    nodes = [i for row in rows for i in row["Instances"]]
    if len(nodes) != 1:
        raise SystemExit(f"{label} running_instances={len(nodes)}")
    node = nodes[0]
    vpcs.add(node["VpcId"])
    ids = [g["GroupId"] for g in node["SecurityGroups"]]
    groups = ec2.describe_security_groups(GroupIds=ids)["SecurityGroups"]
    allowed = any(
        p["IpProtocol"] == "-1" or
        (p["IpProtocol"] in ("tcp", "6") and p.get("FromPort", 0) <= 8080 <= p.get("ToPort", 65535))
        for group in groups for p in group["IpPermissions"]
    )
    print(label, "existing_tcp_8080_allow", allowed)
if len(vpcs) != 1:
    raise SystemExit("same_vpc False")
dns = ec2.describe_vpc_attribute(VpcId=vpcs.pop(), Attribute="enableDnsSupport")
print("vpc_dns_support", dns["EnableDnsSupport"]["Value"])
PY
```

**진행 기준** · A·B 모두 `existing_tcp_8080_allow False`이고 `vpc_dns_support True`이면 B의 사설 포트 준비로 진행한다. 기존 허용 규칙이 있으면 소스를 먼저 확인한다. 이 값만으로 외부 공개 여부를 단정할 수 없다. DNS 지원이 꺼져 있으면 A에서 사용하는 DNS 서버가 ALB 이름을 해석할 수 있는지 먼저 확인한다.

**2026-12-15 CloudShell 조회 결과.** A·B 모두 `existing_tcp_8080_allow False`, VPC는 `vpc_dns_support True`였다. 두 서버의 보안 그룹에 TCP 8080을 허용하는 인바운드 규칙이 없고 VPC DNS 지원이 켜져 있다.

### 03-2. B 백엔드에 사설 IPv4 바인딩 추가

공개 API는 계속 A에서 처리한다. **Demo deployment**가 실행 중이지 않을 때 **EC2 → stockflow-server-2 → 연결 → Session Manager**에서 아래 블록 전체를 실행한다. [B 배포 스크립트](../../deploy/demo/deploy-b-backend.sh)가 매번 교체하는 `compose.override.yaml`은 유지하고 `/etc/stockflow/backend-b/compose.yaml`에만 게시 주소를 추가한다.

[EC2 인스턴스 메타데이터](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-instance-metadata.html)의 `local-ipv4`를 사용한다. [Compose 설정 변경](https://docs.docker.com/reference/cli/docker/compose/up/)으로 B 백엔드만 같은 이미지로 재생성되며 기동 중 B의 직접 접속은 잠시 중단된다. A, 보안 그룹, DNS는 변경하지 않는다.

```bash
sudo bash <<'SH'
set -euo pipefail
umask 077
cd /etc/stockflow/backend-b
exec 9>/var/lock/stockflow-demo-deploy.lock
flock -n 9 || { echo 'B 배포 진행 중'; exit 1; }

meta=http://169.254.169.254/latest
get() { curl -q -fsS --noproxy '*' --max-time 4 "$@"; }
token=$(get -X PUT -H 'X-aws-ec2-metadata-token-ttl-seconds: 60' "$meta/api/token")
ip=$(get -H @- "$meta/meta-data/local-ipv4" <<<"X-aws-ec2-metadata-token: $token")
unset token
[[ "$ip" =~ ^(10\.[0-9]+|172\.(1[6-9]|2[0-9]|3[01])|192\.168)\.[0-9]+\.[0-9]+$ ]] ||
  { echo 'B 사설 IPv4 확인 필요'; exit 1; }

image() { docker inspect -f '{{.Config.Image}}' "$(docker compose ps -q backend)"; }
ports() { docker port "$(docker compose ps -q backend)" 8080/tcp | sort; }
ready() {
  local code
  code=$(curl -q -s --noproxy '*' --max-time 2 -o /dev/null -w '%{http_code}' "http://$1:8080/api/auth/me") || return 1
  [[ "$code" == 401 ]]
}
apply() {
  docker compose up -d --no-deps --pull never backend >>"$backup.log" 2>&1 || return 1
  [[ $(image) == "$before" && $(ports) == "$1" ]] || return 1
  for n in {1..45}; do
    if ready 127.0.0.1 && { [[ "$1" == "$local_port" ]] || ready "$ip"; }; then return 0; fi
    sleep 2
  done
  return 1
}

before=$(image)
[[ "$before" == *@sha256:* && $(docker compose config --images backend) == "$before" ]] ||
  { echo 'B 이미지 불일치'; exit 1; }
local_port=127.0.0.1:8080
both=$(printf '%s\n' "$local_port" "$ip:8080" | sort)
if [[ $(ports) == "$both" ]] && grep -Fq "\"$ip:8080:8080\"" compose.yaml && ready 127.0.0.1 && ready "$ip"; then
  echo 'B 이미 적용됨 | loopback=401 private=401'; exit 0
fi
[[ $(ports) == "$local_port" && $(grep -c ':8080:8080' compose.yaml) == 1 ]] &&
  grep -Fxq '      - "127.0.0.1:8080:8080"' compose.yaml && ready 127.0.0.1 ||
  { echo '기존 B 설정 또는 응답 확인 필요'; exit 1; }

backup=$(mktemp ./compose.before-alb.XXXXXX)
cp -p compose.yaml "$backup"
echo "B backup=$backup"
awk -v ip="$ip" '{print} /127[.]0[.]0[.]1:8080:8080/ {print "      - \"" ip ":8080:8080\""}' "$backup" > "$backup.new"
docker compose -f "$backup.new" -f compose.override.yaml config --quiet
restore() {
  trap - EXIT HUP INT TERM
  if cp -p "$backup" "$backup.restore" && mv -f "$backup.restore" compose.yaml && apply "$local_port"; then
    echo 'B 기존 설정 복구 완료'
  else
    echo 'B 복구 확인 필요'
  fi
  exit 1
}
trap restore EXIT
trap 'exit 1' HUP INT TERM
mv -f "$backup.new" compose.yaml
apply "$both" || exit 1
trap - EXIT HUP INT TERM
echo 'B image=unchanged loopback=401 private=401'
SH
```

**판정 기준** · `B image=unchanged loopback=401 private=401`이면 B에서 같은 이미지의 백엔드가 두 주소의 미인증 `GET /api/auth/me` 요청에 응답한 것이다. 다른 호스트에서의 접근과 ALB 상태 검사는 대상 등록 후 확인한다.

**복구** · 설정 교체 후 적용에 실패하면 원래 파일을 복원하고 로컬 응답을 확인한다. `B 복구 확인 필요`가 나오면 다음 단계를 중단한다. B의 작업 디렉터리에서 `B backup=` 뒤에 출력된 원본 파일과 그 경로에 `.log`를 붙인 실행 로그를 확인한다.

**2026-12-15 적용 결과.** B의 원본 설정을 `/etc/stockflow/backend-b/compose.before-alb.fawTQJ`에 백업했다. 실행 이미지를 유지한 채 B에서 미인증 `GET /api/auth/me`를 호출해 루프백과 기본 사설 IPv4 모두 HTTP 401을 확인했다. 실행 결과는 `B image=unchanged loopback=401 private=401`이다.

## 04. 내부 ALB와 백엔드 보안 그룹 구성

외부 HTTPS는 A의 Nginx에서 종료한다. VPC 내부에서 A가 ALB의 HTTP 80으로 요청을 보내고, ALB는 백엔드 요청과 상태 검사에 TCP 8080을 사용한다. [보안 그룹 참조](https://docs.aws.amazon.com/vpc/latest/userguide/security-group-rules.html#security-group-referencing)는 해당 그룹이 연결된 네트워크 인터페이스에 적용된다. 소스 그룹 `stockflow-demo-app`은 A에만 연결되어 있어야 한다.

### 04-1. 전용 보안 그룹 두 개 생성

시드니 리전 **EC2 → 네트워크 및 보안 → 보안 그룹 → 보안 그룹 생성**에서 01절의 A·B 공통 VPC를 선택한다. 소스와 대상은 **사용자 지정**에서 보안 그룹을 선택한다. 두 신규 그룹의 기본 전체 허용 아웃바운드 규칙을 모두 삭제하고 아래 순서로 구성한다. 기존 보안 그룹의 규칙은 유지한다.

1. `stockflow-demo-alb-sg`를 생성한다. 설명은 `Internal ALB for StockFlow demo API`로 입력한다. 인바운드에 HTTP 80, 소스 `stockflow-demo-app`을 추가하고 아웃바운드는 일단 비운다.
2. `stockflow-demo-backend-sg`를 생성한다. 설명은 `StockFlow demo backend targets`로 입력한다. 인바운드에 사용자 지정 TCP 8080, 소스 `stockflow-demo-alb-sg`를 추가하고 아웃바운드는 비운다.
3. `stockflow-demo-alb-sg`의 **아웃바운드 규칙 편집**에서 사용자 지정 TCP 8080, 대상 `stockflow-demo-backend-sg`를 추가하고 저장한다.

| 보안 그룹 | 인바운드 소스 | 아웃바운드 대상 | 연결 대상 |
|---|---|---|---|
| `stockflow-demo-alb-sg` | TCP 80 · `stockflow-demo-app` | TCP 8080 · `stockflow-demo-backend-sg` | 05절에서 생성할 내부 ALB |
| `stockflow-demo-backend-sg` | TCP 8080 · `stockflow-demo-alb-sg` | 없음 | 먼저 B, 전환 후 A 추가 |

[ALB와 대상 간 통신](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/load-balancer-update-security-groups.html)에 필요한 포트만 허용한다. [보안 그룹은 연결 상태를 추적](https://docs.aws.amazon.com/vpc/latest/userguide/vpc-security-groups.html)하므로 응답용 역방향 규칙은 필요 없다. 백엔드에서 시작하는 기존 통신에는 인스턴스에 이미 연결된 그룹의 규칙이 적용된다.

### 04-2. B에 백엔드 보안 그룹 추가

**EC2 → 인스턴스 → stockflow-server-2 → 작업 → 보안 → 보안 그룹 변경**에서 [#85에서 연결한 그룹](issue-85-aws-two-app-servers.md#03-서버-b에-기존-rds-접근-그룹-연결)인 `launch-wizard-4`와 `ec2-rds-1`을 유지하고 `stockflow-demo-backend-sg`만 추가해 저장한다. A의 그룹과 공개 API 경로는 그대로 둔다.

**2026-12-15 확인 결과.** 두 보안 그룹의 규칙 수, 포트와 참조 대상이 04-1절 표와 일치했다. B의 변경 화면에서 기존 두 그룹과 백엔드 그룹이 함께 선택된 것을 확인했다. 저장 후 ALB에서 B까지의 연결은 05절의 상태 검사로 확인한다.

## 05. B를 대상으로 내부 ALB 생성

### 05-1. 대상 그룹 생성

시드니 리전 **EC2 → 로드 밸런싱 → 대상 그룹 → 대상 그룹 생성**에서 다음과 같이 [대상 그룹을 구성](https://docs.aws.amazon.com/ko_kr/elasticloadbalancing/latest/application/create-target-group.html)한다.

| 항목 | 설정 |
|---|---|
| 대상 유형 · 이름 | 인스턴스 · `stockflow-demo-api-tg` |
| 프로토콜 · 포트 · 버전 | HTTP · `8080` · HTTP1 |
| IP 주소 유형 · VPC | IPv4 · 01절의 A·B 공통 VPC |
| 상태 검사 | HTTP · 트래픽 포트 · `/api/auth/me` |
| 고급 상태 검사 설정 → 성공 코드 | 기본 `200`을 지우고 `401`만 입력 |

**다음 → 대상 등록**에서 B(`stockflow-server-2`)만 선택하고 포트 `8080`으로 **아래에 보류 중인 것으로 포함 → 대상 그룹 생성**을 누른다. 리스너에 연결하기 전에는 [대상 상태](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/target-group-health-checks.html)가 `unused`일 수 있으므로 바로 05-2절로 진행한다.

### 05-2. 내부 ALB 생성과 B 상태 확인

**EC2 → 로드 밸런싱 → 로드 밸런서 → 로드 밸런서 생성 → Application Load Balancer → 생성**에서 [내부 ALB를 구성](https://docs.aws.amazon.com/ko_kr/elasticloadbalancing/latest/application/create-application-load-balancer.html)한다. ALB가 실행되면 02-3절의 요금이 발생한다.

| 항목 | 설정 |
|---|---|
| 이름 · 체계 · IP 주소 유형 | `stockflow-demo-internal-alb` · 내부(Internal) · IPv4 |
| 네트워크 매핑 | 공통 VPC에서 A의 `ap-southeast-2a` 서브넷과 B의 `ap-southeast-2b` 서브넷 선택 |
| 보안 그룹 | 기본 그룹 선택을 해제하고 `stockflow-demo-alb-sg`만 선택 |
| 리스너 기본 작업 | HTTP `80` → `stockflow-demo-api-tg`로 전달 |

**대상 그룹 목록이 비어 있으면** 선택칸 오른쪽의 새로고침(↻)을 누른다. 계속 비어 있으면 새 탭에서 시드니 리전의 **EC2 → 대상 그룹**을 연다. `stockflow-demo-api-tg`가 없으면 05-1절의 생성을 완료한다. 있으면 ALB의 네트워크 매핑과 VPC가 같은지, 프로토콜과 버전이 HTTP·HTTP1인지, 다른 로드 밸런서에 연결되어 있지 않은지 확인한다.

**로드 밸런서 생성** 후 ALB가 `Active`가 되면 **대상 그룹 → stockflow-demo-api-tg → 대상**에서 B의 상태를 확인한다. `Healthy`는 03-2절의 미인증 요청에 B가 HTTP 401을 반환했다는 의미다. 06절에서 A가 내부 ALB를 통해 B에 보낸 인증 요청이 성공할 때까지 Nginx의 전달 대상은 A의 로컬 백엔드로 유지한다.

**2026-12-15 확인 결과.** 내부 IPv4 ALB가 두 가용 영역에서 `Active`이고, 대상 그룹에 등록된 유일한 대상 B(`stockflow-server-2:8080`)가 `Healthy`였다. HTTP1 대상의 `/api/auth/me` 상태 검사는 트래픽 포트에서 HTTP 401을 성공으로 처리한다. 검사 간격은 30초, 제한 시간은 5초, 정상·비정상 임계값은 각각 5회·2회다.

## 06. A에서 내부 ALB를 거쳐 B의 인증 응답 확인

A의 Nginx를 변경하기 전에 **서버 A(`stockflow-server-1`)의 SSM 셸**에서 실행한다. [#85에서 만든 테스트 점원 계정](issue-85-aws-two-app-servers.md#19-1-테스트-점원-계정-생성)으로 A의 로컬 백엔드에 로그인한다. 발급된 JWT로 내부 ALB를 거쳐 B에 [내 계정 조회](../api-design.md#get-apiauthme)를 요청한다. 대시보드 권한은 그대로 둔다.

명령을 실행한 뒤 **EC2 → 로드 밸런서 → stockflow-demo-internal-alb**의 DNS 이름을 복사한다. 입력 순서는 DNS 이름(`http://` 제외), 점원 로그인 ID, 비밀번호다. 세 값 모두 화면에 표시되지 않는다.

```bash
python3 -c 'import getpass, http.client as http, json, re, warnings
from contextlib import closing

warnings.simplefilter("error", getpass.GetPassWarning)
alb = getpass.getpass("내부 ALB DNS 이름 > ").strip().lower().rstrip(".")
if not re.fullmatch(r"internal-stockflow-demo-internal-alb-[a-z0-9]+\.(ap-southeast-2\.elb|elb\.ap-southeast-2)\.amazonaws\.com", alb):
    raise SystemExit("05절에서 만든 내부 ALB의 DNS 이름만 복사하세요.")

def call(label, host, port, method, path, headers, body=None):
    """응답 본문과 인증 정보를 출력하지 않고 성공한 요청의 데이터만 반환한다."""
    try:
        with closing(http.HTTPConnection(host, port, timeout=10)) as c:
            c.request(method, path, body, headers)
            r = c.getresponse()
            if r.status != 200:
                raise SystemExit(f"{label} HTTP {r.status}")
            doc = json.load(r)
    except (OSError, http.HTTPException, ValueError) as e:
        raise SystemExit(f"{label} {type(e).__name__}")
    if not isinstance(doc, dict) or doc.get("code") != "SUCCESS" or not isinstance(doc.get("data"), dict):
        raise SystemExit(f"{label} 응답 형식 오류")
    return doc["data"]

login = getpass.getpass("테스트 점원 로그인 ID > ").strip()
token = call("A 로그인", "127.0.0.1", 8080, "POST", "/api/auth/staff/login",
             {"Content-Type": "application/json"},
             json.dumps({"loginId": login, "password": getpass.getpass("점원 비밀번호 > ")})).get("accessToken")
if not isinstance(token, str) or not token:
    raise SystemExit("A 토큰 발급 실패")
print("A 로그인 HTTP 200 SUCCESS")
me = call("ALB → B", alb, 80, "GET", "/api/auth/me", {"Authorization": "Bearer " + token})
if me.get("role") != "STAFF":
    raise SystemExit("점원 계정 확인 실패")
print("ALB → B HTTP 200 SUCCESS STAFF")'
```

**2026-12-15 확인 결과.** A의 로컬 백엔드에서 점원 로그인에 성공했다(HTTP 200 `SUCCESS`). 재로그인 없이 같은 JWT로 내부 ALB를 거쳐 유일한 대상 B의 `GET /api/auth/me`를 호출해 HTTP 200 `SUCCESS`와 `STAFF`를 확인했다.

## 07. DuckDNS의 API를 내부 ALB로 전환

A의 [도메인용 Nginx 설정](../../deploy/demo/nginx-domain.conf.example)에서 일반 `/api/`와 Google·네이버 로그인 콜백의 `proxy_pass` 두 곳을 바꾼다. [VPC DNS](https://docs.aws.amazon.com/vpc/latest/userguide/AmazonDNS-concepts.html)와 [Nginx resolver](https://nginx.org/en/docs/http/ngx_http_core_module.html#resolver)를 사용해 DNS 응답의 TTL이 지나면 ALB 주소를 다시 조회한다. 기존 Host 헤더, 콜백 오류 로그 차단, 인증서와 정적 파일 설정을 유지한다. 별도 IPv4용 서버와 내부 확인용 포트 `8081`은 계속 A에 직접 연결한다.

**B만 등록된 동안에는 Demo deployment를 실행하지 않는다.** 기존 배포는 B부터 교체하므로 이때 공개 API가 중단될 수 있다.

배포가 진행 중이지 않을 때 **A의 SSM 셸**에서 실행한다. 입력란에 06절과 같은 내부 ALB DNS 이름만 붙여 넣는다. 원본 백업 후 설정을 교체하고 [Nginx를 다시 로드](https://nginx.org/en/docs/control.html#reconfiguration)한다. 새 작업 프로세스가 뜨면 [기존 배포 검사](../../deploy/demo/deploy-release.sh)처럼 HTTPS의 호스트와 인증서 검증을 유지하고 연결만 A의 루프백으로 보낸다.

```bash
sudo bash <<'SH'
set -euo pipefail
umask 077
c=/etc/nginx/conf.d/stockflow-https-domain.conf
exec 9>/var/lock/stockflow-demo-deploy.lock
flock -n 9 || { echo 'A 배포 진행 중'; exit 1; }
[[ -f $c && ! -L $c ]] || { echo '도메인 설정 경로 확인 필요'; exit 1; }
host=$(awk '$1=="server_name" {sub(/;.*/, "", $2); print $2}' "$c")
[[ $host =~ ^[a-z0-9-]+\.duckdns\.org$ ]] &&
  grep -Fq '/api/auth/social/(google|naver)/callback$' "$c" &&
  [[ $(grep -Ec '^[[:space:]]*proxy_pass[[:space:]]+http://127\.0\.0\.1:8080;' "$c") == 2 ]] ||
  { echo '기존 도메인 설정 확인 필요'; exit 1; }

read -rs -p '내부 ALB DNS 이름 > ' alb </dev/tty
echo
[[ $alb =~ ^internal-stockflow-demo-internal-alb-[a-z0-9]+\.(ap-southeast-2\.elb|elb\.ap-southeast-2)\.amazonaws\.com$ ]] ||
  { echo 'ALB DNS 이름 확인 필요'; exit 1; }
check_http() {
  local want=$1 got
  shift
  got=$(curl -q -s --noproxy '*' --max-time 8 -o /dev/null -w '%{http_code} %{content_type}' "$@") &&
    [[ $got == "$want"* ]]
}
check_http '401 application/json' -H "Host: $host" "http://$alb/api/auth/me" ||
  { echo 'ALB 응답 확인 필요'; exit 1; }

dir=$(mktemp -d /etc/nginx/stockflow-before-alb.XXXXXX)
echo "NGINX_BACKUP=$dir/original"
cp -p "$c" "$dir/original"
cp -p "$c" "$dir/new"
awk -v dns="$alb" '
  $1=="proxy_pass" {sub(/127[.]0[.]0[.]1:8080;/, "$stockflow_alb;")}
  {print}
  $1=="server_name" {
    print "    resolver 169.254.169.253 ipv6=off;"
    print "    resolver_timeout 3s;"
    print "    set $stockflow_alb " dns ";"
  }' "$dir/original" > "$dir/new"

reload() {
  local master before i
  nginx -t >>"$dir/check.log" 2>&1 || return 1
  master=$(cat /run/nginx.pid) || return 1
  before=$(pgrep -P "$master" -f 'nginx: worker process') || return 1
  systemctl reload nginx || return 1
  for i in {1..10}; do
    sleep 1
    if pgrep -P "$master" -f 'nginx: worker process' | grep -Fvxq "$before"; then
      check_http '200 text/html' --connect-to '::127.0.0.1:' "https://$host/login" || return 1
      check_http '401 application/json' --connect-to '::127.0.0.1:' "https://$host/api/auth/me"
      return
    fi
  done
  return 1
}
restore() {
  trap - EXIT HUP INT TERM
  if cp -p "$dir/original" "$dir/restore" && mv -f "$dir/restore" "$c" && reload; then
    echo 'A 기존 경로 복구 완료'
  else
    echo 'A 수동 복구 확인 필요'
  fi
  exit 1
}
trap restore EXIT
trap 'exit 1' HUP INT TERM
mv -f "$dir/new" "$c"
reload || exit 1
trap - EXIT HUP INT TERM
echo 'DuckDNS upstream=ALB login=200 me=401'
SH
```

**복구** · 교체 후 설정 검사, 재로드 또는 HTTPS 확인에 실패하면 원본을 복원하고 기존 경로를 확인한다. `A 수동 복구 확인 필요`가 나오면 A의 백엔드를 유지하고 `NGINX_BACKUP`의 원본과 같은 디렉터리의 `check.log`를 확인한다.

**2026-12-15 전환 결과.** 원본을 `/etc/nginx/stockflow-before-alb.mKNKO5/original`에 백업했다. B만 등록된 내부 ALB로 DuckDNS의 API 전달 대상을 바꾼 뒤 A에서 도메인 HTTPS로 `/login` HTTP 200, 미인증 `/api/auth/me` HTTP 401을 확인했다. 실행 결과는 `DuckDNS upstream=ALB login=200 me=401`이다.

## 08. A 백엔드를 내부 ALB에 추가

### 08-1. A의 사설 IPv4에 TCP 8080 추가

B가 DuckDNS API를 처리하는 동안 **A의 SSM 셸**에서 실행한다. A의 백엔드만 재생성하므로 별도 IPv4 주소와 `127.0.0.1:8081`을 통한 API 요청은 잠시 중단될 수 있다. A의 Nginx와 공유 Redis는 유지한다.

[#84에서 확인한 A의 기본 이미지](issue-84-aws-demo-cicd.md#10-1-compose-이미지-설정-확인)는 실제 배포 버전과 다를 수 있다. 현재 컨테이너의 다이제스트로 [이미지 설정만 덮어써서](https://docs.docker.com/compose/how-tos/multiple-compose-files/merge/) 적용과 복구에 같은 이미지를 쓴다. 포트는 [배포 시에도 사용하는](../../deploy/demo/deploy-release.sh) 기본 `compose.yaml`에 추가한다.

```bash
sudo bash <<'SH'
set -euo pipefail
umask 077
cd /home/ubuntu/stockflow-demo
exec 9>/var/lock/stockflow-demo-deploy.lock
flock -n 9 || { echo 'A 배포 진행 중'; exit 1; }

conf=/etc/nginx/conf.d/stockflow-https-domain.conf
host=$(awk '$1=="server_name" {sub(/;.*/, "", $2); print $2}' "$conf")
status() { curl -q -s --noproxy '*' -o /dev/null -w '%{http_code}' "$@"; }
domain() { status --max-time 5 --connect-to '::127.0.0.1:' "https://$host/api/auth/me"; }
[[ $host =~ ^[a-z0-9-]+\.duckdns\.org$ && $(grep -Fc 'proxy_pass http://$stockflow_alb;' "$conf") == 2 ]] &&
  [[ $(domain) == 401 ]] || { echo '07절 경로 확인 필요'; exit 1; }

meta=http://169.254.169.254/latest
get() { curl -q -fsS --noproxy '*' --max-time 4 "$@"; }
token=$(get -X PUT -H 'X-aws-ec2-metadata-token-ttl-seconds: 60' "$meta/api/token")
ip=$(get -H @- "$meta/meta-data/local-ipv4" <<<"X-aws-ec2-metadata-token: $token")
unset token
[[ $ip =~ ^(10\.[0-9]+|172\.(1[6-9]|2[0-9]|3[01])|192\.168)\.[0-9]+\.[0-9]+$ ]] ||
  { echo 'A 사설 IPv4 확인 필요'; exit 1; }

dc() { docker compose -f compose.yaml "$@"; }
ports() { docker port "$(dc ps -q backend)" 8080/tcp | sort; }
ready() { [[ $(status --max-time 2 "http://$1:8080/api/auth/me") == 401 ]]; }
id=$(dc ps -q backend)
redis=$(dc ps -q redis)
ref=$(docker inspect -f '{{.Config.Image}}' "$id")
image=$(docker inspect -f '{{.Image}}' "$id")
[[ -n $redis && $ref =~ /stockflow-demo@sha256:[0-9a-f]{64}$ &&
   $(docker image inspect -f '{{.Id}}' "$ref") == "$image" ]] ||
  { echo 'A 실행 이미지 또는 Redis 확인 필요'; exit 1; }

local_port=127.0.0.1:8080
both=$(printf '%s\n' "$local_port" "$ip:8080" | sort)
if [[ $(ports) == "$both" ]] && grep -Fq "$ip:8080:8080" compose.yaml && ready 127.0.0.1 && ready "$ip"; then
  echo 'A 이미 적용됨 | loopback=401 private=401'; exit 0
fi
[[ $(ports) == "$local_port" && $(grep -c ':8080:8080' compose.yaml) == 1 ]] &&
  ready 127.0.0.1 || { echo '기존 A 설정 또는 응답 확인 필요'; exit 1; }

backup=$(mktemp ./compose.before-alb.XXXXXX)
cp -p compose.yaml "$backup"
echo "A backup=$backup"
printf 'services:\n  backend:\n    image: "%s"\n' "$ref" > "$backup.image.yaml"
cp -p "$backup" "$backup.new"
awk -v ip="$ip" '
  {print}
  /^[[:space:]]*-[[:space:]]+["\047]?127[.]0[.]0[.]1:8080:8080["\047]?[[:space:]]*$/ {
    sub(/127[.]0[.]0[.]1/, ip); print; n++
  }
  END {if (n != 1) exit 1}' "$backup" > "$backup.new" ||
  { echo 'A 포트 표기 확인 필요'; exit 1; }
docker compose -f "$backup.new" -f "$backup.image.yaml" config --quiet

apply() {
  dc -f "$backup.image.yaml" up -d --no-deps --pull never backend >>"$backup.log" 2>&1 || return 1
  if [[ $1 == "$both" ]]; then
    code=$(domain) || code=000
    echo "A 재기동 직후 DuckDNS me=$code"
  fi
  [[ $(docker inspect -f '{{.Image}}' "$(dc ps -q backend)") == "$image" &&
     $(dc ps -q redis) == "$redis" && $(ports) == "$1" ]] || return 1
  for n in {1..45}; do
    if ready 127.0.0.1 && { [[ $1 == "$local_port" ]] || ready "$ip"; }; then return 0; fi
    sleep 2
  done
  return 1
}
restore() {
  trap - EXIT HUP INT TERM
  if cp -p "$backup" "$backup.restore" && mv -f "$backup.restore" compose.yaml && apply "$local_port"; then
    echo 'A 기존 포트 복구 완료'
  else
    echo 'A 복구 확인 필요'
  fi
  exit 1
}
trap restore EXIT
trap 'exit 1' HUP INT TERM
mv -f "$backup.new" compose.yaml
apply "$both" || exit 1
trap - EXIT HUP INT TERM
[[ $code == 401 ]] || { echo 'A 포트 적용됨 | 대상 등록 보류, DuckDNS 확인 필요'; exit 1; }
echo 'A image=unchanged redis=unchanged loopback=401 private=401'
SH
```

**진행 기준** · 재생성 직후 DuckDNS의 미인증 API가 HTTP 401을 반환하고 A의 이미지와 Redis 컨테이너 ID가 유지되며 A의 루프백과 사설 IPv4가 모두 HTTP 401이면 08-2절로 진행한다. 이미 적용된 경우에는 두 주소의 응답만 확인하고 재생성을 생략한다.

**복구** · 포트 적용에 실패하면 원본 파일과 기존 이미지로 A 백엔드를 복구한다. `A 복구 확인 필요`가 나오면 `A backup=` 경로의 원본, 같은 경로에 `.image.yaml`을 붙인 이미지 설정과 `.log`를 붙인 실행 로그를 확인한다. DuckDNS 응답만 실패하면 적용한 포트를 유지하고 대상 등록을 보류한다.

### 08-2. A의 보안 그룹 추가와 대상 등록

1. **EC2 → 인스턴스 → stockflow-server-1 → 작업 → 보안 → 보안 그룹 변경**에서 기존 그룹을 모두 유지하고 `stockflow-demo-backend-sg`만 추가해 저장한다. 04절의 기존 규칙을 사용한다.
2. **EC2 → 대상 그룹 → stockflow-demo-api-tg → 대상**에서 B가 `Healthy`인 상태로 **대상 등록**을 누른다. A(`stockflow-server-1`)만 선택하고 포트 `8080`으로 **아래 보류 중인 항목으로 포함 → 보류 중인 대상 등록**을 누른다.
3. [등록한 대상이 초기 상태 검사를 통과하면](https://docs.aws.amazon.com/ko_kr/elasticloadbalancing/latest/application/target-group-register-targets.html) ALB가 A에도 요청을 보낸다. A가 `Unhealthy`이면 B를 유지하고 A의 상태 확인 세부 정보를 확인한다.

**2026-12-15 적용 결과.** A의 원본을 `/home/ubuntu/stockflow-demo/compose.before-alb.Fwigr7`에 백업했다. A 백엔드 재기동 직후 DuckDNS의 미인증 `/api/auth/me`가 HTTP 401을 반환했다. 백엔드 이미지와 Redis 컨테이너 ID가 유지됐고 A의 루프백과 사설 IPv4에서도 HTTP 401을 확인했다.

**2026-12-15 등록 결과.** A는 `stockflow-demo-app`, `ec2-rds-1`을 유지하고 `stockflow-demo-backend-sg`를 추가했다. `stockflow-demo-api-tg`에 등록된 A·B 두 대상 모두 TCP 8080에서 `Healthy`를 확인했다.

<a id="alb-request-distribution"></a>

## 09. 같은 HTTPS 주소의 요청 분산 확인

ALB 상태 검사와 구분하기 위해 미인증 `GET /api/auth/me?sf86=check1`을 사용한다. A·B의 기본 네트워크 인터페이스에서 [tcpdump](https://man7.org/linux/man-pages/man8/tcpdump.8.html)로 이 요청의 시작 부분과 일치하는 수신 패킷만 집계한다. 패킷 내용은 출력하거나 파일로 저장하지 않는다.

### 09-1. A·B의 SSM 셸에서 각각 실행

두 서버에서 `listening on`이 표시되면 그대로 두고 09-2절을 실행한다. `tcpdump`가 없으면 설치를 보류한다.

```bash
(
  nic=$(ip -4 route show default | awk 'NR==1 {print $5}')
  test -n "$nic" || exit 1
  filter=$(python3 - <<'PY'
prefix = b"GET /api/auth/me?sf86=check1"
print("ip and tcp dst port 8080", end="")
for i in range(0, len(prefix), 4):
    print(f" and tcp[((tcp[12] & 0xf0) >> 2) + {i}:4] = 0x{prefix[i:i+4].hex()}", end="")
PY
  ) || exit 1
  sudo tcpdump -p -nn -i "$nic" -Q in -q "$filter" >/dev/null
)
```

### 09-2. 로컬 PC의 PowerShell에서 한 번 실행

기존 DuckDNS HTTPS 주소를 입력한다. 요청이 끝나면 두 SSM 셸에서 각각 `Ctrl+C`를 누르고 `packets captured` 값을 기록한다.

```powershell
$origin = (Read-Host 'DuckDNS HTTPS 주소').Trim().TrimEnd('/')
$codes = 1..12 | ForEach-Object {
    $code = curl.exe -q -s --max-time 8 -o NUL -w '%{http_code}' "$origin/api/auth/me?sf86=check1"
    if ($LASTEXITCODE -eq 0) { $code } else { '000' }
}
$codes | Group-Object | Select-Object Name, Count
```

**판정 기준** · PC에서 HTTP 401이 12건이고 양쪽 모두 1건 이상이며 A·B의 합이 12건이면 요청 분산을 확인한다. 두 서버의 수가 같을 필요는 없다. 재전송이나 분할로 집계가 맞지 않으면 패킷 수를 처리 건수로 확정하지 않는다.

**2026-12-15 확인 결과.** 같은 DuckDNS HTTPS 주소로 보낸 12건 모두 HTTP 401을 반환했다. A·B에서 각각 `6 packets received by filter`, `0 packets dropped by kernel`을 확인했다. 두 서버에 테스트 요청이 분산된 근거다. [tcpdump 통계](https://man7.org/linux/man-pages/man8/tcpdump.8.html) 중 `packets captured`의 숫자는 전달된 출력에 없어 서버별 집계는 필터 수신 기준으로 기록한다.

## 10. 순차 배포용 ALB 권한 추가

[Demo deployment](../../.github/workflows/demo-deploy.yml)의 GitHub OIDC 역할 `stockflow-demo-github-deploy`에 인라인 정책 `StockFlowDemoAlbRolling`을 추가한다. [대상 그룹·상태 조회](https://docs.aws.amazon.com/service-authorization/latest/reference/list_awselasticloadbalancingv2.html)는 시드니 리전으로, 등록·해제는 `stockflow-demo-api-tg`의 ARN으로 제한한다. 워크플로는 이름으로 ARN을 조회한다.

**AWS CloudShell**에서 한 번 실행한다. 같은 이름의 다른 정책은 덮어쓰지 않는다. 실제 대상 등록 상태와 트래픽은 유지한다.

```bash
python3 - <<'PY'
import boto3, json
from botocore.exceptions import ClientError

region = "ap-southeast-2"
iam = boto3.client("iam")
elb = boto3.client("elbv2", region_name=region)
key = dict(RoleName="stockflow-demo-github-deploy", PolicyName="StockFlowDemoAlbRolling")
try:
    tg, = elb.describe_target_groups(Names=["stockflow-demo-api-tg"])["TargetGroups"]
    if (tg["TargetType"], tg["Protocol"], tg["Port"]) != ("instance", "HTTP", 8080):
        raise SystemExit("대상 그룹 설정 확인 필요")
    policy = {"Version": "2012-10-17", "Statement": [
        {"Effect": "Allow", "Resource": "*",
         "Action": ["elasticloadbalancing:DescribeTargetGroups",
                    "elasticloadbalancing:DescribeTargetHealth"],
         "Condition": {"StringEquals": {"aws:RequestedRegion": region}}},
        {"Effect": "Allow", "Resource": tg["TargetGroupArn"],
         "Action": ["elasticloadbalancing:DeregisterTargets",
                    "elasticloadbalancing:RegisterTargets"]}
    ]}
    try:
        current = iam.get_role_policy(**key)["PolicyDocument"]
    except iam.exceptions.NoSuchEntityException:
        iam.put_role_policy(**key, PolicyDocument=json.dumps(policy))
        print("ALB 배포 정책 추가 완료")
    else:
        if current != policy:
            raise SystemExit("동일 이름의 다른 정책이 있어 변경하지 않았습니다.")
        print("ALB 배포 정책 이미 적용됨")
except ClientError as e:
    raise SystemExit(e.operation_name + " " + e.response["Error"]["Code"])
PY
```

**2026-12-15 적용 결과.** 운영자가 CloudShell에서 `StockFlowDemoAlbRolling` 정책 추가 완료를 확인했다. GitHub OIDC 세션에서의 실제 권한 사용은 첫 배포에서 확인한다.

## 11. ALB 순차 배포와 복구

[Demo deployment](../../.github/workflows/demo-deploy.yml)의 [ALB 제어 스크립트](../../deploy/demo/rollout.py)가 배포 대상의 등록을 관리한다. [DB 스키마 운영](db-schema-operations.md)에 따라 기존 버전과 새 버전이 모두 동작하는 스키마에서만 실행한다. 구버전이 사용하는 컬럼 삭제는 복구 가능 기간이 끝난 뒤 별도로 진행한다.

1. 기존 SSM 사전 검사로 양쪽의 백엔드 다이제스트가 같은지 확인한다. 대상 그룹에는 A와 B만 포트 8080으로 등록돼 있고 둘 다 `healthy`여야 한다.
2. B를 등록 해제한다. A가 정상인 동안 [연결 드레이닝](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/edit-target-group-attributes.html#deregistration-delay)이 끝나 B가 대상 목록에서 사라진 뒤 [B 배포](../../deploy/demo/deploy-b-backend.sh)를 실행한다. 로컬 검사에 성공하면 B를 다시 등록하고 `healthy`가 될 때까지 기다린다.
3. B의 복귀가 확인되면 AWS OIDC 세션을 새로 발급받고 두 대상의 상태를 다시 확인한다. A도 같은 순서로 제외하고 [A 배포](../../deploy/demo/deploy-release.sh)를 실행한다. B와 동일한 백엔드 다이제스트를 사용한다. Nginx와 Redis는 유지하고 해시가 붙은 정적 파일을 먼저 추가한 뒤 `index.html`을 원자적으로 교체한다. 이전 화면이 참조하는 파일은 복구 후에도 유지한다.
4. A의 복귀를 확인하고 러너에서 공개 HTTPS의 로그인 화면, 미인증 API와 JS·CSS를 확인한다. A가 빠져 있을 때의 HTTPS 검사는 B를 거치므로 A의 로컬 검사와 ALB 복귀 결과도 함께 확인한다.

대상 상태는 5초 간격으로 조회한다. 등록 해제 대기는 최대 390초, 정상 복귀 대기는 최대 240초다. [ALB의 기본 등록 취소 지연](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/edit-target-group-attributes.html#deregistration-delay)은 300초다. 콘솔의 지연 설정은 변경하지 않는다.

**신규 이미지 복귀 조건.** [로컬 준비 상태 검사](../../deploy/demo/verify-backend.sh)는 임시 후보와 교체한 컨테이너 각각에서 최대 90초 동안 미인증 `GET /api/auth/me`의 401과 `GET /internal/deploy/ready`의 204를 확인한다. 내부 경로는 `demo` 프로파일에서 애플리케이션의 DB `SELECT 1`과 Redis `PING`이 모두 성공하면 204, 실패하면 503을 반환한다. Nginx의 공개 API 경로에는 추가하지 않는다. 이전 이미지 복구 시에만 내부 경로가 없는 버전의 404를 허용한다.

**시간 제한.** 배포 잡은 90분이다. B 등록 해제 전과 A 등록 해제 전에 각각 [1시간짜리 AWS 세션](https://github.com/aws-actions/configure-aws-credentials)을 사용한다. 등록 해제·SSM·복귀 대기 상한의 합은 B 배포와 자체 복구가 2,380초, A 배포와 B 역순 복구가 2,795초다. 두 서버를 교체한 뒤 역순 복구하는 경로 전체는 3,985초다.

<a id="alb-recovery"></a>

### 11-1. 중단과 복구 기준

| 상황 | 처리 |
|---|---|
| 정상 배포를 위한 등록 해제 중 반대편 장애 또는 시간 초과 | 아직 교체하지 않은 대상을 재등록하고 해당 대상의 정상 복귀까지 확인한 뒤 배포 중단 |
| B 복귀 후 A 등록 해제 직전 또는 도중에 B 비정상 | A 배포를 시작하지 않는다. A의 정상 상태를 확인한 뒤 B를 이전 버전으로 복구 |
| B가 교체 전에 실패하거나 자체 복구 성공 | B를 복귀시키고 A 배포 중단 |
| B가 새 버전으로 기동했지만 ALB 복귀 시간 초과 | A가 정상일 때 B를 다시 제외하고 이전 이미지로 복구 후 재등록. 복구에 성공해도 배포는 실패로 종료 |
| A가 교체 전에 실패하거나 자체 복구 성공 | A를 먼저 복귀시킨 뒤 B를 제외하고 이전 버전으로 복구. `test-rollback`도 이 경로 사용 |
| A의 ALB 복귀 시간 초과 | B가 정상일 때만 A를 제외한다. 두 대상 모두 비정상이면 추가 등록 해제를 중단하고 수동 복구 |
| A 신규 버전이 정상 복귀했지만 B가 비정상 | A를 유지하고 배포 실패로 종료한다. B의 상태 사유와 실행 버전을 확인한다. |
| SSM 결과 불명, 권한 오류, 실행 취소 | 추가 교체를 중단한다. Actions 요약과 SSM 실행 상태, 실제 대상 목록을 대조한 뒤 재개 |

A 자체 복구 판정에는 기존 이미지 ID, 로컬 백엔드와 Nginx의 로그인 화면·JS·CSS 응답을 사용한다. A가 제외된 동안 B를 거치는 공개 API 응답은 A의 복구 판정에서 제외하고 복구 후 러너에서 다시 확인한다.

수동 복구할 때는 정상 서버 한 대를 유지한다. 복구할 서버가 대상에 남아 있으면 먼저 등록을 해제하고 드레이닝 완료 후 [해당 실행의 백업](issue-84-aws-demo-cicd.md#manual-recovery)으로 복원한다. 해당 서버를 다시 등록해 `Healthy`를 확인한 뒤 다른 서버를 복구한다. 두 서버의 버전과 대상 상태가 일치하기 전에는 재배포하지 않는다.

### 11-2. 검증 현황

**2026-12-15 로컬 모의 검증.** `python3 -B -m unittest discover -s deploy/demo` 17건과 준비 상태 컨트롤러 테스트 3건을 통과했다. B가 HTTP 502를 반환하는 셸 모의 실행에서 A의 내부 응답이 204 또는 기존 이미지의 404이면 `rolled-back`, 503이면 `rollback-unverified`로 판정했다.

**실제 배포 검증 완료.** 정상 순차 배포와 로그인 유지 결과는 14절, B 상태 검사 실패 시 자동 복구와 A 배포 중단 결과는 15절에 기록했다.

## 12. 순차 배포 전 시연 DB 확인

[배포 #9](https://github.com/heebaek200/stockflow/actions/runs/49223283935) 이후 [#180 병합 커밋](https://github.com/heebaek200/stockflow/commit/ab7588e5268633312ddf40ff506d034e5c792c47)까지 V005와 V006이 추가됐다. 시연 RDS에서 스키마를 조회할 수 있는 운영 계정으로 실행한다.

```sql
SELECT EXISTS (
           SELECT 1 FROM information_schema.tables
            WHERE table_schema = 'stockflow' AND table_name = 'stock_receipt_request'
       ) AS v005_table
     , (SELECT CONCAT(column_type, ' nullable=', is_nullable)
          FROM information_schema.columns
         WHERE table_schema = 'stockflow' AND table_name = 'purchase_order_line'
           AND column_name = 'base_unit') AS v006_column
     , (SELECT check_clause FROM information_schema.check_constraints
         WHERE constraint_schema = 'stockflow'
           AND constraint_name = 'ck_purchase_order_line_base_unit') AS v006_check;
```

`v005_table`이 1이면 `SHOW CREATE TABLE stockflow.stock_receipt_request`로 기존 정의를 확인한다. [DB 스키마 운영](db-schema-operations.md#신규-db-준비-및-기존-db-변경)에 따라 누락된 구문만 적용하고 기존 정의가 다르면 배포를 보류한다.

**조회 결과.** 시연 RDS의 `SHOW CREATE TABLE` 결과가 V005의 컬럼 7개, 복합 기본 키, 고유 키와 외래 키 정의에 일치했다. V006의 `base_unit`은 `VARCHAR(32) NULL`이며 CHECK 제약은 NULL 또는 `EA`, `G`, `ML`을 허용한다. 두 SQL 모두 재적용하지 않았다. 배포 대상 커밋은 [Foundation CI #202](https://github.com/heebaek200/stockflow/actions/runs/49472219359)를 통과했다.

## 13. 배포 전·중·후 HTTPS 연속 측정

로컬 PC의 저장소 루트에서 [측정 스크립트](../../deploy/demo/monitor_rollout.py)를 인자 없이 실행한다. 로그인 대상은 [운영 매뉴얼](aws-demo-operations.md#적용-환경)의 공개 시연 주소로 고정되어 있다. 활성 점포가 있는 테스트 점주로 한 번 로그인한다.

```powershell
python -B deploy/demo/monitor_rollout.py
```

1. 첫 출력이 `화면=200 대시보드=200 실패=0`이면 측정을 유지한 채 배포를 시작한다.
2. 각 회차에 `/login`의 HTML과 첫 활성 점포의 인증된 대시보드 API를 조회하고 2초 후 반복한다. 10분마다 같은 세션의 쿠키로 토큰을 갱신한다. 실패한 요청은 재시도하지 않는다.
3. Actions 종료 후 다음 10회 단위 출력까지 기다린 뒤 Ctrl+C로 종료한다. 임시 폴더의 CSV에는 UTC 시각, 요청 종류, 결과만 남는다. 실행 시간대와 대조해 배포 전·중·후 응답과 전체 실패 0건을 확인한다.

**배포 전 첫 측정.** 로그인 화면과 점주 대시보드가 모두 HTTP 200을 반환했고 누적 실패는 0건이었다.

<a id="alb-rollout-test"></a>

## 14. 정상 순차 배포

13절의 측정을 유지한 채 [Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)에서 **Run workflow**를 선택한다. 브랜치는 `main`, `commit`은 12절에서 확인한 `ab7588e5268633312ddf40ff506d034e5c792c47`, `mode`는 `deploy`로 지정한다.

**2026-12-15 [Demo deployment #11](https://github.com/heebaek200/stockflow/actions/runs/49478070671) 성공.** [서버 전환 로그](https://github.com/heebaek200/stockflow/actions/runs/49478070671/job/152315189416)에서 B의 정상 복귀 후 A를 제외한 순서를 확인했다. 시각은 KST 기준이다.

| 대상 | 등록 해제 요청 | 드레이닝 완료 | 적용 결과 | ALB 정상 복귀 |
|---|---|---|---|---|
| B | 15:19:50 | 15:24:56 | `applied` | 15:26:08 |
| A | 15:26:12 | 15:31:18 | `deployed` | 15:32:25 |

배포 후 러너에서 로그인 화면과 JS·CSS는 200, 미인증 `/api/auth/me`는 401을 반환했다.

**연속 측정 결과.** 로컬 CSV의 첫 340회(15:14:15~15:33:19)를 [첫 작업](https://github.com/heebaek200/stockflow/actions/runs/49478070671/job/152314457819) 시작과 서버 전환 작업 종료로 나눴다.

| 구간 | 로그인 화면 200 | 인증 대시보드 200 |
|---|---:|---:|
| 배포 전 | 69 | 69 |
| 배포 중 (15:18:08~15:32:30) | 256 | 256 |
| 배포 후 | 15 | 15 |

최초 점주 로그인과 계정 조회, 15:24:20 세션 갱신도 각각 200이었다. 재로그인 없이 총 683건 모두 성공했고 연결 실패·타임아웃·5xx는 각각 0건이었다.

<a id="alb-recovery-test"></a>

## 15. B의 ALB 상태 검사 실패와 복구

시연 사용이 없는 시간에 운영자가 진행한다. 시험 중에는 A 한 대가 공개 API를 처리한다. A 교체 후 실패를 유도하는 `test-rollback`은 사용하지 않는다.

1. 13절 측정을 새로 시작한다. 대상 그룹의 A·B가 모두 `Healthy`이고 B의 보안 그룹이 04-2절과 일치하는지 확인한다. B의 [보안 그룹 변경](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/changing-security-group.html) 화면을 열어 둔다.
2. 14절과 동일한 커밋으로 새 `deploy` 실행을 시작한다. **Deploy and check the demo environment → Drain and deploy B and verify its return**에서 첫 `B: drain complete`를 확인한다. A가 `Healthy`이고 B가 대상 목록에서 사라진 동안 B에서만 `stockflow-demo-backend-sg` 연결을 해제하고 저장한다. 이미 `B: register-targets`가 출력됐거나 B가 다시 보이면 변경하지 않는다. 공유 규칙, A, B의 기존 두 그룹은 변경하지 않는다.
3. `B apply: applied` 후 B가 [상태 검사](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/target-group-health-checks.html)를 통과하지 못하는지 확인한다. 240초 대기 후 `B failed ALB health checks`에 이어 두 번째 `B: deregister-targets`가 출력되면 즉시 B에 원래 그룹을 다시 연결한다. 작업 종료까지 기다리지 않는다.
4. `B restore: restored`와 `B: healthy`, A 등록 해제·배포 단계 건너뜀, 공개 요청 실패 0건을 확인한다. 복구 후에도 해당 실행은 실패로 종료된다. 실행 전후 다이제스트가 같으면 다른 이미지로의 전환은 검증 범위에서 제외한다.

실행 취소, 예기치 않은 오류, A 상태 이상 시 B의 보안 그룹 연결을 즉시 원복한다. 두 대상이 정상으로 돌아오지 않으면 11-1절에 따라 복구한다.

**2026-12-15 [Demo deployment #12](https://github.com/heebaek200/stockflow/actions/runs/49481321279) 장애 복구 검증 통과.** [사전 검사](https://github.com/heebaek200/stockflow/actions/runs/49481321279/job/152325315338)에서 A·B의 기존 이미지가 모두 `sha256:af1a4b73c1f2…`였다. #11과 같은 커밋을 다시 빌드한 이미지(`sha256:965c5b0d6ee4…`)를 B에 적용했다. 운영자는 B의 보안 그룹을 분리한 뒤 2개, 두 번째 등록 해제 시 원복한 뒤 3개가 연결된 것을 확인했다.

| 시각(KST) | [서버 전환 로그](https://github.com/heebaek200/stockflow/actions/runs/49481321279/job/152325946435) |
|---|---|
| 15:48:54 | B 이미지 적용 성공 후 ALB 재등록 |
| 15:52:55~15:52:56 | B 상태 검사 시간 초과(`unhealthy`)로 복구 시작, B 등록 해제 |
| 15:58:34 | `B restore: restored` 후 B 재등록 |
| 15:58:43 | `B: healthy` 확인 후 최초 상태 검사 실패를 유지해 작업 종료. A 등록 해제와 배포는 모두 `skipped` |

**공개 HTTPS 연속성.** 15:36:08~15:59:38 첫 420회 동안 화면과 인증 대시보드 각 420건, 점주 로그인과 계정 조회 각 1건, 세션 갱신 2건이 모두 200이었다. B의 첫 재등록부터 상태 검사 시간 초과까지 화면과 대시보드 각 72건이 포함된다. 총 844건 중 연결 실패·타임아웃·5xx는 각각 0건이었다.
