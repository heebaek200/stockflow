# #83 AWS 시연 환경 첫 배포

[작업 이슈 #83](https://github.com/heebaek200/stockflow/issues/83)

## 1. 배포 전 확인

| 확인 항목 | 결과 |
| --- | --- |
| AWS 리전 | 아시아 태평양(시드니), `ap-southeast-2` |
| EC2 초기 상태 | 시드니 리전에서 인스턴스 0대 |
| 비용 계획 | 무료 플랜 크레딧 우선 사용. 부족 시 소액 추가 지출 검토 |
| 리소스 관리 | 이희백 (`heebaek200`) |
| 시연 주소 | 탄력적 IPv4 사용. EC2의 리버스 프록시에서 IP 주소용 TLS 인증서를 적용해 화면과 `/api`를 같은 HTTPS 주소로 제공할 계획 |
| 시연 종료 예정일 | 2027년 1월 4일 이내 |
| 추가 지출 상한 | 미정 |

## 2. VPC 및 서브넷 확인

- 시드니 리전의 기본 VPC를 확인했다. `ap-southeast-2a`, `ap-southeast-2b`, `ap-southeast-2c`에 공개 서브넷이 하나씩 있으며 세 서브넷은 기본 라우팅 테이블을 공유한다.

## 3. EC2 생성

- 생성 화면에서 Ubuntu 24.04 x86-64, `t3.small` 1대, 16 GiB 볼륨, 기본 VPC의 `ap-southeast-2a` 공개 서브넷을 확인했다. 콘솔은 `t3.small`을 프리 티어 사용 가능으로 표시했다.
- 생성 화면에서 `stockflow-demo-app`의 인바운드가 SSH(TCP 22) 한 건이며 소스가 관리자 IP 한 개(`/32`)로 제한된 것을 확인했다. 루트 볼륨은 `gp3` 16 GiB로 설정했다.
- 생성 직전 보관 중인 개인 키와 연결된 키 페어가 선택되어 있는지 확인한다.
- 2026년 12월 4일, 시드니의 `stockflow-server-1` 인스턴스가 `실행 중`이며 자동 할당된 퍼블릭 IPv4가 있는 것을 확인했다. 운영자가 EC2 상태 검사 통과를 확인했다.

## 4. SSH 접속 확인

- 로컬 PowerShell에서 키 페어의 개인 키로 EC2에 접속한다. `ssh -i "<개인 키 경로>" ubuntu@<EC2 퍼블릭 IPv4>`를 실행한다.
- 원격 셸에서 `whoami` 결과가 `ubuntu`인 것을 확인했다.

## 5. Docker와 Compose 설치

- EC2에 Docker 공식 `get.docker.com` 설치 스크립트로 Docker Engine 29.10.1과 Docker Compose v5.8.1을 설치했다.
- `sudo docker run --rm hello-world`를 실행해 `Hello from Docker!` 출력을 확인했다.

## 6. 비공개 ECR 저장소 생성

- 시드니(`ap-southeast-2`)의 비공개 ECR 저장소 `stockflow-demo`가 생성되었고, 이미지 태그 변경 불가 및 AES-256 암호화 설정을 확인했다.

## 7. EC2 IAM 역할 연결

- EC2 인스턴스 `stockflow-server-1`에 ECR 다운로드용 IAM 역할 `stockflow-demo-ecr-pull`이 연결된 것을 확인했다. 이미지 다운로드는 배포 시 검증한다.

## 8. 로컬 ECR 로그인

- 로컬 Windows PowerShell에서 AWS CLI로 시드니 ECR의 인증 토큰을 받아 `docker login --username AWS --password-stdin`에 전달했고, `Login Succeeded`를 확인했다.

## 9. 배포 산출물 확인

- `./gradlew bootJar`를 실행해 `build/libs/stockflow-0.0.1-SNAPSHOT.jar`를 확인했다. Windows에서는 `./gradlew.bat bootJar`를 사용한다.
- `npm ci --prefix frontend`와 `npm run build --prefix frontend`가 성공했고 `frontend/dist/index.html`이 생성됐다.

## 10. 백엔드 이미지 빌드

- 저장소 루트에서 `docker build --platform linux/amd64 -t stockflow-demo:local .`로 Spring Boot 실행용 JAR를 패키징했다.
- `docker image inspect stockflow-demo:local --format '{{.Os}}/{{.Architecture}}'`가 `linux/amd64`를 반환했다.

## 11. ECR에 백엔드 이미지 업로드

- ECR `stockflow-demo`에서 태그 `0f674bf71752730f37ac1a28c9b876bab130d100-preview-1`의 이미지 인덱스를 확인했다. 콘솔에 표시된 인덱스 다이제스트 접두사는 `sha256:8bb3260760a8beca`다.

## 12. EC2에서 ECR 이미지 다운로드

- `stockflow-server-1`에서 AWS CLI v2로 시드니 ECR에 로그인했고, 11단계 태그의 `docker pull`이 성공했다.
- 다운로드한 인덱스 다이제스트는 `sha256:8bb3260760a8beca7eef2daf9e008f352bdda8032ff992d8aa608ec4638bcbb4`이며 ECR 목록에 표시된 접두사와 일치한다.

## 13. RDS 생성 전 확인

- 시드니 RDS 생성 화면에서 프리 티어 템플릿으로 MySQL Community 8.4.11, 단일 AZ, `db.t4g.micro`, `gp2` 20 GiB를 선택할 수 있음을 확인했다.
- 검토한 화면에서 퍼블릭 액세스는 `아니요`, 암호화는 `aws/rds`, 자동 백업 보존 기간은 1일이다. 예상 비용은 캡처에서 확인되지 않았다.
- 생성 전 `stockflow-server-1`을 대상으로 EC2 자동 연결을 선택하고, 초기 데이터베이스 이름을 `stockflow`로 설정한다.
- 생성 후 `database-stockflow`가 `ap-southeast-2a`에서 `db.t4g.micro`로 `사용 가능` 상태인 것을 확인했다. 연결 및 보안 화면에서 인터넷 액세스 게이트웨이 비활성화와 연결된 컴퓨팅 리소스 1개가 표시됐다.

## 14. EC2에서 RDS 접속

- 운영자가 RDS의 `퍼블릭 액세스 가능` 값이 `아니요`임을 확인했다.
- EC2에서 `mysql:8.4` 클라이언트와 RDS CA 번들로 `VERIFY_IDENTITY` 접속에 성공했다. `SELECT VERSION(), DATABASE();`는 `8.4.11`, `stockflow`를 반환했다.

## 15. 초기 스키마 및 공통 제약 적용

- 비어 있는 `stockflow` DB에 `schema.sql`, `V001__common_constraints.sql`을 순서대로 적용했다. 두 명령이 성공했고 `SHOW TABLES`에서 생성된 테이블을 확인했다.
- 배포 이미지의 JAR 구성 문제와 재빌드 결과는 [PortOne 파일이 빠진 JAR](#portone-파일이-빠진-jar) 참조.

## 16. 배포용 JAR 재빌드

- `./gradlew.bat bootJar --rerun-tasks`가 성공했다. 재빌드한 JAR에 `PortOneSchema.class`, `V002__portone_expand.sql`, `V003__portone_contract.sql`이 포함된 것을 확인했다.

## 17. 재빌드 이미지 업로드

- ECR `stockflow-demo`에서 태그 `0f674bf71752730f37ac1a28c9b876bab130d100-preview-2`의 이미지 인덱스를 확인했다. 콘솔에 표시된 인덱스 다이제스트 접두사는 `sha256:7ee7d50ef32a7406fe`다.

## 18. EC2에서 재빌드 이미지 다운로드

- EC2에서 `preview-2` 이미지 다운로드에 성공했다. 다이제스트 `sha256:7ee7d50ef32a7406fe4f17dab1c23536e99feb7ecf9d6d7503b2dd5126f05073`은 ECR 목록의 인덱스 다이제스트 접두사와 일치한다.

## 19. PortOne 전환 전 RDS 백업

- `database-stockflow`의 수동 스냅샷 `stockflow-demo-before-portone`이 `사용 가능` 상태인 것을 확인했다.

## 20. PortOne 스키마 확장 및 검증

- EC2의 `preview-2` 이미지에서 RDS TLS 서버 인증을 사용해 `PortOneSchema`의 `expand`와 `verify` 성공 메시지를 확인했다.
- `contract`는 새 앱의 기동과 스키마 검증 이후 별도로 실행한다.

## 21. 시연용 Redis 실행

- EC2에서 Compose로 `redis:7.4-alpine`을 실행했다. AOF를 사용하며 데이터는 `redis-data` 볼륨에 저장한다.
- `redis-cli PING`이 `PONG`을 반환했다. Compose 목록에서 `6379/tcp`는 컨테이너 포트로만 표시됐으며 호스트 포트 매핑은 없었다.

## 22. 탄력적 IP 연결

- `stockflow-server-1`에 탄력적 IPv4를 연결했다. EC2 상태 검사 `3/3` 통과와 새 IP로 SSH 재접속 성공을 확인했다.

## 23. 백엔드 전용 RDS 계정

- `SHOW GRANTS`에서 `stockflow_app`의 DB 권한이 `stockflow.*`에 대한 `SELECT`, `INSERT`, `UPDATE`, `DELETE`로 제한된 것을 확인했다.

## 24. 백엔드 기동 확인

- `demo` 백엔드에서 앱 전용 계정으로 RDS MySQL 8.4.11 연결에 성공했다.
- 백엔드 기동은 [RDS CHECK 제약 검증 실패](#rds-check-제약-검증-실패) 수정 이미지로 재검증한다.

## 25. 스키마 검증기 수정 이미지 업로드

- 2026년 12월 7일, ECR `stockflow-demo`에서 태그 `0f674bf71752730f37ac1a28c9b876bab130d100-preview-3`의 이미지 인덱스를 확인했다. 콘솔에 표시된 다이제스트 접두사는 `sha256:aa1dfb32cf872bc227`이다.

## 26. 수정 이미지 적용 후 백엔드 재검증

- 2026년 12월 7일, EC2에서 `Started StockflowApplication`과 미인증 `GET /api/auth/me`의 HTTP `401` 및 `UNAUTHENTICATED` 응답을 확인했다.

## 27. 실행 버전과 Redis 연결 확인

- EC2에서 `preview-3` 이미지의 백엔드가 `Up` 상태이고, 활성 프로파일이 `demo`임을 확인했다. 백엔드 포트는 `127.0.0.1:8080`에만 매핑되어 있다.
- 백엔드 컨테이너에서 `redis:6379`로 보낸 `PING`에 `+PONG`이 돌아왔다.

## 28. 프런트엔드 빌드 파일 전송

- EC2의 `~/stockflow-demo/frontend/`에서 `index.html`과 `assets/`의 JS·CSS 파일을 확인했다.

## 29. Nginx 내부 라우팅 확인

- `nginx -t`가 통과했다. EC2 내부의 `127.0.0.1:8081`을 통해 `/`와 `/login`이 HTTP `200`, 미인증 `/api/auth/me`가 HTTP `401`을 반환했다.

## 30. ACME HTTP 검증 경로 확인

- 로컬 PC에서 탄력적 IPv4의 `/.well-known/acme-challenge/stockflow-probe`에 접속해 HTTP `200`과 `stockflow-acme-ok`를 확인했다. Nginx가 검증 파일을 `/var/www/acme`에서 제공한다.

## 31. 탄력적 IP용 TLS 인증서 발급

- Certbot이 Let’s Encrypt IP 인증서 `stockflow-demo-ip`를 발급했다. 최초 만료일은 2026년 12월 13일이다.
- 인증서 경로는 `/etc/letsencrypt/live/stockflow-demo-ip/fullchain.pem`이다. Certbot이 예약 갱신을 구성했다고 출력했으며 Nginx 적용 및 갱신 검증은 후속 단계에서 수행한다.

## 32. 외부 HTTPS 라우팅 확인

- 로컬 PC에서 인증서 검증을 활성화한 `curl.exe`로 같은 `https://<탄력적 IPv4>` 출처를 호출해 `/login`의 HTTP `200`과 미인증 `/api/auth/me`의 HTTP `401`을 확인했다.
- 브라우저에서 StockFlow 로그인 UI가 렌더링된 것을 확인했다.

## 33. 인증서 예약 갱신 검증

- `snap.certbot.renew.timer`가 등록되어 있으며 캡처 기준 다음 실행은 2026년 12월 7일 20:36 KST였다.
- `certbot renew --cert-name stockflow-demo-ip --dry-run --run-deploy-hooks`가 성공했다. 배포 훅의 `nginx -t` 검사가 통과했고 `Nginx reload succeeded`가 출력됐다. 모의 갱신은 운영 인증서를 교체하지 않았다.
- Certbot은 `nginx -t`의 표준 오류 출력을 `error output`으로 표시했으나, 실제 출력은 `syntax is ok`와 `test is successful`이었다.

## 34. 외부 포트 노출 확인

- 로컬 PC에서 탄력적 IPv4에 TCP 연결을 시도했다. HTTPS `443`은 연결됐고, 백엔드 `8080` 및 Redis `6379`는 연결되지 않았다. HTTP `80`은 ACME 검증에 사용한다.

## 35. RDS 인바운드 소스 확인

- `database-stockflow`는 퍼블릭 액세스가 `아니요`이며, RDS 보안 그룹 `rds-ec2-1`의 유일한 인바운드 규칙은 MySQL TCP `3306`이다. 소스가 `stockflow-server-1`에 연결된 `ec2-rds-1` 보안 그룹과 일치하는 것을 확인했다.

## 첫 배포 재현 절차

1. **AWS** · 같은 VPC에 EC2 1대와 비공개 RDS MySQL 8.4를 구성하고 EC2에 탄력적 IPv4와 ECR 풀 전용 역할을 연결한다. EC2 인바운드는 관리자 IP의 TCP `22`, 공개 TCP `80`·`443`을 허용한다. RDS의 TCP `3306`은 앱 EC2에 연결된 보안 그룹을 소스로 허용한다.
2. **빌드** · 검증기 수정과 `Dockerfile`이 포함된 소스에서 `./gradlew.bat bootJar --rerun-tasks`, `npm ci --prefix frontend`, `npm run build --prefix frontend`를 실행한다. PortOne 진입 클래스와 V002·V003 SQL이 실행 JAR에 들어 있는지 확인한다. `docker build --platform linux/amd64 -t <ECR 이미지 URI>:<태그> .`로 패키징하고 비공개 ECR에 푸시한다. 팀 재배포에서는 커밋과 이미지 태그·다이제스트를 함께 기록한다.
3. **DB** · 빈 `stockflow` DB에 [초기 스키마](../../src/main/resources/db/schema.sql)와 [V001](../../src/main/resources/db/constraints/V001__common_constraints.sql)을 순서대로 적용한다. 전환 전 스냅샷을 만들고 [PortOne 전환 지침](../../README.md#portone-db-전환)에 따라 `expand`와 `verify`를 완료한다. `stockflow_app`에 TLS를 요구하고 `stockflow.*`의 조회·등록·수정·삭제 권한만 부여한다.
4. **백엔드** · RDS CA를 PKCS12 신뢰 저장소로 변환해 백엔드에 읽기 전용으로 마운트한다. `DB_URL`은 `sslMode=VERIFY_IDENTITY`와 해당 신뢰 저장소를 지정한다. `backend.env`는 EC2에서만 만들고 파일 권한을 `0600`으로 설정한다. `DB_USERNAME`, `DB_PASSWORD`, `APP_ORIGIN=https://<탄력적 IPv4>`, 독립적으로 생성한 JWT 서명 키와 이메일 검증 키를 [환경 설정](../../src/main/resources/application.yaml)의 변수명으로 주입한다. SMTP 실연동 전에는 기동 검증에 사용한 `MAIL_HOST=127.0.0.1`, `MAIL_FROM=stockflow@example.test`를 사용한다.
5. **Compose** · `~/stockflow-demo/compose.yaml`에 아래 구성을 적용하고 `sudo docker compose up -d`를 실행한다. EC2에서 ECR 다운로드가 필요하면 먼저 `aws ecr get-login-password`의 출력을 `sudo docker login --password-stdin`으로 전달한다. 기동 로그에서 `demo`와 `Started StockflowApplication`을 확인한다.

   ```yaml
   services:
     redis:
       image: redis:7.4-alpine
       command: ["redis-server", "--appendonly", "yes"]
       volumes: ["redis-data:/data"]
       networks: [redis-private]
       restart: unless-stopped
     backend:
       image: <ECR 이미지 URI>:<태그>
       env_file:
         - path: ./backend.env
           format: raw
       environment:
         SPRING_PROFILES_ACTIVE: demo
         REDIS_URL: redis://redis:6379
       volumes: ["./tls/rds.p12:/tls/rds.p12:ro"]
       ports: ["127.0.0.1:8080:8080"]
       networks: [default, redis-private]
       restart: unless-stopped
   networks:
     redis-private:
       internal: true
   volumes:
     redis-data:
   ```

6. **웹과 TLS** · `frontend/dist` 산출물을 EC2의 `/var/www/stockflow`에 배치한다. Nginx의 TCP `80` 서버는 `/.well-known/acme-challenge/`를 `/var/www/acme`에서 제공한다. Certbot 5.4 이상에서 `certonly --preferred-profile shortlived --webroot -w /var/www/acme --ip-address <탄력적 IPv4> --cert-name stockflow-demo-ip`를 실행한다. TCP `443` 서버에 발급받은 `fullchain.pem`과 `privkey.pem`을 지정하고, `/`에 `try_files $uri $uri/ /index.html`, `/api/`에 `proxy_pass http://127.0.0.1:8080;`를 적용한다. `nginx -t` 후 설정을 다시 읽힌다. 갱신 배포 훅에도 Nginx 설정 검사와 재로드를 등록한다.
7. **검증** · 외부 PC에서 인증서 검증을 유지해 HTTPS `/login`이 `200`, 미인증 `/api/auth/me`가 `401`인지 확인한다. EC2 앱 컨테이너에서 Redis `PING`의 `+PONG`, RDS TLS 연결과 스키마 검증 성공, 외부 `8080`·`6379` 차단을 확인한다. `certbot renew --cert-name stockflow-demo-ip --dry-run --run-deploy-hooks`로 인증서 갱신을 시험한다.

### 검증 범위

| 항목 | 결과 |
| --- | --- |
| 승인된 초기·공통 SQL 및 PortOne 확장 이후 `demo` 기동 | `preview-3` 실행, PortOne `expand`·`verify` 성공 기록 확인 |
| 동일 HTTPS 주소의 화면 및 `/api` | 브라우저 화면 렌더링, `/login` 200, 미인증 `/api/auth/me` 401 |
| DB·Redis 접근 | EC2의 RDS TLS 연결, 앱 컨테이너의 Redis `+PONG`, 외부 `6379`·`8080` 접속 실패, RDS `3306` 소스가 `ec2-rds-1`로 제한됨 |
| 인증서 운영 | 예약 타이머, 모의 갱신 및 Nginx 재로드 성공 |

PortOne `contract`와 실제 SMTP 연동은 현재 검증 결과에 포함되지 않는다. `preview-3`는 최초 수동 배포 검증 이미지다. 팀 재현은 저장소의 `Dockerfile`과 수정된 스키마 검증기를 기준으로 JAR와 이미지를 다시 빌드한다.

## 일일 운영

[AWS 시연 환경 운영 매뉴얼](aws-demo-operations.md)에 퇴근 중지, 출근 복구, 완료 기준을 기록한다.

## 검증 스크린샷

공개 공유용으로 필요한 화면만 남겼다. 계정 ID, 실제 IP, RDS 엔드포인트 및 보안 그룹 식별자가 보이는 부분은 잘라내거나 가렸다.

| 단계 | 증빙 |
| --- | --- |
| ECR 구성과 이미지 업로드 | [비공개 저장소·태그 변경 불가](../qa/infrastructure/issue-83/evidence/06-private-ecr.png), [수정 이미지의 태그·다이제스트](../qa/infrastructure/issue-83/evidence/25-ecr-push.png) |
| 빌드와 산출물 검증 | [Gradle·Vite 빌드](../qa/infrastructure/issue-83/evidence/09-build.png), [재빌드한 JAR의 PortOne 클래스와 SQL](../qa/infrastructure/issue-83/evidence/16-jar-contents.png) |
| RDS 연결과 초기 스키마 | [TLS 연결 후 MySQL 버전·DB 이름](../qa/infrastructure/issue-83/evidence/14-rds-tls.png), [초기 테이블 목록](../qa/infrastructure/issue-83/evidence/15-rds-schema.png), [앱 전용 DB 권한](../qa/infrastructure/issue-83/evidence/23-rds-app-user.png) |
| PortOne 전환 | [전환 전 스냅샷](../qa/infrastructure/issue-83/evidence/19-rds-snapshot.png), [확장·검증 성공](../qa/infrastructure/issue-83/evidence/20-portone-expand-verify.png) |
| 백엔드와 Redis | [Redis 컨테이너와 PONG](../qa/infrastructure/issue-83/evidence/21-redis.png), [Spring Boot 기동과 API 401](../qa/infrastructure/issue-83/evidence/26-backend-start.png), [preview-3·demo·Redis PONG](../qa/infrastructure/issue-83/evidence/27-backend-runtime.png) |
| 화면 배포와 프록시 | [HTML·JS·CSS 업로드](../qa/infrastructure/issue-83/evidence/28-frontend-upload.png), [Nginx 내부 라우팅 결과](../qa/infrastructure/issue-83/evidence/29-nginx-routing.png) |
| 외부 HTTPS | [HTTP 인증 검증 파일 접근](../qa/infrastructure/issue-83/evidence/30-acme-webroot.png), [IP 인증서 발급](../qa/infrastructure/issue-83/evidence/31-ip-certificate.png), [HTTPS 화면·API 응답](../qa/infrastructure/issue-83/evidence/32-https.png), [브라우저 로그인 화면](../qa/infrastructure/issue-83/evidence/32-login-ui.png), [Certbot 모의 갱신 및 Nginx 재로드](../qa/infrastructure/issue-83/evidence/33-cert-renewal.png) |
| 외부 노출 제한 | [외부 TCP 포트 연결 결과](../qa/infrastructure/issue-83/evidence/34-external-ports.png), [RDS 퍼블릭 액세스 비활성](../qa/infrastructure/issue-83/evidence/35-rds-private.png), [RDS 3306 인바운드 규칙](../qa/infrastructure/issue-83/evidence/35-rds-ingress.png) |

## 트러블슈팅

### PortOne 파일이 빠진 JAR

- **증상과 근거** · `bootJar`는 성공으로 표시됐지만 작업이 `UP-TO-DATE`였고, 확인한 JAR에는 현재 소스의 `PortOneSchema.class`와 V002·V003 전환 SQL이 없었다. Docker 빌드와 ECR 업로드 성공만으로 JAR 내용까지 보장할 수 없었다.
- **조치와 결과** · `bootJar --rerun-tasks`로 재빌드한 뒤 JAR 안의 클래스와 두 SQL 파일을 직접 확인했다. `preview-2`를 올려 EC2에서 다이제스트를 대조했고, 해당 이미지로 PortOne `expand`와 `verify`를 완료했다.
- **재발 방지** · 새 전환 도구나 리소스가 필요한 릴리스는 이미지 업로드 전에 JAR 내부 파일과 배포 태그를 확인한다.

### Compose 설정을 셸에 붙여 넣음

- **증상과 근거** · `backend:` 블록을 Bash 프롬프트에 붙여 넣어 `command not found`가 발생했다. 이후 Compose가 `backend` 서비스를 읽고 컨테이너를 생성했다.
- **조치와 확인** · YAML을 `compose.yaml`의 `services` 아래에 저장한다. `docker compose config --services`로 `redis`와 `backend`가 인식되는지 확인한다.

### SSH 재접속 후 Compose 설정 파일 탐색 실패

- **증상과 원인** · ECR 로그인은 성공했지만 `docker compose pull`, `up`, `logs`가 `no configuration file provided: not found`로 종료됐다. SSH 재접속 직후 현재 디렉터리는 `~`였고, `compose.yaml`은 `~/stockflow-demo`에 있었다.
- **영향과 재개** · 실패한 Compose 명령에서는 이미지 다운로드나 컨테이너 교체가 진행되지 않았다. `cd ~/stockflow-demo` 후 `docker compose config --images backend`로 대상 태그를 확인하고 다시 실행한다.

### 백엔드 DB 비밀번호 미전달

- **증상과 근거** · Compose가 `Started`를 표시했지만 API 연결이 끊겼다. 첫 JDBC 오류는 `Access denied … (using password: NO)`였다. 이후 Hibernate의 방언 결정 오류는 JDBC 연결 실패에 따른 결과였다.
- **조치와 결과** · `backend.env`의 `DB_PASSWORD`를 설정하고 백엔드 컨테이너를 재생성했다. `HikariPool-1 - Start completed`와 MySQL `8.4.11`을 확인해 인증 문제를 해결했다.
- **재발 방지** · 환경변수 변경 후 컨테이너를 재생성한다. 준비 완료는 Spring Boot 시작 로그와 API 응답으로 판정한다.

### RDS CHECK 제약 검증 실패

- **증상과 근거** · DB 연결 성공 후 `CommonSchema`에서 `Unsupported schema expression`이 발생했다. `information_schema.check_constraints`에서 `_latin1` 문자열 표기가 있는 제약 16개를 확인했다. 첫 실패 제약인 `chk_owner_signup_method_code`의 허용값은 V001과 같았고, 기존 검증기는 해당 접두사를 처리하지 못했다.
- **조치** · [스키마 검증기](../../src/main/java/com/stockflow/stockflow/_core/config/CommonSchema.java)가 `_latin1`로 표시된 ASCII 업무 코드를 비교할 수 있도록 수정했다. 기존 RDS 스키마와 `demo` 검증을 유지한다.
- **검증 결과** · [표현식 회귀 테스트](../../src/test/java/com/stockflow/stockflow/_core/config/CommonSchemaExpressionTests.java)에서 동일한 코드의 두 표기 형식은 통과하고, 값이 달라지거나 지원 범위 밖의 리터럴이면 실패하는 것을 확인했다. 로컬 테스트 6개, 격리된 MySQL 8.4 스키마 테스트 15개, `bootJar`가 통과했다.
- **EC2 재검증 완료** · 기존 RDS 스키마를 유지한 상태에서 `preview-3`가 `demo` 프로파일로 기동했고, 미인증 `/api/auth/me`가 `401`을 반환했다.
