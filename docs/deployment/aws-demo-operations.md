# AWS 시연 환경 운영 매뉴얼

<a id="적용-환경"></a>

## 적용 환경

| 항목 | 현재 대상 |
| --- | --- |
| 구성 및 최초 검증 | [#83 AWS 시연 환경 첫 배포](issue-83-aws-demo-first-deploy.md) |
| 수동 배포 및 장애 복구 | [#84 배포와 복구 검증](issue-84-aws-demo-cicd.md#deploy-and-recover) |
| DuckDNS HTTPS 설정 | [#89 도메인용 Nginx 예제 설치](issue-89-demo-email-social-login.md#18-duckdns-https-서버-연결-및-두-주소-확인) |
| AWS 리전 | 시드니 `ap-southeast-2` |
| EC2 | A `stockflow-server-1` (Nginx·백엔드·공유 Redis), B `stockflow-server-2` (백엔드) |
| DuckDNS `/api/` 경로 | A의 Nginx → 내부 ALB `stockflow-demo-internal-alb` → `stockflow-demo-api-tg` → A·B의 HTTP 8080 |
| RDS | `database-stockflow` |
| Compose 작업 디렉터리 | A `/home/ubuntu/stockflow-demo`, B `/etc/stockflow/backend-b` |
| 공개 시연 주소 | [DuckDNS HTTPS 주소](https://stockflow-demo.duckdns.org) |

공용 개발·시연·운영의 이메일 발송은 `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`에 STARTTLS
SMTP 접속 정보와 발신 주소를 설정합니다. [Spring Boot 메일 설정](https://docs.spring.io/spring-boot/reference/io/email.html)

DB 변경 시 [배포 DB 스키마 운영](db-schema-operations.md)을 따릅니다. 공통 수동 테스트 전에는 [시연 서버 준비와 최초 적재](issue-88-demo-seed.md)를 진행합니다.

<a id="시연-db-초기화"></a>

## 시연 DB 초기화

1. [공통 수동 테스트](../qa/README.md#환경과-증빙) 종료 후 [기존 SSH 키와 MySQL 계정·권한을 유지](https://github.com/heebaek200/stockflow/issues/200#issuecomment-8169266312)한다. 조원에게 Workbench와 SSH 터널을 닫고 완료 공지 전까지 시연 사이트와 DB에 접속하지 않도록 안내한다. QA 연결이 남아 있거나 작업 중 다시 접속하면 초기화를 중단한다.
2. 로그인·토큰 갱신·소셜 인증을 포함한 모든 외부 요청을 차단한다. 진행 중인 요청이 끝나면 A·B의 백엔드를 모두 중지하고 쓰기와 예약 작업이 종료됐는지 확인한다. A의 공유 Redis는 계속 가동한다.
3. 대상이 [시연 RDS](#적용-환경)의 `stockflow` DB인지, A·B의 Redis 접속 주소가 같은 시연 전용 인스턴스와 논리 DB를 가리키는지 확인한다. 대상이 불명확하거나 미확정 결제·환불이 있으면 중단한다. RDS 백업 완료와 복구 방법을 확인한 뒤 다음 단계로 진행한다.
4. [초기화 스크립트](#demo-reset-scripts)로 Redis 인증 상태를 정리한다. 폐기 대상이 0건일 때만 계정·점포·상권 자료를 포함한 업무 데이터를 비운다. 스키마·제약·적용 이력과 결제사 기준 코드(`payment_provider_code`)는 보존한다.
5. 수동 테스트 전과 동일한 `accounts.sql`과 `data.sql`로 [초기 데이터를 재적재](../qa/README.md#초기-데이터-적재)한다. DB 전체 점주·매장 수와 조원별 배정이 초기 구성과 일치하고 테스트 중 추가한 기록이 없는지 확인한다.
6. 외부 요청을 차단한 채 A·B에 같은 상권 품목 설정을 적용하고 두 백엔드를 기동한다. 양쪽에서 초기화 전 테스트 계정의 액세스 토큰 인증과 갱신 토큰 재발급이 각각 `401 UNAUTHENTICATED`로 거절되는지 확인한다. 점주·점원의 새 로그인, 권한, 매장 전환과 [추천 출처 세 가지](../database-design.md#초기-데이터-검증-기준)를 확인한 뒤 서비스를 재개한다.

### 시연 Redis 초기화 범위

| 대상 | 처리 |
|---|---|
| `stockflow:login:*` | 기존 점주·점원 로그인 세션 폐기 |
| `stockflow:verify:*:challenge`, `stockflow:verify:*:proof:*` | 진행 중인 이메일 확인 코드와 가입 확인 토큰 폐기 |
| `stockflow:social:*` | 진행 중인 소셜 로그인·가입 상태 폐기 |
| `stockflow:verify:*:cooldown` | 이메일 재발송 제한의 기존 만료 시각 유지 |
| 그 외 키와 다른 논리 DB | 보존 |

정리·적재·검증이 실패하면 외부 요청을 계속 차단한다. 백업 복구 시에도 이전 인증 상태를 복원하지 않는다. 백엔드 기동 전 폐기 대상 0건을 다시 확인하고 6단계 검증을 통과한 뒤에만 서비스를 재개한다.

<a id="demo-reset-scripts"></a>

### 초기화 스크립트

1~3단계 완료 후 시연 RDS 관리자 연결에서 `SELECT DATABASE(), @@GLOBAL.server_uuid;`로 `stockflow`와 서버 UUID를 확인한다. A·B의 Redis가 모두 A의 DB 0인지 확인한다. A의 QA SSH 터널과 아래 MySQL 연결이 모두 0건이어야 한다. `PROCESS` 권한이 있는 관리자 연결에서 Redis 정리 전과 DB 초기화 직전에 조회한다.

```sql
SELECT COUNT(*) AS qa_connections
  FROM information_schema.processlist
 WHERE user IN ('stockflow_qa_01', 'stockflow_qa_02', 'stockflow_qa_03', 'stockflow_qa_04', 'stockflow_qa_05');
```

**Redis** — A의 [reset-redis.lua](https://github.com/heebaek200/stockflow/blob/main/scripts/demo-data/reset-redis.lua) 디렉터리에서 `run_id`를 대조하고 `check`로 폐기 대상 건수를 확인한다. 같은 명령의 `check`를 `clear`로 바꿔 실행한 뒤 `check`를 반복한다. 두 결과가 모두 `0`이어야 한다.

```bash
redis_demo() {
    sudo docker compose --project-directory /home/ubuntu/stockflow-demo exec -T redis redis-cli -e --raw "$@"
}
redis_demo INFO server | grep '^run_id:'
redis_demo EVAL "$(cat reset-redis.lua)" 0 check '<확인한 run_id>' 0
```

**MySQL** — 시연 DB 전용 새 연결에서 아래 `NULL`을 확인 결과로 교체한다. 접속 중단 안내·쓰기 중지·백업 완료·복구 방법 확인은 각각 `1`, QA 연결과 Redis 잔여 건수는 각각 마지막 조회 결과를 사용한다. [reset.sql](https://github.com/heebaek200/stockflow/blob/main/scripts/demo-data/reset.sql) 전체를 실행하고 오류 없이 `reset_complete = 1`일 때만 같은 연결에서 5단계로 진행한다.

```sql
SET @sf200_environment = 'demo', @sf200_server_uuid = '<확인한 서버 UUID>'
  , @sf200_qa_notified = NULL, @sf200_qa_connections = NULL
  , @sf200_writes_stopped = NULL
  , @sf200_backup_ready = NULL, @sf200_restore_ready = NULL
  , @sf200_redis_remaining = NULL;
```

## 퇴근 직전 · 서비스 중지

1. 팀원의 시연·DB 작업과 **Actions → Demo deployment** 실행이 끝난 뒤 진행한다. 배포가 취소되거나 실패했다면 **Systems Manager → Run Command**에서 해당 원격 명령도 종료됐는지 확인한다.
2. **B의 Session Manager 셸**에서 백엔드를 먼저 중지한다.

   ```bash
   sudo docker compose --project-directory /etc/stockflow/backend-b stop backend
   ```

3. **A의 관리자 셸**에서 백엔드를 중지한 뒤 공유 Redis를 중지한다.

   ```bash
   sudo docker compose --project-directory /home/ubuntu/stockflow-demo stop backend &&
     sudo docker compose --project-directory /home/ubuntu/stockflow-demo stop redis
   ```

4. 두 서버의 중지 명령이 성공하면 **RDS → 데이터베이스 → `database-stockflow` → 작업 → 일시 중지**를 실행한다. **EC2 → 인스턴스**에서 `stockflow-server-1`과 `stockflow-server-2`를 선택하고 **인스턴스 상태 → 인스턴스 중지(Stop)**를 실행한다. RDS 한 대와 EC2 두 대가 모두 `중지됨(Stopped)`이면 완료다.

내부 ALB와 대상 그룹은 그대로 두고 A·B의 등록을 해제하지 않는다. 기존 컨테이너와 Redis 볼륨, A의 탄력적 IP와 DuckDNS A 레코드도 유지한다. 중지 중에는 시연 URL과 인증서 자동 갱신을 사용할 수 없다.

## 출근 직후 · 서비스 복구

1. 시드니 리전에서 RDS `database-stockflow`와 EC2 두 대를 시작한다. RDS가 `사용 가능(Available)`이고 EC2 상태 검사가 통과하면 A·B에 접속한다. B는 **EC2 → stockflow-server-2 → 연결 → Session Manager**를 사용한다.
2. **A**에서 공유 Redis를 먼저 시작한다. `PONG`이 나오면 다음 단계로 진행한다.

   ```bash
   sudo docker compose --project-directory /home/ubuntu/stockflow-demo start redis &&
     sudo docker compose --project-directory /home/ubuntu/stockflow-demo exec -T redis redis-cli PING
   ```

3. **A**에서 백엔드와 Nginx를 시작하고 인증서 갱신 상태를 확인한다.

   ```bash
   sudo docker compose --project-directory /home/ubuntu/stockflow-demo start backend &&
     sudo nginx -t &&
     sudo systemctl start nginx &&
     sudo /snap/bin/certbot renew --cert-name stockflow-demo-domain &&
     systemctl is-active snap.certbot.renew.timer
   ```

4. **B**에서 기존 백엔드 컨테이너를 시작한다.

   ```bash
   sudo docker compose --project-directory /etc/stockflow/backend-b start backend
   ```

5. **EC2 → 대상 그룹 → stockflow-demo-api-tg → 대상**에서 A·B 두 대 모두 포트 `8080`으로 `Healthy`가 될 때까지 기다린다. 상태 검사의 성공 코드는 미인증 `/api/auth/me`의 `401`이다. 대상이 누락됐거나 계속 비정상이면 배포를 보류하고 마지막 배포의 Actions 요약과 대상 상태 사유를 확인한다.
6. 로컬 PC에서 DuckDNS HTTPS 주소로 `/login`이 `200`, 미인증 `/api/auth/me`가 `401 application/json`을 반환하면 복구 완료다. 두 대상이 정상인데 API가 `502`·`503`이거나 HTML을 반환하면 A의 Nginx `/api/` 전달 주소와 내부 ALB의 HTTP 80 리스너가 연결된 대상 그룹을 확인한다. TLS 오류가 나면 Certbot 만료일과 HTTP `80`의 ACME 경로를 확인한다. 탄력적 IPv4로 HTTPS를 점검할 때는 `stockflow-demo-ip` 인증서 만료일도 확인한다.

`docker compose start`는 중지 직전 버전의 컨테이너를 재사용한다. A의 백엔드 컨테이너가 삭제됐다면 [#84 백엔드 재생성 절차](issue-84-aws-demo-cicd.md#recreate-backend)를 따른다. 새 배포 전에는 **Systems Manager → Fleet Manager**에서 대상 EC2의 Ping 상태가 `Online`인지 확인한다. [SSM 연결 진단](issue-84-aws-demo-cicd.md#ssm-setup)

Actions가 배포 실패 또는 서버 상태 미확인을 보고하면 Summary의 SSM Command ID로 Run Command를 확인한다. 공개 HTTPS 검사만 실패한 경우 EC2에 적용된 버전과 복구 디렉터리를 먼저 확인한다. [#84 수동 복구](issue-84-aws-demo-cicd.md#manual-recovery)

## 중지 중 비용과 제한

- EC2 두 대를 중지해도 내부 ALB의 [시간당 기본 요금](https://aws.amazon.com/elasticloadbalancing/pricing/)은 계속 발생한다.
- EC2·RDS 인스턴스 실행 시간 요금은 중지된다. EBS, RDS 스토리지·백업, ECR 이미지 보관, 탄력적 IPv4의 요금은 남을 수 있다. [EC2](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-instance-lifecycle.html) · [RDS](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_StopInstance.html) · [ECR](https://aws.amazon.com/ecr/pricing/) · [퍼블릭 IPv4](https://aws.amazon.com/vpc/pricing/)
- RDS는 연속 7일 중지 후 자동으로 다시 시작한다. [RDS 중지 제한](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_StopInstance.html)

## 크레딧과 비용 알림

1. **Billing and Cost Management** 콘솔에서 현재 플랜을 확인한다. 무료 플랜 계정은 콘솔 홈의 **Free Tier** 카드에서 남은 크레딧과 남은 기간을 확인한다. 유료 플랜 계정은 **Credits**에서 잔액과 만료일을 확인한다. [AWS Free Tier 사용량 확인](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/tracking-free-tier-usage.html)
2. **Bills** 또는 **Cost Explorer**에서 이번 달 사용량과 비용을 EC2, EBS, RDS, ECR, 퍼블릭 IPv4 항목으로 확인한다. 크레딧 차감 전 사용 비용과 차감 후 청구액을 구분하고, 공유 계정이면 계정 전체 비용과 시연 환경 비용을 구분한다.
3. 비용 알림이 필요하면 **Budgets → Create budget → Customize (advanced) → Cost budget**을 선택한다. 기간을 `Monthly`로 지정하고 팀이 승인한 비용 기준과 이메일 수신자를 입력한다. 크레딧 소모를 감시하는 예산은 비용 집계 설정에서 `Credits`를 제외해 차감 전 사용 비용을 추적한다. `Actual` 또는 `Forecasted` 기준을 설정한 뒤 수신자를 확인한다. [AWS 비용 예산 만들기](https://docs.aws.amazon.com/cost-management/latest/userguide/create-cost-budget.html)

비용 알림은 지출을 강제로 차단하지 않으며 데이터 반영과 알림이 지연될 수 있다. 현재 **추가 지출 상한은 미결정**이고, 실제 예산 및 알림 설정 여부는 검증 대기다. [AWS Budgets 동작](https://docs.aws.amazon.com/cost-management/latest/userguide/budgets-managing-costs.html)

<a id="release-retention"></a>

## 배포 산출물 보존 및 정리

| 대상 | 보존 기준 |
| --- | --- |
| ECR·EC2 Docker 이미지 | 현재 서비스 중인 버전과 직전 검증 버전의 이미지 다이제스트 및 복구에 필요한 이미지를 보존한다. |
| EC2 복구 디렉터리 | 현재 버전과 직전 검증 버전을 재생성하는 Compose override 및 복구에 필요한 프런트엔드 파일을 보존한다. |
| 장애 로그·증빙 | 미해결 장애의 실행 URL, 서버 로그와 복구 증빙을 원인 확인과 후속 검증이 끝날 때까지 보존한다. |

정리는 운영자가 수동으로 수행한다. Actions와 SSM 실행을 마친 뒤 실행 중인 컨테이너의 이미지, 마지막 정상 실행의 다이제스트, 복구 디렉터리의 이미지 참조를 대조한다. 참조되지 않는 이미지와 복구 디렉터리만 정리 대상으로 선정한다. [#84 배포와 복구 검증](issue-84-aws-demo-cicd.md#deploy-and-recover)

## 시연 종료 후 리소스 정리

시연 종료와 데이터 보존 기간을 팀에서 확정한 뒤 진행한다. 계정과 리전을 확인하고 #83·#84에서 만든 프로젝트 전용 리소스를 목록에 포함한다. 보존하기로 한 데이터·스냅샷·이미지는 복구에 필요한 경로와 만료일을 기록한다.

| 순서 | 대상 | 종료 확인 |
| --- | --- | --- |
| 1 | 배포 실행을 마무리하고 승인된 DB·Redis 데이터, 배포 증빙과 EC2 복구 파일을 보관한다. | 보관 대상, 담당자, 삭제 승인 확인 |
| 2 | 프로젝트 EC2를 종료한다. 남은 EBS 볼륨·스냅샷을 확인하고 보존 대상 이외는 제거한다. | EC2 종료, 미사용 프로젝트 EBS 볼륨·스냅샷 확인 |
| 3 | DuckDNS A 레코드에서 시연 탄력적 IPv4를 제거한 뒤 해당 IP를 연결 해제하고 릴리스한다. | DuckDNS가 이전 IP를 반환하지 않음. 프로젝트 탄력적 IP 할당 없음 |
| 4 | 시연 RDS를 삭제한다. 최종 스냅샷·자동 백업 보존 여부는 사전 결정에 따른다. 수동 스냅샷과 보존된 자동 백업은 별도로 확인한다. | RDS 삭제, 보존 대상 이외의 스냅샷과 백업 없음 |
| 5 | 프로젝트 ECR의 이미지와 저장소를 정리한다. | 보관 결정에 해당하지 않는 프로젝트 이미지와 저장소 없음 |
| 6 | 프로젝트 전용 IAM 역할·인스턴스 프로파일·보안 그룹과 [GitHub 시연 배포 시크릿](issue-84-aws-demo-cicd.md#09-github-actions-저장소-시크릿-등록)을 정리한다. | 배포 역할 `stockflow-demo-github-deploy`와 등록된 시연 배포 시크릿 제거 확인 |

공유 리소스, 기본 VPC 및 기본 보안 그룹은 삭제 대상에서 제외한다. GitHub OIDC 공급자를 신뢰하는 다른 IAM 역할이 있으면 공급자를 보존한다. 프로젝트 전용으로 추가한 유료 리소스와 Billing의 잔여 비용을 확인한다. [AWS OIDC 공급자 삭제 영향](https://docs.aws.amazon.com/IAM/latest/APIReference/API_DeleteOpenIDConnectProvider.html)

### 외부 연동 자격 증명

시연이나 포트폴리오에서 계속 쓸 자원을 먼저 정한다. 종료가 확정된 프로젝트 전용 Gmail 앱 비밀번호는 폐기하고 Google OAuth 클라이언트와 네이버 애플리케이션 및 자격 증명을 정리한다. 공유 계정과 다른 프로젝트가 사용하는 자격 증명은 보존한다. DuckDNS 이름을 유지해도 3번의 이전 A 레코드 제거는 수행한다. `backend.env`와 `backend.env.before-*`는 복구에 필요한 파일만 접근을 제한해 보존하고, 보존 대상에서 제외한 사본은 승인 후 삭제한다.

## 운영 검증 및 변경 이력

배포 이슈에서 리소스, 중지·복구 순서 또는 검증 기준이 바뀌면 해당 절을 갱신한다. 실제 실행 후 중지 상태와 복구 응답을 확인하고 이슈별 증빙을 기록한다.

| 관련 이슈 | 적용·검증 일시(KST) | 변경 및 검증 결과 | 증빙 |
| --- | --- | --- | --- |
| [#83](issue-83-aws-demo-first-deploy.md) | 대기 | 첫 중지·복구 검증 대기 | 중지 상태 및 복구 후 HTTPS 응답 캡처 |
| [#84](issue-84-aws-demo-cicd.md) | 2026-12-08 | V004 적용, 수동 트리거 배포와 이전 버전 복구, 공개 HTTPS 확인. EC2·RDS 중지 후 재개 검증 대기 | [의도적 복구 시험](https://github.com/heebaek200/stockflow/actions/runs/47968412661) · [정상 배포](https://github.com/heebaek200/stockflow/actions/runs/47969359205) |
| [#89](issue-89-demo-email-social-login.md) | 2026-12-09 | DuckDNS 시연 주소와 Certbot 갱신을 적용하고 CI/CD의 공개 HTTPS 검사 통과 확인 | [DuckDNS 적용 후 정상 배포](https://github.com/heebaek200/stockflow/actions/runs/48266774740) |
| [#85](issue-85-aws-two-app-servers.md) | 2026-12-14 | 출근 직후 서비스 복구 절차에 따라 RDS와 A·B 두 서버의 시연 환경을 복구했다. | 운영자 복구 완료 확인 |
| [#86](https://github.com/heebaek200/stockflow/issues/86) | 2026-12-15 | 내부 ALB 전환 후 A·B 모두 Healthy 확인. 중지 후 재기동 검증은 대기 중이다. | 대상 그룹 콘솔에서 정상 대상 2대 확인 |
| [#88](https://github.com/heebaek200/stockflow/issues/88) | 2026-12-16 | 인수인계 스키마와 A·B 상권 매핑 적용, 순차 배포와 HTTPS 검사 통과. 최초 적재 후 DB·로그인·권한 표시·추천 API 검증 완료 | [시연 DB 조회와 배포 기록](issue-88-demo-seed.md#demo-record) |
