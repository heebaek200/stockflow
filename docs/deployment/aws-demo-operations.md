# AWS 시연 환경 운영 매뉴얼

## 적용 환경

| 항목 | 현재 대상 |
| --- | --- |
| 구성 및 최초 검증 | [#83 AWS 시연 환경 첫 배포](issue-83-aws-demo-first-deploy.md) |
| AWS 리전 | 시드니 `ap-southeast-2` |
| EC2 | `stockflow-server-1` |
| RDS | `database-stockflow` |
| EC2 작업 디렉터리 | `~/stockflow-demo` |
| 공개 주소 | 기존 탄력적 IPv4의 HTTPS 주소 |

## 퇴근 직전 · 서비스 중지

1. 시연 환경을 사용하는 팀원이 없는지 확인한다. EC2에 SSH로 접속해 백엔드와 Redis를 순서대로 중지하고 두 서비스가 종료됐는지 확인한다.

   ```bash
   cd ~/stockflow-demo &&
     sudo docker compose stop backend &&
     sudo docker compose stop redis &&
     sudo docker compose ps -a
   ```

2. **RDS → 데이터베이스 → `database-stockflow` → 작업 → 일시 중지**를 실행한다.
3. **EC2 → 인스턴스 → `stockflow-server-1` → 인스턴스 상태 → 인스턴스 중지(Stop)**를 실행한다. RDS와 EC2가 모두 `중지됨(Stopped)`이면 완료다.

같은 주소와 데이터로 복구할 수 있도록 EC2 인스턴스, 탄력적 IP, Compose 볼륨을 유지한다. 중지 중에는 시연 URL과 인증서 자동 갱신을 사용할 수 없다.

## 출근 직후 · 서비스 복구

1. 같은 리전에서 RDS와 EC2를 시작한다. RDS가 `사용 가능(Available)`이고 EC2 상태 검사가 통과하면 기존 탄력적 IP로 SSH 접속한다.
2. Redis를 시작하고 `PONG`을 확인한다.

   ```bash
   cd ~/stockflow-demo &&
     sudo docker compose start redis &&
     sudo docker compose exec -T redis redis-cli PING
   ```

3. 백엔드와 Nginx를 시작한다. 백엔드 로그에 `Started StockflowApplication`이 표시되는지 확인하고 인증서 갱신 필요 여부를 점검한다.

   ```bash
   sudo docker compose start backend
   sudo docker compose logs --since 5m --tail 100 backend
   sudo systemctl start nginx
   sudo /snap/bin/certbot renew --cert-name stockflow-demo-ip
   ```

4. 로컬 PC에서 기존 HTTPS 주소의 `/login`이 `200`, 미인증 `/api/auth/me`가 `401`을 반환하면 완료다. TLS 오류가 나면 EC2에서 `sudo /snap/bin/certbot certificates`로 만료일을 확인하고 HTTP `80`의 ACME 경로와 Nginx 상태를 점검한다.

## 중지 중 비용과 제한

- EC2·RDS 인스턴스 실행 시간 요금은 중지된다. EBS, RDS 스토리지·백업, ECR 이미지 보관, 탄력적 IPv4의 요금은 남을 수 있다. [EC2](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-instance-lifecycle.html) · [RDS](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_StopInstance.html) · [ECR](https://aws.amazon.com/ecr/pricing/) · [퍼블릭 IPv4](https://aws.amazon.com/vpc/pricing/)
- RDS는 연속 7일 중지 후 자동으로 다시 시작한다. [RDS 중지 제한](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_StopInstance.html)

## 크레딧과 비용 알림

1. **Billing and Cost Management** 콘솔에서 현재 플랜을 확인한다. 무료 플랜 계정은 콘솔 홈의 **Free Tier** 카드에서 남은 크레딧과 남은 기간을 확인한다. 유료 플랜 계정은 **Credits**에서 잔액과 만료일을 확인한다. [AWS Free Tier 사용량 확인](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/tracking-free-tier-usage.html)
2. **Bills** 또는 **Cost Explorer**에서 이번 달 사용량과 비용을 EC2, EBS, RDS, ECR, 퍼블릭 IPv4 항목으로 확인한다. 크레딧 차감 전 사용 비용과 차감 후 청구액을 구분하고, 공유 계정이면 계정 전체 비용과 시연 환경 비용을 구분한다.
3. 비용 알림이 필요하면 **Budgets → Create budget → Customize (advanced) → Cost budget**을 선택한다. 기간을 `Monthly`로 지정하고 팀이 승인한 비용 기준과 이메일 수신자를 입력한다. 크레딧 소모를 감시하는 예산은 비용 집계 설정에서 `Credits`를 제외해 차감 전 사용 비용을 추적한다. `Actual` 또는 `Forecasted` 기준을 설정한 뒤 수신자를 확인한다. [AWS 비용 예산 만들기](https://docs.aws.amazon.com/cost-management/latest/userguide/create-cost-budget.html)

비용 알림은 지출을 강제로 차단하지 않으며 데이터 반영과 알림이 지연될 수 있다. 현재 **추가 지출 상한은 미결정**이고, 실제 예산 및 알림 설정 여부는 검증 대기다. [AWS Budgets 동작](https://docs.aws.amazon.com/cost-management/latest/userguide/budgets-managing-costs.html)

## 시연 종료 후 리소스 정리

시연 종료와 데이터 보존 기간을 팀에서 확정한 뒤 진행한다. 계정과 리전을 확인하고 #83에서 만든 리소스만 목록에 포함한다. 보존하기로 한 데이터·스냅샷·이미지는 복구에 필요한 경로와 만료일을 기록한다.

| 순서 | 대상 | 종료 확인 |
| --- | --- | --- |
| 1 | 앱 사용을 마무리하고 승인된 DB·Redis 데이터와 배포 증빙을 보관한다. | 보관 대상, 담당자, 삭제 승인 확인 |
| 2 | 프로젝트 EC2를 종료한다. 남은 EBS 볼륨·스냅샷을 확인하고 보존 대상 이외는 제거한다. | EC2 종료, 미사용 프로젝트 EBS 볼륨·스냅샷 확인 |
| 3 | 시연 탄력적 IPv4를 연결 해제하고 릴리스한다. | 프로젝트 탄력적 IP 할당 없음 |
| 4 | 시연 RDS를 삭제한다. 최종 스냅샷·자동 백업 보존 여부는 사전 결정에 따른다. 수동 스냅샷과 보존된 자동 백업은 별도로 확인한다. | RDS 삭제, 보존 대상 이외의 스냅샷과 백업 없음 |
| 5 | 프로젝트 ECR의 이미지와 저장소를 정리한다. | 보관 결정에 해당하지 않는 프로젝트 이미지와 저장소 없음 |
| 6 | 연결이 해제된 프로젝트 전용 IAM 역할·인스턴스 프로파일·보안 그룹을 정리한다. 프로젝트 전용으로 추가한 유료 리소스도 확인한다. | 전용 리소스 누락 여부와 Billing의 잔여 비용 확인 |

공유 리소스, 기본 VPC 및 기본 보안 그룹은 삭제 대상에서 제외한다. 배포 이슈에서 추가한 리소스는 해당 이슈의 자원 목록과 함께 확인한다.

## 운영 검증 및 변경 이력

배포 이슈에서 리소스, 중지·복구 순서 또는 검증 기준이 바뀌면 해당 절을 갱신한다. 실제 실행 후 중지 상태와 복구 응답을 확인하고 이슈별 증빙을 기록한다.

| 관련 이슈 | 적용·검증 일시(KST) | 변경 및 검증 결과 | 증빙 |
| --- | --- | --- | --- |
| [#83](issue-83-aws-demo-first-deploy.md) | 대기 | 첫 중지·복구 검증 대기 | 중지 상태 및 복구 후 HTTPS 응답 캡처 |
