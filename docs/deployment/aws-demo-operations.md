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

## 운영 검증 및 변경 이력

배포 이슈에서 리소스, 중지·복구 순서 또는 검증 기준이 바뀌면 해당 절을 갱신한다. 실제 실행 후 중지 상태와 복구 응답을 확인하고 이슈별 증빙을 기록한다.

| 관련 이슈 | 적용·검증 일시(KST) | 변경 및 검증 결과 | 증빙 |
| --- | --- | --- | --- |
| [#83](issue-83-aws-demo-first-deploy.md) | 대기 | 첫 중지·복구 검증 대기 | 중지 상태 및 복구 후 HTTPS 응답 캡처 |
