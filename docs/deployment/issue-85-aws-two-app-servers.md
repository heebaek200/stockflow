# #85 AWS 시연 앱 서버 2대 구성

- [이슈 #85](https://github.com/heebaek200/stockflow/issues/85)
- 기준 환경 · [#83 최초 배포](issue-83-aws-demo-first-deploy.md) · [#84 배포와 복구](issue-84-aws-demo-cicd.md#deploy-and-recover)
- 구성 계약 · [프로파일과 환경변수](../convention.md#프로파일과-환경변수)

## 00. AWS 단일 클라우드 유지 결정

**2026-12-10 결정.** 이번 시연에서는 앱 서버 두 대를 AWS EC2에 구성한다. 검토한 대안은 기존 EC2·RDS·Redis·ECR을 유지하면서 두 번째 앱 서버만 타사 VPS에 배치하는 구성이었다. 아래 비교는 설계 단계의 판단이며, 타사 VPS를 구축하거나 성능을 측정한 결과는 없다.

### 두 구성을 비교한 기준

#85에서 확인하려는 동작은 **A가 발급한 JWT를 B가 받아들이고, 점주가 점원 권한을 회수하면 바로 다음 요청부터 A와 B가 모두 해당 기능을 차단하는 것**이다. 같은 앱 버전, JWT 키 집합, 세션을 보관하는 Redis와 권한을 보관하는 RDS를 공유하면 두 EC2에서도 이 조건을 재현할 수 있다. 타사 VPS를 도입하면 여기에 클라우드 간 사설망 구성, 서로 다른 인프라에 동일 이미지를 배포하는 경험, 원격 데이터 접근의 지연 분석이 더해진다.

| 비교 항목 | 채택한 AWS 구성 | 검토한 멀티 클라우드 구성 |
|---|---|---|
| 서비스 진입점 | 후속 단계에서 ALB가 두 EC2의 상태를 확인하고 요청을 분산한다. | DuckDNS는 주소를 제공하고, 기존 EC2의 HAProxy가 상태 확인·요청 분산·배포 중 대상 제외와 복귀를 담당한다. |
| 공유 데이터 | 동일 VPC에서 두 앱이 비공개 RDS와 하나의 Redis를 사용한다. 현재 Docker 내부망에 있는 Redis에는 B용 사설 접근 경로가 필요하다. | B에서 Tailscale 또는 WireGuard를 거쳐 AWS에 접근한다. 비공개 RDS의 DNS·라우팅·TLS와 Redis의 VPN 접근 제어까지 맞춰야 한다. |
| 배포와 복구 | 기존 GitHub Actions·OIDC·ECR·SSM 배포 경로를 두 번째 EC2로 확장한다. | 같은 ECR 이미지를 쓰되 타사 서버에도 이미지 인증, 원격 배포, 실패 시 이전 버전 복구 경로를 마련해야 한다. |

### 결정에 영향을 준 장애 범위와 비용

**앱 서버를 다른 클라우드에 두어도 이 구성의 서비스 진입점과 데이터는 AWS에 남는다.** 예를 들어 HAProxy와 Redis를 함께 둔 EC2 A가 중단되면, 타사 서버 B가 살아 있어도 사용자의 요청이 B에 도달하지 못한다. B에 직접 접근하더라도 공유 Redis 세션을 조회할 수 없다. 여기에 VPN 장애가 발생하면 B에서 RDS와 Redis로 향하는 경로도 끊긴다. 클라우드 간 왕복 지연이 인증 요청에 미칠 영향은 검토했으나 실측하지 않았다.

검토 당시 타사 VPS 임대료는 **월 10~12달러**, 구축 실작업은 **3~5일**, 장애 분석까지 고려한 일정은 **1~2주**로 가정했다. ALB 요금을 줄일 여지는 있었지만 업체 견적, AWS 잔여 크레딧, 클라우드 간 전송료를 반영한 총액은 산출하지 않았다. 팀 일정에는 구축 외에도 두 배포 경로의 장애 대응을 인수인계하고, 실패하면 기존 구성으로 복귀할 시간이 필요했다.

**선택의 기준은 최종 시연 전에 어떤 문제를 실제로 검증할 수 있는가였다.** 팀은 제한된 일정을 서버 간 인증·권한 회수와 배포 중 장애 대응에 쓰기로 했다. [#85](https://github.com/heebaek200/stockflow/issues/85)는 공유 자원과 교차 인증을, [#86](https://github.com/heebaek200/stockflow/issues/86)은 ALB 기반 로드밸런싱과 무중단 배포를 다룬다. 향후 클라우드 단위 장애에도 서비스를 유지해야 하거나 실측 비용이 이전을 정당화할 때 이 결정을 재검토한다.

## 01. 기존 시연 서버 확인

A는 기존 시연 EC2다. AWS 콘솔의 시드니 리전에서 A와 별도의 시연용 EC2가 이미 있는지 확인한다. Systems Manager의 관리형 노드에서 해당 인스턴스의 연결 상태를 확인한다.

A의 관리자 터미널에서 실행한다.

```bash
cd ~/stockflow-demo
sudo docker compose ps backend redis
backend_id=$(sudo docker compose ps -q backend)
test -n "$backend_id" &&
    sudo docker inspect --format '{{.Config.Image}}' "$backend_id"
sudo docker compose exec -T redis redis-cli PING
```

진행 기준은 A의 백엔드가 실행 중이고, 실행 이미지의 ECR 다이제스트와 Redis의 `PONG`을 확인하는 것이다. 기존 배포의 커밋 SHA는 해당 이미지 다이제스트와 일치하는 [Demo deployment 실행](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)에서 확인한다. 매뉴얼에는 커밋 SHA와 확인 결과만 기록한다. 환경 파일과 비밀 값은 출력하지 않는다.

**2026-12-11 확인 결과.** A는 실행 중이며 EC2 상태 검사 통과, SSM Ping 상태는 `Online`, Redis 응답은 `PONG`이다. 재사용할 B 후보는 없다. A의 백엔드 이미지 다이제스트 `sha256:8a60eb243227c12dccf7a120112cb33daa69d00699a99c9fc0e8b80971e38808`는 [시연 배포 실행](https://github.com/heebaek200/stockflow/actions/runs/48516672830)의 커밋 `a15f317405eb056791392a94210f4d828fc36823`과 일치한다.

## 02. 서버 B 생성 설정안

시드니 리전의 **EC2 → 인스턴스 → 인스턴스 시작**에서 다음 값으로 설정한다. 아래 값은 생성 전 제안이며, 기동하면 EC2·EBS와 사용 중인 공인 IPv4에 요금이 발생할 수 있다.

| 항목 | 설정 |
|---|---|
| 이름 및 이미지 | `stockflow-server-2`, Ubuntu Server 24.04 LTS, x86-64 |
| 인스턴스 및 스토리지 | A의 최초 배포와 같은 `t3.small`, 루트 EBS `gp3` 16 GiB |
| 네트워크 | A와 같은 VPC. 기존 공개 서브넷에서 인터넷 게이트웨이를 통해 SSM·ECR에 연결할 경우 퍼블릭 IPv4 자동 할당을 활성화한다. |
| 보안 그룹 | B 전용 보안 그룹을 생성하고 인바운드 규칙은 비워 둔다. SSM·ECR 및 패키지 다운로드를 위한 아웃바운드를 유지한다. |
| 관리 접근 | SSM으로 접속한다. 키 페어 없이 진행하고, 고급 세부 정보에서 A가 사용하는 SSM·ECR 읽기용 IAM 인스턴스 프로파일을 선택한다. |

설정과 비용을 확인한 뒤 인스턴스를 시작한다. B가 EC2 상태 검사를 통과하고 SSM 관리형 노드에서 `Online`이면 공유 자원 연결 단계로 진행한다.

**2026-12-11 기동 결과.** B(`stockflow-server-2`)는 `ap-southeast-2b`에서 `t3.small`로 실행 중이며 EC2 상태 검사 3/3을 통과했다. Fleet Manager에서 B의 SSM Ping 상태 `Online`을 확인했다.

## 03. 서버 B에 기존 RDS 접근 그룹 연결

[#83 배포 기록](issue-83-aws-demo-first-deploy.md)에 따르면 시연 RDS의 MySQL 인바운드(TCP 3306)는 EC2 측 보안 그룹 `ec2-rds-1`을 소스로 허용한다.

1. 시드니 리전의 **EC2 → 인스턴스**에서 `stockflow-server-2`를 선택하고 **작업 → 보안 → 보안 그룹 변경**을 연다.
2. B의 기존 보안 그룹을 유지한 채 `ec2-rds-1`을 추가하고 저장한다. RDS 측 그룹 `rds-ec2-1`과 이름을 구분한다.

이 단계는 네트워크 접근 설정까지다. 실제 DB 연결은 B의 백엔드를 기동할 때 확인한다.

**2026-12-11 연결 결과.** B에 `launch-wizard-4`와 `ec2-rds-1`이 함께 연결되어 있고 인바운드 규칙은 비어 있다.

## 04. 서버 B에 Docker 설치

**EC2 → 인스턴스 → stockflow-server-2 → 연결 → Session Manager → 연결**에서 B의 셸을 연다. 새 인스턴스에 #83과 같은 방식으로 Docker를 설치한다.

```bash
curl -fsSL https://get.docker.com -o /tmp/get-docker.sh &&
  sudo sh /tmp/get-docker.sh &&
  sudo docker info --format 'Docker Engine {{.ServerVersion}}' &&
  sudo docker compose version
```

**2026-12-11 설치 결과.** 서버 B에서 Docker Engine 29.10.2와 Docker Compose v5.8.1을 확인했다.

## 05. 서버 B에 백엔드 이미지 다운로드

B의 SSM 셸에서 인스턴스 역할로 ECR에 로그인하고 01절에서 확인한 A의 이미지를 다이제스트로 지정해 받는다.

```bash
region=ap-southeast-2
digest=sha256:8a60eb243227c12dccf7a120112cb33daa69d00699a99c9fc0e8b80971e38808

(command -v aws >/dev/null || sudo snap install aws-cli --classic) &&
  account=$(aws sts get-caller-identity --query Account --output text --region "$region") &&
  registry="$account.dkr.ecr.$region.amazonaws.com" &&
  aws ecr get-login-password --region "$region" |
    sudo docker login --username AWS --password-stdin "$registry" &&
  sudo docker pull "$registry/stockflow-demo@$digest"
```

**2026-12-11 다운로드 결과.** B에서 ECR 로그인이 성공했고, 내려받은 백엔드 이미지의 다이제스트가 01절의 A와 일치했다.

## 06. B에서 A의 Redis로 접근할 보안 그룹 규칙 설정

EC2에서 `stockflow-server-1`의 **보안** 탭을 열고 A 전용 시연 보안 그룹을 선택한다. **인바운드 규칙 편집 → 규칙 추가**에서 사용자 지정 TCP, 포트 `6379`, 소스 **사용자 지정 → B 전용 그룹 `launch-wizard-4`**를 선택하고 저장한다. 두 서버가 함께 사용하는 `ec2-rds-1`은 이 규칙의 대상이나 소스로 사용하지 않는다.

**2026-12-11 설정 결과.** A의 `stockflow-demo-app`에 TCP `6379` 인바운드 규칙을 저장했다. 소스는 B의 `launch-wizard-4`다.

## 07. 서버 A에 공유 Redis 비밀번호 준비

A의 SSM 셸에서 비밀번호를 생성해 root 전용 파일에 저장한다. 재실행 시 기존 값을 유지한다.

```bash
sudo install -d -m 0700 /etc/stockflow &&
  sudo sh -c 'umask 077; test -s /etc/stockflow/redis-password || openssl rand -hex 32 > /etc/stockflow/redis-password' &&
  echo 'Redis 비밀번호 준비 완료'
```

**2026-12-11 준비 결과.** A에 공유 Redis 비밀번호 파일을 생성했다.

## 08. 서버 A에 Redis 인증 파일 준비

A의 SSM 셸에서 07절 비밀번호의 SHA-256 해시로 Redis ACL 파일을 만든다. Redis 컨테이너에는 이 파일 하나만 읽기 전용으로 마운트한다.

```bash
sudo sh -eu <<'SH'
cd /etc/stockflow
password=$(cat redis-password)
[ "${#password}" -eq 64 ]
hash=$(printf '%s' "$password" | sha256sum)
tmp=$(mktemp .redis-acl.XXXXXX)
trap 'rm -f "$tmp"' EXIT
printf 'user default on #%s ~* &* +@all\n' "${hash%% *}" > "$tmp"
chmod 0444 "$tmp"
mv -f "$tmp" redis.acl
echo 'Redis ACL 준비 완료'
SH
```

**2026-12-11 준비 결과.** A에 Redis ACL 파일을 생성했다.

## 09. 서버 A의 백엔드와 배포 점검용 Redis 접속 설정 준비

A의 SSM 셸에서 실행한다. ACL 해시가 07절 비밀번호와 일치하면 백엔드와 Redis CLI용 환경 파일을 생성한다.

```bash
sudo sh -eu <<'SH'
cd /etc/stockflow
umask 077
password=$(cat redis-password)
hash=$(printf '%s' "$password" | sha256sum)
grep -Fqx "user default on #${hash%% *} ~* &* +@all" redis.acl
printf 'REDIS_URL=redis://:%s@redis:6379/0\n' "$password" > backend-redis.env
printf 'REDISCLI_AUTH=%s\n' "$password" > redis-cli.env
echo 'A Redis 접속 설정 준비 완료'
SH
```

인증 전환 시 A의 기본 `compose.yaml`에서 backend 서비스는 기존 `backend.env` 다음에 `/etc/stockflow/backend-redis.env`를 읽고, `environment`의 기존 `REDIS_URL` 항목은 제거한다. redis 서비스는 `/etc/stockflow/redis-cli.env`를 읽는다. 이 구성은 [배포 스크립트](../../deploy/demo/deploy-release.sh)의 기존 `redis-cli PING`과 후보 기동·교체·롤백에 공통 적용된다.

**2026-12-11 준비 결과.** A의 백엔드와 Redis CLI용 환경 파일을 생성했다.

## 10. A의 Redis 인증과 사설 포트 적용

A의 SSM 셸에서 아래 블록을 실행한다. 기존 볼륨과 실행 중인 백엔드 이미지를 유지하며 두 컨테이너를 재생성하므로 시연 트래픽이 없는 시간에 적용한다. 원본 Compose 파일은 같은 디렉터리의 `compose.before-redis.*`에 보관한다.

```bash
sudo bash <<'SH'
set -euo pipefail
cd /home/ubuntu/stockflow-demo
exec 9>/var/lock/stockflow-demo-deploy.lock
flock -n 9 || { echo '배포 진행 중. 배포 종료 후 다시 실행하세요.'; exit 1; }

for file in redis.acl backend-redis.env redis-cli.env; do
  test -s "/etc/stockflow/$file"
done
backend_id=$(docker compose ps -q backend)
DEMO_IMAGE=$(docker inspect --format '{{.Config.Image}}' "$backend_id")
export DEMO_IMAGE
private_ip=$(ip -4 route get 169.254.169.254 | awk '{for(i=1;i<NF;i++) if($i=="src") print $(i+1)}')
candidate=$(mktemp ./compose.redis.XXXXXX)
trap 'rm -f "$candidate"' EXIT
python3 - "$private_ip" "$candidate" <<'PY'
import ipaddress
import pathlib
import sys

address = ipaddress.IPv4Address(sys.argv[1])
if not address.is_private or address.is_loopback or address.is_link_local:
    sys.exit("A 사설 IPv4 확인 필요")
config = pathlib.Path("compose.yaml").read_text()
changes = {
    '    command: ["redis-server", "--appendonly", "yes"]':
        '    command: ["redis-server", "--appendonly", "yes", "--aclfile", "/run/redis.acl"]\n'
        '    env_file: /etc/stockflow/redis-cli.env\n'
        f'    ports:\n      - "{address}:6379:6379"',
    '      - redis-data:/data':
        '      - redis-data:/data\n      - /etc/stockflow/redis.acl:/run/redis.acl:ro',
    '    networks:\n      - redis-private':
        '    networks:\n      - redis-private\n      - default',
    '      - path: ./backend.env\n        format: raw':
        '      - path: ./backend.env\n        format: raw\n'
        '      - path: /etc/stockflow/backend-redis.env\n        format: raw',
    '      REDIS_URL: redis://redis:6379\n': '',
}
for old, new in changes.items():
    if config.count(old) != 1:
        sys.exit("현재 Compose 구성이 예상과 다릅니다. 적용 전에 중단합니다.")
    config = config.replace(old, new)
pathlib.Path(sys.argv[2]).write_text(config)
PY
docker compose -f "$candidate" config --quiet
backup=$(mktemp ./compose.before-redis.XXXXXX)
cp -p compose.yaml "$backup"
chmod --reference=compose.yaml "$candidate"
chown --reference=compose.yaml "$candidate"

ready() {
  for attempt in {1..40}; do
    if [[ $(curl -s -o /dev/null -w '%{http_code}' --max-time 2 http://127.0.0.1:8080/api/auth/me) == 401 ]]; then
      return 0
    fi
    sleep 2
  done
  return 1
}
apply_services() {
  docker compose up -d --pull never redis backend || return 1
  for attempt in {1..30}; do
    if [[ $(docker compose exec -T redis redis-cli PING) == PONG ]]; then
      ready
      return $?
    fi
    sleep 2
  done
  return 1
}

mv -f "$candidate" compose.yaml
if apply_services && [[ $(docker compose exec -T redis env -u REDISCLI_AUTH redis-cli PING) == *NOAUTH* ]]; then
  echo 'A Redis 인증 적용 완료'
else
  cp -p "$backup" compose.yaml
  if apply_services; then echo '이전 설정 복구 완료'; else echo '복구 확인 필요'; fi
  exit 1
fi
SH
```

**2026-12-11 적용 결과.** A에서 인증된 Redis PING은 `PONG`, 미인증 PING은 `NOAUTH`, 비로그인 백엔드 요청은 HTTP 401을 반환해 적용을 완료했다.

## 11. B에서 A의 Redis 사설 포트 연결 확인

EC2 콘솔에서 A의 프라이빗 IPv4 주소를 복사한다. B의 SSM 셸에서 아래 명령을 실행하고 프롬프트에 해당 주소를 입력한다.

```bash
python3 -c 'import socket
host = input("A 프라이빗 IPv4: ").strip()
with socket.create_connection((host, 6379), timeout=5) as conn:
    conn.sendall(b"PING\r\n")
    print(conn.makefile("rb").readline(256).decode().strip())'
```

`-NOAUTH Authentication required.`가 나오면 B에서 A의 Redis까지 도달한 것이다. B 백엔드의 인증 접속은 공유 비밀번호를 설정한 뒤 확인한다.

**2026-12-11 첫 시도.** B에서 TCP 연결이 거부됐다(`Errno 111`). A의 SSM 세션에서 다음 명령으로 실행 중인 Redis의 게시 포트를 조회했다.

```bash
sudo docker ps --filter label=com.docker.compose.service=redis --format 'table {{.Names}}\t{{.Ports}}'
```

A의 `stockflow-demo-redis-1`에서 호스트 IPv4의 TCP 6379가 컨테이너의 TCP 6379로 매핑된 것을 확인했다. 같은 A 세션에서 Docker가 게시한 주소로 PING을 보내 호스트 측 응답을 확인한다.

```bash
endpoint=$(sudo docker port stockflow-demo-redis-1 6379/tcp) &&
python3 -c 'import socket, sys
host, port = sys.argv[1].rsplit(":", 1)
with socket.create_connection((host, int(port)), timeout=5) as conn:
    conn.sendall(b"PING\r\n")
    print(conn.makefile("rb").readline(256).decode().strip())' "$endpoint"
```

**2026-12-11 연결 결과.** A 호스트와 B 양쪽에서 A의 게시 주소로 보낸 PING에 Redis가 `-NOAUTH Authentication required.`로 응답했다. B에서 A의 Redis까지 사설 TCP 연결을 확인했다. B 백엔드의 인증 접속은 기동 시 확인한다.

## 12. B에서 배포 파일 수신용 인증서 준비

A의 백엔드 환경 파일과 RDS 신뢰 저장소, 공유 Redis 접속 정보를 B로 전달할 때 사용할 일회성 수신 인증서를 만든다. B의 SSM 셸에서 실행한다. 개인 키는 B의 root 전용 디렉터리에 두고 공개 인증서만 A로 복사한다.

```bash
sudo sh -eu <<'SH'
umask 077
dir=/etc/stockflow/transfer
install -d -m 0700 "$dir"
cd "$dir"
if [ ! -s receiver.key ]; then
    openssl genrsa -out receiver.key 3072
fi
openssl req -new -x509 -key receiver.key -days 2 \
    -subj '/CN=stockflow-server-2 transfer' -out receiver.crt
cat receiver.crt
SH
```

**2026-12-11 준비 결과.** B에서 수신용 인증서 생성을 완료했다.

## 13. A에서 B용 배포 파일 암호화

A의 SSM 셸에서 아래 자리표시자를 B가 출력한 공개 인증서로 교체해 실행한다. 첫 줄과 끝 줄도 포함한다.

```bash
sudo install -d -m 0700 /etc/stockflow/transfer &&
sudo openssl x509 -out /etc/stockflow/transfer/receiver.crt <<'CERT'
<B에서 복사한 공개 인증서 전체>
CERT
```

A의 백엔드 환경 파일과 RDS 신뢰 저장소를 그대로 사용하고, B용 Redis URL에는 11절에서 연결한 A의 게시 주소를 넣는다. 다음 명령은 B의 공개 인증서로 암호화한 묶음을 A에 저장한다.

```bash
sudo bash <<'SH'
set -euo pipefail
umask 077
dir=/etc/stockflow/transfer
cd /home/ubuntu/stockflow-demo
work=$(mktemp -d /run/stockflow-transfer.XXXXXX)
out=$(mktemp "$dir/bundle.XXXXXX")
trap 'rm -f "$work/backend-redis.env" "$out"; rmdir "$work"' EXIT
endpoint=$(docker port stockflow-demo-redis-1 6379/tcp)
host=${endpoint%:6379}
[[ "$host" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]]
password=$(cat /etc/stockflow/redis-password)
[[ "$password" =~ ^[0-9a-f]{64}$ ]]
printf 'REDIS_URL=redis://:%s@%s:6379/0\n' "$password" "$host" > "$work/backend-redis.env"
tar -czf - backend.env tls/rds.p12 -C "$work" backend-redis.env |
  openssl cms -encrypt -binary -aes-256-gcm -outform DER \
    -out "$out" -recip "$dir/receiver.crt" -keyopt rsa_padding_mode:oaep
mv -f "$out" "$dir/backend-b.cms"
echo 'B용 배포 파일 암호화 완료'
SH
```

**2026-12-11 준비 결과.** A에서 B용 배포 파일 암호화를 완료했다.

## 14. B로 암호문 전송 및 복원

대용량 붙여넣기로 멈춘 B 세션은 닫고 새로 연결한다. 시드니 리전의 **AWS CloudShell**에서 아래 블록을 실행한다. 콘솔 계정의 EC2 조회 및 두 서버에 대한 SSM Run Command 실행·결과 조회 권한을 사용한다. 각 명령은 암호문을 12 KiB씩 전달한다. B에서 전체 SHA-256이 일치하면 기존의 부분 파일을 교체한다.

```bash
python3 - <<'PY'
import base64
import re
import time
import uuid

import boto3

region = "ap-southeast-2"
ec2 = boto3.client("ec2", region_name=region)
ssm = boto3.client("ssm", region_name=region)

def instance(name):
    rows = ec2.describe_instances(Filters=[
        {"Name": "tag:Name", "Values": [name]},
        {"Name": "instance-state-name", "Values": ["running"]},
    ])["Reservations"]
    ids = [item["InstanceId"] for row in rows for item in row["Instances"]]
    if len(ids) != 1:
        raise RuntimeError(f"{name}: 실행 중인 인스턴스 {len(ids)}개")
    return ids[0]

def run(target, command):
    cid = ssm.send_command(InstanceIds=[target], DocumentName="AWS-RunShellScript",
                           Parameters={"commands": [command]})["Command"]["CommandId"]
    for _ in range(90):
        time.sleep(1)
        try:
            result = ssm.get_command_invocation(CommandId=cid, InstanceId=target)
        except ssm.exceptions.InvocationDoesNotExist:
            continue
        status = result["Status"]
        if status == "Success":
            return result["StandardOutputContent"].strip()
        if status not in ("Pending", "InProgress", "Delayed"):
            raise RuntimeError(f"{status}: {result['StandardErrorContent'][:300]}")
    raise TimeoutError(cid)

a, b = instance("stockflow-server-1"), instance("stockflow-server-2")
path = "/etc/stockflow/transfer/backend-b.cms"
tmp = f"{path}.{uuid.uuid4().hex}.part"
digest, size = run(a, f"sha256sum {path} | cut -d' ' -f1; stat -c %s {path}").split()
assert re.fullmatch("[0-9a-f]{64}", digest)
size = int(size)
assert size > 0
run(b, f"umask 077; mkdir -p /etc/stockflow/transfer && touch {tmp}")
try:
    chunk = 12288
    for i in range((size + chunk - 1) // chunk):
        data = run(a, f"dd if={path} bs={chunk} skip={i} count=1 status=none | base64 -w0")
        raw = base64.b64decode(data, validate=True)
        if len(raw) != min(chunk, size - i * chunk):
            raise ValueError("전송 조각 길이 불일치")
        run(b, f"printf '%s' '{data}' | base64 -d | dd of={tmp} bs={chunk} seek={i} conv=notrunc status=none")
    run(b, f"echo '{digest}  {tmp}' | sha256sum -c --status && mv -f {tmp} {path}")
except Exception:
    run(b, f"rm -f {tmp}")
    raise
print("B 암호문 수신 완료")
PY
```

같은 CloudShell에서 전송 때와 같은 리전과 이름으로 B를 찾아 SSM 세션을 연다.

```bash
target=$(aws ec2 describe-instances --region ap-southeast-2 \
  --filters Name=tag:Name,Values=stockflow-server-2 Name=instance-state-name,Values=running \
  --query 'Reservations[].Instances[].InstanceId' --output text) &&
aws ssm start-session --region ap-southeast-2 --target "$target"
```

열린 B 세션에서 아래 명령으로 환경 파일 두 개와 RDS 신뢰 저장소를 복원한다. 암호문 검증과 압축 해제가 성공한 뒤에만 `/etc/stockflow/backend-b`에 배치한다.

```bash
sudo bash <<'SH'
set -euo pipefail
umask 077
cd /etc/stockflow
for file in backend-b.cms receiver.crt receiver.key; do
    test -s "transfer/$file" || { echo "B에서 찾지 못한 파일: $file"; exit 1; }
done
test ! -e backend-b || { echo 'backend-b 디렉터리가 이미 있습니다'; exit 1; }
work=$(mktemp -d ./backend-b.XXXXXX)
trap 'rm -rf -- "$work"' EXIT
openssl cms -decrypt -binary -inform DER -in transfer/backend-b.cms \
  -recip transfer/receiver.crt -inkey transfer/receiver.key -out "$work/bundle.tgz"
tar -xzf "$work/bundle.tgz" -C "$work" --no-same-owner -- backend.env tls/rds.p12 backend-redis.env
rm "$work/bundle.tgz"
chmod 0600 "$work/backend.env" "$work/backend-redis.env"
mv -T "$work" backend-b
echo 'B 배포 파일 복원 완료'
SH
```

**2026-12-11 복원 결과.** B에서 백엔드 환경 파일, 공유 Redis 접속 설정, RDS 신뢰 저장소의 복원을 완료했다.

## 15. B 백엔드 기동

두 백엔드는 `demo` 프로파일에서 같은 RDS MySQL, Redis, JWT 서명·검증 키 집합을 사용한다. RDS와 Redis는 VPC 내부에서만 접근하도록 유지한다.

14절을 마친 B의 SSM 셸에서 실행한다. 05절의 이미지와 복원된 환경 파일을 사용하고, 신뢰 저장소는 컨테이너의 실행 그룹(GID 10001)에 읽기 권한을 준다. HTTP 포트는 B의 루프백에만 바인딩한다.

```bash
sudo bash <<'SH'
set -euo pipefail
umask 077
cd /etc/stockflow/backend-b
region=ap-southeast-2
account=$(aws sts get-caller-identity --region "$region" --query Account --output text)
digest=sha256:8a60eb243227c12dccf7a120112cb33daa69d00699a99c9fc0e8b80971e38808
image="$account.dkr.ecr.$region.amazonaws.com/stockflow-demo@$digest"
docker image inspect "$image" >/dev/null
chgrp 10001 tls/rds.p12
chmod 0640 tls/rds.p12
cat > compose.yaml <<YAML
services:
  backend:
    image: "$image"
    env_file:
      - {path: ./backend.env, format: raw}
      - {path: ./backend-redis.env, format: raw}
    environment:
      SPRING_PROFILES_ACTIVE: demo
    volumes:
      - ./tls/rds.p12:/tls/rds.p12:ro
    ports:
      - "127.0.0.1:8080:8080"
    restart: unless-stopped
YAML
docker compose up -d --pull never backend
for attempt in {1..45}; do
  if [[ $(curl -s -o /dev/null -w '%{http_code}' --max-time 2 http://127.0.0.1:8080/api/auth/me) == 401 ]]; then
    echo 'B 백엔드 기동 완료 (HTTP 401)'
    exit 0
  fi
  sleep 2
done
docker compose ps -a backend
echo 'B 백엔드 응답 대기 시간 초과'
exit 1
SH
```

HTTP 401은 B 백엔드의 기동 확인 기준이다. 공유 Redis를 통한 인증 상태와 권한 회수 반영은 교차 인증 단계에서 확인한다.

**2026-12-11 기동 결과.** B의 백엔드 컨테이너가 시작됐고 비로그인 `GET /api/auth/me`에 HTTP 401을 반환했다.

## 16. A에서 발급한 점주 토큰으로 B의 내 계정 조회

B의 SSM 셸에서 실행한다. 표시된 로그인 대상이 A의 시연 HTTPS 주소인지 확인한 뒤 점주 이메일과 비밀번호를 입력한다. 토큰은 프로세스 메모리에서만 전달한다.

```bash
sudo python3 -c 'import getpass
import http.client
import json
from pathlib import Path
from urllib.parse import urlsplit

env = Path("/etc/stockflow/backend-b/backend.env").read_text().splitlines()
origin = next(line.split("=", 1)[1] for line in env if line.startswith("APP_ORIGIN="))
url = urlsplit(origin)
if url.scheme != "https" or not url.hostname:
    raise SystemExit("A의 HTTPS 시연 주소를 확인하세요.")
print("로그인 대상:", origin)
email = input("점주 이메일: ").strip()
password = getpass.getpass("점주 비밀번호: ")
a = http.client.HTTPSConnection(url.hostname, url.port, timeout=10)
a.request("POST", "/api/auth/owners/login",
          json.dumps({"email": email, "password": password}),
          {"Content-Type": "application/json", "Origin": origin})
response = a.getresponse()
print("A 로그인 HTTP", response.status)
if response.status != 200:
    raise SystemExit(1)
token = json.load(response)["data"]["accessToken"]
a.close()
b = http.client.HTTPConnection("127.0.0.1", 8080, timeout=10)
b.request("GET", "/api/auth/me", headers={"Authorization": "Bearer " + token})
response = b.getresponse()
print("B 내 계정 조회 HTTP", response.status)
b.close()'
```

**2026-12-11 교차 인증 결과.** A의 점주 로그인이 HTTP 200을 반환했다. 이때 발급된 토큰으로 B의 `GET /api/auth/me`를 호출해 HTTP 200을 확인했다.

## 17. A·B 동일 버전 배포

### 17-1. B 인스턴스 등록

시드니 EC2 콘솔에서 `stockflow-server-2`의 인스턴스 ID를 복사한다. [GitHub Actions 시크릿](https://github.com/heebaek200/stockflow/settings/secrets/actions)에서 **New repository secret**을 선택하고 이름에 `DEMO_EC2_B_INSTANCE_ID`, 값에 복사한 ID를 입력해 저장한다. 기존 `DEMO_EC2_INSTANCE_ID`는 A용이다.

**2026-12-14 등록 결과.** B의 인스턴스 ID를 저장소 시크릿으로 등록했다.

### 17-2. 배포 역할에 B의 SSM 실행 권한 추가

시연 계정의 **시드니 리전 → CloudShell**에서 실행한다. [#84에서 설정한 배포 역할](issue-84-aws-demo-cicd.md#08-배포-iam-역할에-시연-ec2용-ssm-권한-추가)의 기존 `ssm:SendCommand` 대상에 A가 있는지 확인하고 B가 빠져 있을 때만 B의 인스턴스 ARN을 추가한다.

```bash
python3 - <<'PY'
import json
import boto3

region = "ap-southeast-2"
ec2 = boto3.client("ec2", region_name=region)
iam = boto3.client("iam")
target = {"RoleName": "stockflow-demo-github-deploy", "PolicyName": "StockFlowDemoSsm"}

def instance_arn(name):
    rows = ec2.describe_instances(Filters=[
        {"Name": "tag:Name", "Values": [name]},
        {"Name": "instance-state-name", "Values": ["running"]},
    ])["Reservations"]
    arns = [f"arn:aws:ec2:{region}:{row['OwnerId']}:instance/{vm['InstanceId']}"
            for row in rows for vm in row["Instances"]]
    if len(arns) != 1:
        raise SystemExit(f"{name} 실행 대수 확인 필요: {len(arns)}")
    return arns[0]

a = instance_arn("stockflow-server-1")
b = instance_arn("stockflow-server-2")
policy = iam.get_role_policy(**target)["PolicyDocument"]
rules = [s for s in policy["Statement"] if s.get("Sid") == "RunCommandOnDemoEc2"]
if len(rules) != 1 or rules[0]["Effect"] != "Allow" or rules[0]["Action"] not in (
    "ssm:SendCommand", ["ssm:SendCommand"]
):
    raise SystemExit("RunCommandOnDemoEc2 정책 확인 필요")
resources = rules[0]["Resource"]
if not isinstance(resources, list) or a not in resources or a == b:
    raise SystemExit("배포 대상 확인 필요")
if b not in resources:
    resources.append(b)
    iam.put_role_policy(**target, PolicyDocument=json.dumps(policy))
print("A·B SSM 배포 대상 등록 완료")
PY
```

**2026-12-14 설정 결과.** CloudShell에서 A와 B의 SSM 배포 대상 등록을 완료했다. GitHub Actions 배포 역할의 실제 명령 실행은 첫 배포의 `Verify AWS deploy access`에서 확인한다.

### 17-3. 배포 실행

**Actions → Demo deployment → Run workflow**에서 `main`을 선택하고 Foundation CI를 통과한 커밋의 전체 SHA와 `deploy`를 지정한다. 스키마 변경이 있으면 [배포 DB 스키마 운영](db-schema-operations.md)을 먼저 따른다.

워크플로는 SSM으로 A와 B의 실행 이미지 다이제스트를 비교한다. 한쪽이라도 조회할 수 없거나 값이 다르면 전환 전에 중단한다. 실패한 배포 작업만 재실행해도 다시 비교한다.

두 서버가 같은 버전이면 한 번 발행한 백엔드 다이제스트를 B와 A에 순서대로 적용한다. 각 서버에서 후보 컨테이너가 임시 루프백 포트로 기동해 미인증 `GET /api/auth/me`에 HTTP 401을 반환하면 기존 백엔드를 교체하고 실행 이미지와 응답을 확인한다. 프런트엔드 배포와 HTTPS 검사는 A에서 진행한다.

Actions 요약에서 `B apply: applied`, A 전환 성공과 공개 HTTPS 검사 성공을 확인한다. B의 후보가 실패하면 기존 컨테이너를 유지한다. B 교체 중 실패하면 B 자체 복구를 시도한다. A의 SSM 명령 거절·미전달이 확인되거나 A가 교체 전 실패 또는 롤백 완료를 보고하면 B도 이전 이미지로 복구한다.

SSM 제출·실행 결과가 불명확하면 B를 자동으로 되돌리지 않는다. 전환 후 외부 HTTPS 점검만 실패하면 양쪽 모두 새 릴리스를 유지한다. B의 `/etc/stockflow/backend-b/.release-<실행 ID>-<시도 번호>/`에는 `deploy.log`와 이전·배포 대상 이미지 참조(`previous`, `target`)가 있다. [장애 확인 및 A·B 수동 복구](issue-84-aws-demo-cicd.md#manual-recovery)

## 18. 두 서버 배포·복구 검증

### 18-1. 첫 배포 전 복구 기준 확인

2026-12-14 [#164](https://github.com/heebaek200/stockflow/pull/164)를 `main`에 병합했다. 배포 후보 `56b71f3dd44c7c1ea403dd4542a9b458c819583c`의 [Foundation CI](https://github.com/heebaek200/stockflow/actions/runs/49217248611)에서 백엔드와 프런트엔드가 모두 통과했다.

**2026-12-14 실행 이미지 조회 결과.** A는 단독 배포 #6, B는 최초 기동 때 사용한 배포 #5와 일치했다. 두 서버의 복구 기준이 달라 첫 공동 배포를 보류했다.

| 실행 서버와 배포 기록 | 커밋 | 백엔드 다이제스트 |
|---|---|---|
| B 최초 기동 · [15절](#15-b-백엔드-기동) 및 [배포 #5](https://github.com/heebaek200/stockflow/actions/runs/48516672830) | `a15f317` | `sha256:8a60eb243227c12dccf7a120112cb33daa69d00699a99c9fc0e8b80971e38808` |
| A 단독 배포 · [배포 #6](https://github.com/heebaek200/stockflow/actions/runs/48755570005) | `00efb87` | `sha256:6505e56b66ecc24ea53aa3419b7b6d53271d7db22f455884717f73ca93ea290c` |

A와 B의 SSM 셸에서 각각 실행한다. 두 다이제스트가 다르거나 한쪽이 조회되지 않으면 배포를 보류한다.

```bash
sudo docker ps -q --filter label=com.docker.compose.service=backend |
  xargs -r sudo docker inspect --format '{{.Name}} {{.Config.Image}}' |
  awk -F'[ @]' '{print $1, ($NF ~ /^sha256:/ ? $NF : "digest unavailable")}'
```

### 18-2. B를 A의 배포 #6 이미지로 맞추기

다른 배포가 진행 중이지 않을 때 **B의 SSM 셸**에서 한 번 실행한다. [#164의 B 전용 배포 스크립트](https://github.com/heebaek200/stockflow/blob/56b71f3dd44c7c1ea403dd4542a9b458c819583c/deploy/demo/deploy-b-backend.sh)를 사용한다. 수동 실행 기록은 `.release-0-<실행 시각>/`에 남긴다. A와 공유 Redis, RDS 설정은 변경하지 않는다.

```bash
sudo bash <<'SH'
set -euo pipefail
cd /etc/stockflow/backend-b
target=sha256:6505e56b66ecc24ea53aa3419b7b6d53271d7db22f455884717f73ca93ea290c
image=$(docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q backend)")
case "${image##*@}" in
  "$target") echo 'B는 이미 배포 #6입니다.'; exit 0 ;;
  sha256:8a60eb243227c12dccf7a120112cb33daa69d00699a99c9fc0e8b80971e38808) ;;
  *) echo 'B의 실행 이미지가 예상과 달라 중단합니다.'; exit 1 ;;
esac
script=$(mktemp)
trap 'rm -f -- "$script"' EXIT
curl -fsS --max-time 30 -o "$script" \
  https://raw.githubusercontent.com/heebaek200/stockflow/56b71f3dd44c7c1ea403dd4542a9b458c819583c/deploy/demo/deploy-b-backend.sh
echo "ef7c89b300e430c78d144b5add47228fcf22c153e8c827b089a9ba944809c961  $script" | sha256sum -c -
release="0-$(date +%s)"
echo "B log: .release-$release/deploy.log"
bash "$script" apply "$target" "$release"
SH
```

**2026-12-14 적용 결과.** B에서 스크립트 SHA-256 검사가 통과했고 `B_DEPLOY_RESULT=applied`를 확인했다. 교체된 백엔드의 실행 이미지가 배포 #6과 일치했고 미인증 `GET /api/auth/me`가 HTTP 401을 반환했다. A·B의 공통 복구 기준은 18-1절의 배포 #6이다. B의 실행 로그는 `/etc/stockflow/backend-b/.release-0-1797225740/deploy.log`에 있다.

### 18-3. 두 서버의 자동 롤백 시험

시연 이용자가 없는 시간에 [Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)에서 **Run workflow**를 실행한다. 시험에는 배포 #6과 백엔드 코드가 다르고 DB 스키마가 같은 [배포 #5의 CI 통과 커밋](https://github.com/heebaek200/stockflow/actions/runs/48496825620)을 사용한다.

| 입력 | 값 |
|---|---|
| 브랜치 | `main` |
| `commit` | `a15f317405eb056791392a94210f4d828fc36823` |
| `mode` | `test-rollback` |

**2026-12-14 [Demo deployment #8](https://github.com/heebaek200/stockflow/actions/runs/49222492532) 결과.** A 전환 후 `controlled-rollback-test`에서 의도한 실패가 발생했다. Actions 실행은 `failure`로 종료됐고 [자동 복구 판정 기준](issue-84-aws-demo-cicd.md#manual-recovery)을 충족했다.

| 단계 | 확인 결과 |
|---|---|
| [복구 기준 확인](https://github.com/heebaek200/stockflow/actions/runs/49222492532/job/151427151253) | A·B 모두 18-1절의 배포 #6 다이제스트와 일치 |
| [시험 이미지 발행](https://github.com/heebaek200/stockflow/actions/runs/49222492532/job/151427415720) | 배포 #5 커밋을 다시 빌드한 백엔드 이미지 `sha256:1938dc45dbec8768a26ab59e6908f731082b088b9ad78643db158337c5a28a8f` |
| [전환 및 복구](https://github.com/heebaek200/stockflow/actions/runs/49222492532/job/151427730874) | `B apply: applied` → A의 의도적 실패 → `Rollback verified on EC2` → `B restore: restored`. 두 서버 모두 배포 #6으로 복구 |
| 복구 후 공개 HTTPS | 첫 시도에 `/login 200`, 미인증 `/api/auth/me 401`, JS·CSS `200` 통과 |

### 18-4. 두 서버 정상 배포

[Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)에서 **Run workflow**로 새 실행을 시작한다. [#164 병합 커밋](https://github.com/heebaek200/stockflow/commit/56b71f3dd44c7c1ea403dd4542a9b458c819583c)은 배포 #6과 DB 스키마가 같다.

| 입력 | 값 |
|---|---|
| 브랜치 | `main` |
| `commit` | `56b71f3dd44c7c1ea403dd4542a9b458c819583c` |
| `mode` | `deploy` |

**2026-12-14 [Demo deployment #9](https://github.com/heebaek200/stockflow/actions/runs/49223283935) 결과.** 다섯 작업이 모두 성공했다. 한 번의 실행으로 B와 A에 같은 백엔드 이미지를 순서대로 적용하고 A의 프런트엔드를 교체했다.

| 단계 | 확인 결과 |
|---|---|
| [배포 전 버전 확인](https://github.com/heebaek200/stockflow/actions/runs/49223283935/job/151429664531) | A·B 모두 배포 #6의 다이제스트와 일치해 18-3절의 복구 결과를 재확인 |
| [ECR 이미지 발행](https://github.com/heebaek200/stockflow/actions/runs/49223283935/job/151429894160) | 백엔드 `sha256:e91405d6da35dace35cd8a149937adda65d825cb9ab09292708cea81432e6f60` · 프런트엔드 `sha256:72615d3292c775040d3b7a1e35d40c99104202f8b1d579a6c7c5c2f39323aea6` |
| [서버 전환](https://github.com/heebaek200/stockflow/actions/runs/49223283935/job/151430167146) | `B apply: applied` → A의 SSM 명령 성공(응답 코드 `0`) 및 내부 HTTPS 통과. 두 서버의 백엔드 이미지가 발행한 다이제스트와 일치 |
| 공개 HTTPS | 첫 시도에 `/login 200`, 미인증 `/api/auth/me 401`, JS·CSS `200` 통과 |

## 19. 점원 대시보드 조회 권한 회수 검증

### 19-1. 테스트 점원 계정 생성

1. 유효한 이용권이 있는 점주로 시연 서버에 로그인한 뒤 **점원 관리**(`/staff`) → **점원 계정 만들기**로 이동한다.
2. **소속 점포**에서 시연용 점포를 선택하고 테스트 점원의 로그인 ID, 이름, 비밀번호를 입력한다.
3. **초기 권한**에서 **대시보드 조회**만 선택하고 **계정 만들기**를 누른다.
4. **점원 목록**에서 새 점원이 **활성 배정**으로 표시되면 점주 화면을 열어 둔다.

**2026-12-14 준비 결과.** 시연 점포에 테스트 점원 계정을 생성했다.

### 19-2. 같은 점원 JWT로 A·B 조회 비교

B의 SSM 셸에서 아래 명령을 실행한다. 표시된 호스트가 A의 시연 주소인지 확인하고 19-1절의 점원 로그인 ID와 비밀번호를 입력한다. A에서 한 번 발급받은 JWT로 두 서버의 [같은 점포 대시보드](../api-design.md#get-api-stores-storeid-dashboard)를 조회한다.

A·B 모두 HTTP 200을 반환해 명령이 대기하면 점주 화면에서 해당 점원의 **개별 권한 → 대시보드 조회**만 해제하고 **권한 저장**을 누른다. **배정 회수**는 누르지 않는다. 저장 성공 메시지가 뜨면 즉시 B 셸에서 Enter를 누른다.

```bash
sudo python3 -c 'import getpass, http.client as http, json, warnings
from contextlib import closing
from pathlib import Path
from urllib.parse import urlsplit

warnings.simplefilter("error", getpass.GetPassWarning)
with Path("/etc/stockflow/backend-b/backend.env").open() as env:
    origin = next(x.split("=", 1)[1].strip() for x in env if x.startswith("APP_ORIGIN="))
u = urlsplit(origin)
if u.scheme != "https" or not u.hostname:
    raise SystemExit("A의 시연 주소를 확인하세요.")

def call(server, path, body=None):
    """A의 HTTPS 또는 B의 로컬 포트에 한 번만 요청한다."""
    c = (http.HTTPSConnection(u.hostname, u.port, timeout=10) if server == "A"
         else http.HTTPConnection("127.0.0.1", 8080, timeout=10))
    with closing(c):
        if body is None:
            c.request("GET", path, headers=auth)
        else:
            c.request("POST", path, json.dumps(body), {"Content-Type": "application/json", "Origin": origin})
        r = c.getresponse()
        try:
            doc = json.load(r)
        except ValueError:
            doc = {}
        return r.status, doc.get("code", "NON_JSON"), doc.get("data")

def data(path, body=None):
    """로그인이나 계정 조회가 실패하면 응답 본문을 노출하지 않고 중단한다."""
    status, code, value = call("A", path, body)
    if (status, code) != (200, "SUCCESS"):
        raise SystemExit(f"A {path} HTTP {status} {code}")
    return value

login = input(f"A ({u.hostname}) 점원 로그인 ID: ").strip()
token = data("/api/auth/staff/login", {
    "loginId": login, "password": getpass.getpass("점원 비밀번호: ")
})["accessToken"]
auth = {"Authorization": "Bearer " + token}
store = data("/api/auth/me")["staffContext"]["storeId"]
path = f"/api/stores/{store}/dashboard"

for phase, expected in [("회수 전", (200, "SUCCESS")), ("회수 후", (403, "ACCESS_DENIED"))]:
    if phase == "회수 후":
        input("점주 화면에서 대시보드 조회 해제 → 권한 저장 성공 후 Enter ")
    results = []
    for server in ("A", "B"):
        status, code, _ = call(server, path)
        print(phase, server, "HTTP", status, code)
        results.append((status, code))
    if results != [expected, expected]:
        raise SystemExit("예상 응답과 달라 검증을 중단합니다.")

me = data("/api/auth/me")
ctx = me["staffContext"]
if not me["entitlementActive"] or ctx["storeId"] != store or ctx["canViewDashboard"] is not False:
    raise SystemExit("이용권과 점원 배정, 조회 권한을 확인하세요.")
print("점원 권한 회수 검증 통과")'
```

**2026-12-14 검증 결과.** 18-4절의 배포 #9에서 A가 발급한 점원 JWT로 두 서버에 같은 점포의 대시보드를 요청했다. 재로그인이나 토큰 갱신 없이 두 서버 모두 권한 회수 후 첫 요청부터 조회를 차단했다.

| 대시보드 조회 | 서버 A | 서버 B |
|---|---|---|
| 권한 회수 전 | HTTP 200 `SUCCESS` | HTTP 200 `SUCCESS` |
| 권한 저장 직후 첫 요청 | HTTP 403 `ACCESS_DENIED` | HTTP 403 `ACCESS_DENIED` |

회수 후 같은 JWT로 A의 `GET /api/auth/me`를 조회해 이용권과 기존 점포 배정이 유효하고 `canViewDashboard`가 `false`임을 확인했다.

## 20. 알림 중복 검증을 위한 실행 조건과 서버별 로그

배포 #9에는 알림 스케줄러가 없다. [#64](https://github.com/heebaek200/stockflow/issues/64)를 포함한 동일 버전을 A·B에 배포한 뒤 두 백엔드에서 `demo` 프로파일과 공유 RDS를 사용하고 양쪽 스케줄러를 모두 활성화한다. [알림 업무 규칙](../business-rules.md#알림)에 따라 같은 한국 날짜에 같은 점포·품목의 재알림 또는 같은 점주의 이용권 만료 알림을 두 서버가 같은 시각에 처리하도록 준비한다.

예정 시각 전에 각 서버의 SSM 셸에서 해당 명령을 실행한다.

| 서버 | 백엔드 로그 확인 명령 |
|---|---|
| A | `sudo docker compose --project-directory /home/ubuntu/stockflow-demo logs --timestamps --tail 0 --follow backend` |
| B | `sudo docker compose --project-directory /etc/stockflow/backend-b logs --timestamps --tail 0 --follow backend` |

서버별 실행 시각과 알림·발송 기록의 중복 여부는 [#80](https://github.com/heebaek200/stockflow/issues/80)의 [알림 검증 문서](../qa/notification.md#검증-항목)에 기록한다.

참고 · [AWS SSM 세션](https://docs.aws.amazon.com/systems-manager/latest/userguide/session-manager-working-with-sessions-start.html) · [AWS 보안 그룹 참조](https://docs.aws.amazon.com/vpc/latest/userguide/security-group-rules.html) · [Redis 보안](https://redis.io/docs/latest/manual/security/)
