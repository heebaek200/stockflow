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
- 배포 이미지의 JAR 구성 문제와 재빌드 결과는 [PortOne 파일이 빠진 JAR](#portone-jar) 참조.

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

| 단계 | 시연 DB 상태 |
| --- | --- |
| `expand` | 완료 |
| `verify` | 전환 도구의 스키마 검증 완료. `demo` 앱 기동은 26단계에서 별도 확인 |
| `contract` | 미실행 |

시연 환경에서 구버전 복귀는 검증하지 않았다. 백업과 복구 절차를 확인하고 구버전 쓰기·복귀 기간이 끝난 뒤 `contract`를 실행한다. 정리 후 새 앱 기동과 스키마 정합성을 다시 검증할 때까지 신규 PortOne 결제 쓰기를 개방하지 않는다. [PortOne DB 전환 계약](https://github.com/heebaek200/stockflow/blob/be10be6b33e6c85bda163deaabcbd7bf16e4d218/README.md#portone-db-전환) · [시연 결제·환불 검증 #89](https://github.com/heebaek200/stockflow/issues/89)

## 21. 시연용 Redis 실행

- EC2에서 Compose로 `redis:7.4-alpine`을 실행했다. AOF를 사용하며 데이터는 `redis-data` 볼륨에 저장한다.
- `redis-cli PING`이 `PONG`을 반환했다. Compose 목록에서 `6379/tcp`는 컨테이너 포트로만 표시됐으며 호스트 포트 매핑은 없었다.

## 22. 탄력적 IP 연결

- `stockflow-server-1`에 탄력적 IPv4를 연결했다. EC2 상태 검사 `3/3` 통과와 새 IP로 SSH 재접속 성공을 확인했다.

## 23. 백엔드 전용 RDS 계정

- `SHOW GRANTS`에서 `stockflow_app`의 DB 권한이 `stockflow.*`에 대한 `SELECT`, `INSERT`, `UPDATE`, `DELETE`로 제한된 것을 확인했다.

## 24. 백엔드 기동 확인

- `demo` 백엔드에서 앱 전용 계정으로 RDS MySQL 8.4.11 연결에 성공했다.
- 백엔드 기동은 [RDS CHECK 제약 검증 실패](#rds-check-validation) 수정 이미지로 재검증한다.

## 25. 스키마 검증기 수정 이미지 업로드

- 2026년 12월 7일, ECR `stockflow-demo`에서 태그 `0f674bf71752730f37ac1a28c9b876bab130d100-preview-3`의 이미지 인덱스를 확인했다. 콘솔에 표시된 다이제스트 접두사는 `sha256:aa1dfb32cf872bc227`이다.
- 태그의 SHA는 빌드 당시 기준 HEAD다. 이미지에는 당시 미커밋 상태였던 스키마 검증기 수정도 포함됐으므로, 해당 SHA를 체크아웃하는 것만으로 `preview-3`의 소스를 재현할 수 없다.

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

아래는 수동 배포에서 확인된 명령과 설정을 재현 순서로 정리한 것이다. 저장소의 `deploy/demo/`는 같은 구성의 **배포 예제**다. 로컬에서 Compose 설정을 검사하고, 임시 인증서와 테스트 백엔드로 Nginx의 HTTP 차단·ACME 응답·HTTPS 라우팅을 확인했다. 예제 전체로 새 AWS 환경을 구축하는 검증은 대기 중이다. `<...>`는 대상 환경의 값으로 바꾼다.

### AWS 준비와 이미지 업로드

1. **시드니 AWS 콘솔**에서 2~7단계 및 13단계 설정을 따른다. Ubuntu 24.04 `amd64` EC2와 비공개 단일 AZ RDS MySQL 8.4를 같은 VPC에 두고 `stockflow` DB를 생성한다. RDS 자동 EC2 연결을 선택하고, 퍼블릭 액세스가 `아니요`이며 `3306` 소스가 앱 EC2 보안 그룹인지 확인한다. EC2에 탄력적 IPv4와 ECR Pull 역할을 연결한다. SSH `22`는 관리자 IP(/32)로 제한하며 `80`·`443`은 Nginx 적용 단계에서 연다. 비공개 ECR `stockflow-demo`의 태그는 변경 불가로 설정한다.
2. **로컬 PowerShell, 저장소 루트**에서 깨끗한 작업 트리인지 확인하고 빌드한다. Gradle과 Vite 빌드가 성공하고, 실행 JAR에 `PortOneSchema.class` 및 V002·V003 전환 SQL이 들어 있는지 확인한다.

   ```powershell
   if (git status --porcelain) { throw '커밋되지 않은 변경이 있습니다.' }
   $sha = git rev-parse HEAD
   .\gradlew.bat bootJar --rerun-tasks
   if ($LASTEXITCODE -ne 0) { throw 'JAR 빌드 실패' }
   npm ci --prefix frontend
   if ($LASTEXITCODE -ne 0) { throw '프런트엔드 의존성 설치 실패' }
   npm run build --prefix frontend
   if ($LASTEXITCODE -ne 0) { throw '프런트엔드 빌드 실패' }
   $jarEntries = jar tf build/libs/stockflow-0.0.1-SNAPSHOT.jar
   if ($LASTEXITCODE -ne 0) { throw '실행 JAR의 파일 목록을 읽을 수 없습니다.' }
   $requiredEntries = @(
     'BOOT-INF/classes/com/stockflow/stockflow/_core/config/PortOneSchema.class'
     'BOOT-INF/classes/db/migration/V002__portone_expand.sql'
     'BOOT-INF/classes/db/migration/V003__portone_contract.sql'
   )
   foreach ($entry in $requiredEntries) {
     if ($jarEntries -cnotcontains $entry) { throw "실행 JAR 필수 파일 누락: $entry" }
   }

   $registry = '<ECR_REGISTRY_HOST>'
   $image = "$registry/stockflow-demo:$sha"
   docker build --platform linux/amd64 -t $image .
   if ($LASTEXITCODE -ne 0) { throw '이미지 빌드 실패' }
   aws ecr get-login-password --region ap-southeast-2 --profile '<PUSH_PROFILE>' |
     docker login --username AWS --password-stdin $registry
   if ($LASTEXITCODE -ne 0) { throw 'ECR 로그인 실패' }
   docker push $image
   if ($LASTEXITCODE -ne 0) { throw 'ECR 이미지 업로드 실패' }
   ```

   `docker push` 성공 후 표시된 태그와 전체 다이제스트를 기록한다. 같은 태그가 이미 존재하면 기존 다이제스트를 대조한다. 변경 불가 태그의 이미지를 재빌드해서 덮어쓰지 않는다. 정상 JAR는 통과했고, 필수 파일이 빠지거나 JAR가 없거나 손상된 경우와 모의 푸시 실패는 로컬에서 중단되는 것을 확인했다.

### EC2 준비와 기준 스키마 적용

1. **로컬 PowerShell**에서 서버 디렉터리를 만든 뒤 예제와 산출물을 전송한다. EC2에는 Docker Engine, Compose 2.30 이상, AWS CLI v2가 필요하다.

   ```powershell
   $key = '<SSH_PRIVATE_KEY_PATH>'
   $server = 'ubuntu@<ELASTIC_IPV4>'
   ssh -i $key $server 'mkdir -p ~/stockflow-demo/{sql,tls,frontend}'
   scp -i $key deploy/demo/compose.yaml deploy/demo/backend.env.example `
     deploy/demo/nginx-acme.conf.example deploy/demo/nginx.conf.example `
     deploy/demo/nginx-logging.conf.example `
     deploy/demo/certbot-deploy-hook.sh "${server}:~/stockflow-demo/"
   scp -i $key src/main/resources/db/schema.sql `
     src/main/resources/db/constraints/V001__common_constraints.sql "${server}:~/stockflow-demo/sql/"
   scp -i $key -r frontend/dist/index.html frontend/dist/assets "${server}:~/stockflow-demo/frontend/"
   ```

2. **EC2 SSH 터미널**에서 IAM 역할로 ECR에 로그인한 후 이미지를 내려받는다. 이후 EC2 명령은 같은 셸에서 실행한다. 다이제스트가 업로드 기록과 일치하면 `.env`에 이미지 주소를 기록한다. 이 파일은 Compose 변수용이며 `backend.env`와 역할이 다르다.

   ```bash
   cd ~/stockflow-demo
   registry='<ECR_REGISTRY_HOST>'
   image="$registry/stockflow-demo:<IMAGE_TAG>"
   set -o pipefail
   aws ecr get-login-password --region ap-southeast-2 |
     sudo docker login --username AWS --password-stdin "$registry" &&
     sudo docker pull "$image"
   ```

   ```bash
   printf 'DEMO_IMAGE=%s\n' "$image" > .env
   rds_host='<RDS_ENDPOINT>'
   curl -fsSL https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem -o tls/rds-ca.pem
   chmod 0644 tls/rds-ca.pem

   mysql_demo() {
     sudo docker run --rm -it \
       --mount "type=bind,source=$PWD/tls/rds-ca.pem,target=/rds-ca.pem,readonly" \
       --mount "type=bind,source=$PWD/sql,target=/sql,readonly" \
       --entrypoint mysql mysql:8.4 -h "$rds_host" -P 3306 -u admin -p \
       --ssl-mode=VERIFY_IDENTITY --ssl-ca=/rds-ca.pem --database=stockflow "$@"
   }
   mysql_demo -e 'SELECT VERSION(), DATABASE();'
   mysql_demo -e 'SELECT COUNT(*) AS table_count FROM information_schema.tables WHERE table_schema = DATABASE();'
   ```

3. TLS 접속으로 MySQL `8.4.x`와 `stockflow`를 확인하고, **빈 DB(`table_count = 0`)에서만** 아래를 실행한다. 실패하면 실제 적용 상태를 먼저 조사한다.

   ```bash
   mysql_demo -e 'source /sql/schema.sql' &&
     mysql_demo -e 'source /sql/V001__common_constraints.sql' &&
     mysql_demo -e 'SHOW TABLES;'
   ```

   **RDS 콘솔**에서 `database-stockflow` 스냅샷을 생성하고 `사용 가능`을 확인한다. [RDS CA 번들 안내](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/UsingWithRDS.SSL.html)

### RDS 신뢰 저장소와 PortOne 전환

**EC2 SSH 터미널, `~/stockflow-demo`**에서 CA 번들을 Java가 읽는 PKCS12로 변환한다. 아래처럼 공개 CA만 담은 파일을 `0644`로 설치하고 읽기 전용으로 마운트하면 이미지의 UID/GID `10001:10001`이 읽을 수 있다. `changeit`은 공개 CA 저장소의 형식상 암호이며 DB 암호가 아니다.

```bash
sudo docker run --rm --user "$(id -u):$(id -g)" \
  --mount "type=bind,source=$PWD/tls,target=/tls" \
  --entrypoint /bin/bash "$image" -euc '
    work=$(mktemp -d)
    awk "/-----BEGIN CERTIFICATE-----/{n++} n{print > (\"$work/ca-\" n \".pem\")}" /tls/rds-ca.pem
    for cert in "$work"/ca-*.pem; do
      keytool -importcert -noprompt -alias "${cert##*/}" -file "$cert" \
        -keystore "$work/rds.p12" -storetype PKCS12 -storepass changeit >/dev/null
    done
    install -m 0644 "$work/rds.p12" /tls/rds.p12
  '
```

같은 위치에서 실행 JAR의 `PropertiesLauncher`로 `expand`와 `verify`를 실행한다. 관리자 암호는 프롬프트에서만 입력한다. 두 단계의 `PortOne schema phase completed` 출력이 완료 기준이다. `contract`는 20단계에 기록한 조건을 따른다.

```bash
sudo docker run --rm -it \
  --mount "type=bind,source=$PWD/tls/rds.p12,target=/tls/rds.p12,readonly" \
  --entrypoint /bin/bash "$image" -euc '
    export DB_URL="jdbc:mysql://$1:3306/stockflow?sslMode=VERIFY_IDENTITY&trustCertificateKeyStoreUrl=file:/tls/rds.p12&trustCertificateKeyStoreType=PKCS12&trustCertificateKeyStorePassword=changeit"
    export DB_USERNAME=admin
    IFS= read -rsp "RDS admin password: " DB_PASSWORD
    printf "\n"
    export DB_PASSWORD
    for phase in expand verify; do
      java -Dloader.main=com.stockflow.stockflow._core.config.PortOneSchema \
        -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher "$phase"
    done
  ' stockflow-schema "$rds_host"
```

### 앱 계정과 Compose 기동

1. **EC2에서 `mysql_demo`로 연 MySQL 프롬프트**에서 아래를 한 문장씩 실행한다. 생성된 암호는 승인된 비밀 저장 위치에 보관하고 출력은 증빙에서 제외한다. RDS 보안 그룹 제한을 함께 유지한다.

   ```sql
   CREATE USER 'stockflow_app'@'%' IDENTIFIED BY RANDOM PASSWORD REQUIRE SSL;
   GRANT SELECT, INSERT, UPDATE, DELETE ON stockflow.* TO 'stockflow_app'@'%';
   SHOW GRANTS FOR 'stockflow_app'@'%';
   ```

2. **EC2 SSH 터미널**에서 `test ! -e backend.env && install -m 0600 backend.env.example backend.env`로 새 환경 파일을 만든다. `nano backend.env`에서 `DB_URL`의 `<RDS_ENDPOINT>`, `DB_PASSWORD`, `APP_ORIGIN`의 `<ELASTIC_IPV4>`를 채운다. `JWT_SIGNING_KEY_BASE64`와 `EMAIL_VERIFICATION_KEY_BASE64`는 `openssl rand -base64 32`로 각각 별도 생성한다. Compose의 `format: raw`에서는 값을 따옴표로 감싸지 않는다. SMTP 예시 값은 기동 확인용이며 외부 연동값은 #89에서 설정한다.
3. `sudo docker compose config --quiet`로 설정을 확인한 후 기동한다. `demo`, `Started StockflowApplication`, DB 연결 성공, Redis `PONG`을 확인한다. 로그·증빙에 비밀값이나 접속 식별자를 남기지 않는다.

   ```bash
   sudo docker compose up -d redis &&
     sudo docker compose exec -T redis redis-cli PING
   sudo docker compose up -d --no-deps backend
   sudo docker compose logs --tail 100 backend
   sudo docker compose exec -T backend timeout 5 bash -c \
     'exec 3<>/dev/tcp/redis/6379 && printf "PING\r\n" >&3 && head -n 1 <&3'
   ```

### Nginx와 IP 인증서 적용

1. **EC2 SSH 터미널**에서 Nginx와 Certbot을 설치한다. Certbot Snap이 이미 있다면 설치를 반복하지 않고 버전 `5.4` 이상인지 확인한다. IP에는 실제 탄력적 IPv4를 입력한다.

   ```bash
   sudo apt update && sudo apt install -y nginx
   sudo snap install --classic certbot
   /snap/bin/certbot --version
   elastic_ip='<ELASTIC_IPV4>'
   sudo install -d -m 0755 /var/www/stockflow /var/www/acme/.well-known/acme-challenge
   sudo cp -a frontend/. /var/www/stockflow/
   sudo install -m 0644 nginx-logging.conf.example /etc/nginx/conf.d/00-stockflow-logging.conf
   if [ "$(readlink /etc/nginx/sites-enabled/default)" = /etc/nginx/sites-available/default ]; then
     sudo unlink /etc/nginx/sites-enabled/default
   fi
   sed "s/__DEMO_IPV4__/$elastic_ip/g" nginx-acme.conf.example |
     sudo tee /etc/nginx/conf.d/stockflow-acme.conf >/dev/null
   sudo nginx -t && sudo systemctl reload nginx
   ```

   시연 전용 서버의 Ubuntu 기본 사이트 링크만 비활성화한다. 별도 기본 사이트가 이미 구성된 경우 `nginx -t`가 실패하면 기존 설정과 충돌하는지 확인한 뒤 진행한다.

2. **AWS 콘솔**에서 EC2 보안 그룹의 TCP `80`을 공개한다. 검증 경로만 파일을 제공하고 일반 HTTP 요청은 `404`로 차단한다. **EC2 SSH 터미널**에서 시험 발급이 통과하면 신뢰 가능한 인증서를 발급한 후 HTTPS 설정을 설치한다.

   ```bash
   sudo /snap/bin/certbot certonly --dry-run --preferred-profile shortlived \
     --webroot -w /var/www/acme --ip-address "$elastic_ip" --cert-name stockflow-demo-ip &&
   sudo /snap/bin/certbot certonly --preferred-profile shortlived \
     --webroot -w /var/www/acme --ip-address "$elastic_ip" --cert-name stockflow-demo-ip

   sed "s/__DEMO_IPV4__/$elastic_ip/g" nginx.conf.example |
     sudo tee /etc/nginx/conf.d/stockflow-demo.conf >/dev/null
   sudo nginx -t && sudo systemctl reload nginx
   sudo install -d /etc/letsencrypt/renewal-hooks/deploy
   sed 's/\r$//' certbot-deploy-hook.sh |
     sudo tee /etc/letsencrypt/renewal-hooks/deploy/reload-stockflow-nginx >/dev/null
   sudo chmod 0755 /etc/letsencrypt/renewal-hooks/deploy/reload-stockflow-nginx
   sudo /snap/bin/certbot renew --cert-name stockflow-demo-ip --dry-run --run-deploy-hooks
   systemctl list-timers --all 'snap.certbot.renew.timer'
   ```

   `fullchain.pem` 발급, `nginx -t`, 모의 갱신, 예약 타이머를 확인한다. **AWS 콘솔**에서 TCP `443`을 추가한 뒤, 외부 PC에서 아래 기준으로 검증한다. [Certbot IP 인증서 안내](https://letsencrypt.org/2026/03/11/shorter-certs-certbot)

### HTTP 접근 정책과 검증

외부 PC에서 `curl.exe -sS -o NUL -w '%{http_code}\n' '<URL>'`로 상태를 확인한다. 리다이렉트를 따라가거나 TLS 검증을 끄지 않는다. ACME는 EC2의 `/var/www/acme/.well-known/acme-challenge/`에 만든 검증 파일을 HTTP로 요청해 본문까지 대조한다.

| 요청 | 기대 결과 | 기존 시연 환경 |
| --- | --- | --- |
| HTTP `/` | `404` | 검증 대기 |
| HTTP `/login` | `404` | 검증 대기 |
| HTTP `/api/auth/me` | `404` | 검증 대기 |
| HTTP `/.well-known/acme-challenge/<검증 파일>` | `200`, 지정한 파일 본문 | 30단계 확인 |
| HTTPS `/login` | `200`, 로그인 화면 | 32단계 확인 |
| HTTPS `/api/auth/me` (미인증) | `401` | 32단계 확인 |

### Nginx 로그

HTTP와 HTTPS는 `/var/log/nginx/stockflow-access.log`에 시각, 메서드, 처리된 경로(`$uri`), 프로토콜, 상태 코드, 응답 크기, 처리 시간을 기록한다. 전체 요청 줄, 쿼리, Referer, 쿠키, Authorization 및 요청 본문은 접근 로그 형식에서 제외한다. SPA 내부 리다이렉트가 발생하면 요청한 경로 대신 `/index.html`이 기록될 수 있다. [Nginx 접근 로그 형식](https://nginx.org/en/docs/http/ngx_http_log_module.html)

- **로컬 확인** · 격리된 Nginx에서 설정 검사, 일반 HTTP 차단, ACME 파일 응답, HTTPS 화면과 API 프록시가 통과했다. 백엔드 연결 실패로 `502`가 발생했을 때도 접근 로그에는 경로·상태·처리 시간이 남았고 가상 쿼리 및 인증 헤더 값은 남지 않았다.
- **남은 위험과 적용** · 같은 `502` 요청의 Nginx 오류 로그에는 가상 쿼리와 Referer 값이 남았다. 오류 로그의 열람·보존을 제한하고 공유 전 값을 가린다. 실제 AWS Nginx 예제 적용 및 재검증은 대기 중이다. 실제 OAuth를 열기 전 [#89](https://github.com/heebaek200/stockflow/issues/89)에서 오류 로그 노출을 처리하고 재검증한다.

### 검증 범위

| 항목 | 결과 |
| --- | --- |
| 승인된 초기·공통 SQL 및 PortOne 확장 이후 `demo` 기동 | `preview-3` 실행, PortOne `expand`·`verify` 성공 기록 확인 |
| 동일 HTTPS 주소의 화면 및 `/api` | 브라우저 화면 렌더링, `/login` 200, 미인증 `/api/auth/me` 401 |
| DB·Redis 접근 | EC2의 RDS TLS 연결, 앱 컨테이너의 Redis `+PONG`, 외부 `6379`·`8080` 접속 실패, RDS `3306` 소스가 `ec2-rds-1`로 제한됨 |
| 인증서 운영 | 예약 타이머, 모의 갱신 및 Nginx 재로드 성공 |

### 외부 연동 제약

- Google 웹 OAuth는 공개 IP 주소를 콜백 호스트로 허용하지 않는다. 현재 탄력적 IPv4의 TLS 인증서는 HTTPS만 보장한다. Google 연동 시 사용 권한이 있는 도메인 또는 서브도메인에 HTTPS를 적용하고 `APP_ORIGIN`과 일치하는 `/api/auth/social/google/callback`을 등록한다. 도메인 연결, DNS와 콜백 등록은 [#89](https://github.com/heebaek200/stockflow/issues/89)에서 진행한다. [Google 리디렉션 URI 검증 규칙](https://developers.google.com/identity/protocols/oauth2/web-server#uri-validation)
- 네이버는 등록한 서비스 URL 및 콜백과 실제 요청의 일치를 검증한다. 현재 IP 주소의 허용 여부는 미검증으로 두고 #89에서 별도 확인한다. SMTP 실발송도 #89의 검증 범위다. [네이버 로그인 개발 가이드](https://developers.naver.com/docs/login/devguide)

### 배포 버전 기록

정식 이미지는 미커밋 변경이 없는 소스에서 빌드한다. 백엔드와 프런트엔드의 기준 커밋을 각각 기록하고, ECR의 전체 이미지 인덱스 다이제스트를 EC2 다운로드 결과와 대조한다. 자동 배포에서 같은 기록을 남기는 작업은 [#84](https://github.com/heebaek200/stockflow/issues/84)에서 다룬다.

| 배포 일시(KST) | 백엔드 기준 Git SHA | 작업 트리 상태 | ECR 태그 | 이미지 인덱스 다이제스트 | 프런트엔드 기준 Git SHA | 검증 결과 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-12-07 11:07 기동 확인 | `0f674bf71752730f37ac1a28c9b876bab130d100` | 검증기 수정과 Dockerfile 미커밋 | `0f674bf71752730f37ac1a28c9b876bab130d100-preview-3` | `sha256:aa1dfb32cf872bc227…` (캡처에 보이는 접두사) | 당시 미기록 | 26~35단계 참조 |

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

<a id="portone-jar"></a>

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

<a id="rds-check-validation"></a>

### RDS CHECK 제약 검증 실패

- **증상과 근거** · DB 연결 성공 후 `CommonSchema`에서 `Unsupported schema expression`이 발생했다. `information_schema.check_constraints`에서 `_latin1` 문자열 표기가 있는 제약 16개를 확인했다. 첫 실패 제약인 `chk_owner_signup_method_code`의 허용값은 V001과 같았고, 기존 검증기는 해당 접두사를 처리하지 못했다.
- **조치** · [스키마 검증기](https://github.com/heebaek200/stockflow/blob/be10be6b33e6c85bda163deaabcbd7bf16e4d218/src/main/java/com/stockflow/stockflow/_core/config/CommonSchema.java)가 `_latin1`로 표시된 ASCII 업무 코드를 비교할 수 있도록 수정했다. 기존 RDS 스키마와 `demo` 검증을 유지한다.
- **검증 결과** · [표현식 회귀 테스트](https://github.com/heebaek200/stockflow/blob/be10be6b33e6c85bda163deaabcbd7bf16e4d218/src/test/java/com/stockflow/stockflow/_core/config/CommonSchemaExpressionTests.java)에서 동일한 코드의 두 표기 형식은 통과하고, 값이 달라지거나 지원 범위 밖의 리터럴이면 실패하는 것을 확인했다. 로컬 테스트 6개, 격리된 MySQL 8.4 스키마 테스트 15개, `bootJar`가 통과했다.
- **EC2 재검증 완료** · 기존 RDS 스키마를 유지한 상태에서 `preview-3`가 `demo` 프로파일로 기동했고, 미인증 `/api/auth/me`가 `401`을 반환했다.
