# #130 공통 수동 테스트 환경 DB 접속 구성

- 관련 이슈: [#130](https://github.com/heebaek200/stockflow/issues/130)
- 선행 작업: [#83](issue-83-aws-demo-first-deploy.md) · [#84](issue-84-aws-demo-cicd.md) · [#89](issue-89-demo-email-social-login.md)
- 조원용 매뉴얼: [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)

## 목적

배포된 데모 환경을 최종 시연 전까지 공통 수동 테스트 환경으로 임시 전환하고, 조원들이 MySQL Workbench를 통해 데이터베이스에 접근할 수 있도록 구성한다.

기존 RDS 비공개 접근 정책을 유지하며, EC2를 경유한 SSH 터널링 방식으로 접속한다.

## 구성 방침

| 항목 | 구성 |
|---|---|
| AWS 리전 | ap-southeast-2 (시드니) |
| EC2 | stockflow-server-1 |
| RDS | database-stockflow |
| 데이터베이스 | stockflow |
| DB 접속 도구 | MySQL Workbench |
| 접속 방식 | Standard TCP/IP over SSH |
| SSH 계정 | stockflow_qa_01 ~ stockflow_qa_05 |
| MySQL 계정 | stockflow_qa_01 ~ stockflow_qa_05 |
| MySQL 권한 | SELECT, INSERT, UPDATE, DELETE |
| MySQL TLS | 필수 |
| RDS 퍼블릭 액세스 | 비활성화 유지 |
| 비밀번호 보관 | Bitwarden |
| 비밀번호 전달 | Bitwarden Send 또는 현장 직접 전달 |

## 01. 기존 AWS 환경 및 보안 설정 확인

2026-12-10, 테스트 계정 생성 및 SSH 접근 정책 구성에 앞서 기존 시연 환경의 상태를 확인했다.

### AWS 환경 확인

| 확인 항목 | 확인 결과 |
|---|---|
| AWS 리전 | ap-southeast-2 (시드니) |
| EC2 인스턴스 | stockflow-server-1 |
| EC2 상태 | 정상 |
| EC2 보안 그룹 | 기존 접근 정책 유지 |
| RDS 인스턴스 | database-stockflow |
| RDS 상태 | 정상 |
| RDS 퍼블릭 액세스 | 비활성화 |
| RDS 3306 인바운드 | 지정된 EC2 보안 그룹으로 제한 |
| SSM 관리형 노드 | Online |
| 데모 HTTPS | 정상 응답 |

기존 RDS 보안 그룹은 변경하지 않는다. 조원들의 DB 접속은 EC2를 경유하므로 기존 RDS 접근 정책을 그대로 활용할 수 있다.

### SSH 설정 확인

EC2의 기존 관리자 계정으로 접속하여 SSH 서버의 동작 상태, 설정 문법 및 유효 설정을 확인했다.

추가 설정 파일과 조건부 접근 정책의 존재 여부를 다음 명령으로 확인했다.

```bash
sudo ls -l /etc/ssh/sshd_config.d/

sudo grep -nHE '^[[:space:]]*(Include|Match|AllowUsers|DenyUsers|AllowGroups|DenyGroups)[[:space:]]' \
    /etc/ssh/sshd_config \
    /etc/ssh/sshd_config.d/*.conf
```

실행 결과:

```text
total 4
-rw-r--r-- 1 root root 26 Dec  3 10:24 60-cloudimg-settings.conf
/etc/ssh/sshd_config:12:Include /etc/ssh/sshd_config.d/*.conf
```

- 기존 추가 설정 파일은 `60-cloudimg-settings.conf` 한 개다.
- 조회 대상 설정 파일에서 기존 `Match`, `AllowUsers`, `DenyUsers`, `AllowGroups`, `DenyGroups` 지시문은 발견되지 않았다.
- 기본 설정 파일에서 `sshd_config.d/*.conf`를 포함하고 있다.

따라서 조원용 SSH 접근 정책은 별도의 설정 파일로 분리하는 방향으로 진행한다. 기존 관리자 계정과 기본 SSH 설정은 유지하며, 추가 설정의 적용 순서와 사용자별 유효 설정은 정책 구성 단계에서 검증한다.

### 테스트 계정 사전 확인

생성 예정인 `stockflow_qa_01` ~ `stockflow_qa_05` 계정의 존재 여부를 Linux 및 MySQL에서 확인했다.

- Linux 계정명 충돌 없음
- MySQL 계정명 충돌 없음
- 기존 MySQL 관리자 접속 및 TLS 암호화 연결 정상

### 확인 결과

기존 시연 환경을 변경하지 않고 사전 점검을 완료했다. 후속 테스트 계정 생성 및 SSH 터널링 전용 접근 정책 구성을 진행할 수 있는 상태임을 확인했다.

## 02. Bitwarden 초기 설정 및 비밀번호 보관 준비

조원별 MySQL 계정의 비밀번호를 안전하게 보관하고 전달하기 위해 Bitwarden을 사용한다.

별도의 유료 플랜 및 Organization을 구성하지 않고 인프라 담당자의 개인 Vault를 사용한다.

### 초기 설정 절차

1. [Bitwarden Web Vault](https://vault.bitwarden.com/)에 접속한다.
2. 계정을 생성하고 이메일 인증을 완료한다.
3. 2단계 인증을 설정하고 복구 코드를 별도로 보관한다.
4. `Stockflow - Demo QA` 폴더를 생성한다.

### 계정 정보 관리 방침

- MySQL 테스트 계정별로 Login 유형의 항목을 생성한다.
- 항목명과 사용자명은 MySQL 계정명과 동일하게 설정한다.
- MySQL에서 생성한 임의 비밀번호를 저장한다.
- Notes 항목에 사용 목적과 조원 배정 정보를 기록한다.
- 조원에게 비밀번호를 전달할 때는 Bitwarden Send를 활용한다.
- 테스트 종료 후 DB 접근 권한을 회수하고 관련 비밀번호를 정리한다.

### 참고 자료

- [Bitwarden 계정 생성](https://bitwarden.com/help/create-bitwarden-account/)
- [Bitwarden Web Vault 사용 방법](https://bitwarden.com/help/getting-started-webvault/)
- [Bitwarden Send](https://bitwarden.com/products/send/)

## 03. MySQL 테스트 계정 생성 및 권한 검증

기존 RDS 관리자 커넥션을 이용하여 조원용 계정 4개와 예비 계정 1개를 생성한다.

### 계정 구성

| 계정명 | 용도 |
|---|---|
| stockflow_qa_01 | 조원용 |
| stockflow_qa_02 | 조원용 |
| stockflow_qa_03 | 조원용 |
| stockflow_qa_04 | 조원용 |
| stockflow_qa_05 | 예비용 |

기존 RDS 보안 그룹 및 퍼블릭 액세스 설정은 변경하지 않는다.

### 계정 생성 및 권한 부여

다음 SQL을 계정별로 실행한다.

```sql
CREATE USER 'stockflow_qa_01'@'%'
IDENTIFIED BY RANDOM PASSWORD REQUIRE SSL;

GRANT SELECT, INSERT, UPDATE, DELETE
ON stockflow.* TO 'stockflow_qa_01'@'%';
```

계정 생성 시 MySQL에서 반환한 임의 비밀번호를 Bitwarden의 `Stockflow - Demo QA` 폴더에 저장한다.

비밀번호를 분실한 경우 다음 명령으로 재발급할 수 있다.

```sql
ALTER USER 'stockflow_qa_01'@'%'
IDENTIFIED BY RANDOM PASSWORD;
```

DDL 및 권한 관리 권한은 부여하지 않는다.

### 계정 및 권한 확인

```sql
SELECT user
     , host
     , plugin
     , ssl_type
     , account_locked
  FROM mysql.user
 WHERE user IN (
           'stockflow_qa_01'
         , 'stockflow_qa_02'
         , 'stockflow_qa_03'
         , 'stockflow_qa_04'
         , 'stockflow_qa_05'
       )
 ORDER BY user
        , host;

SHOW GRANTS FOR 'stockflow_qa_01'@'%';
SHOW GRANTS FOR 'stockflow_qa_02'@'%';
SHOW GRANTS FOR 'stockflow_qa_03'@'%';
SHOW GRANTS FOR 'stockflow_qa_04'@'%';
SHOW GRANTS FOR 'stockflow_qa_05'@'%';
```

### 접속 확인

기존 MySQL Workbench 관리자 커넥션을 복제한다. 기존 관리자 SSH 접속 설정 및 SSL 설정을 유지하고 MySQL 사용자명과 비밀번호만 테스트 계정으로 변경한다.

접속 후 다음 SQL을 실행한다.

```sql
SELECT CURRENT_USER()
     , DATABASE();

SHOW SESSION STATUS LIKE 'Ssl_cipher';

SHOW GRANTS;

SHOW TABLES;

SELECT COUNT(*) FROM stockflow.owner;
```

### 검증 결과

예비 계정의 접속·TLS·권한과 CRUD 동작은 [자체 검증](#06-자체-접속-테스트-및-기존-환경-영향-검증)을 참고한다. 조원용 계정의 부여 권한, TLS 요구 조건과 실제 접속은 [조원별 검증](#07-조원별-검증)에서 확인한다.

### 참고 자료

- [MySQL 8.4 - CREATE USER](https://dev.mysql.com/doc/refman/8.4/en/create-user.html)
- [MySQL 8.4 - Adding Accounts, Assigning Privileges, and Dropping Accounts](https://dev.mysql.com/doc/refman/8.4/en/creating-accounts.html)
- [MySQL 8.4 - SHOW GRANTS](https://dev.mysql.com/doc/refman/8.4/en/show-grants.html)

## 04. Linux SSH 계정 사전 생성

조원별 SSH 공개 키 인증과 터널링 전용 접근 정책을 적용하기 위해 EC2에 Linux 계정을 생성한다.

MySQL 계정과 동일한 계정명을 사용하며, 모든 Linux 테스트 계정은 `stockflow_qa` 그룹에 소속시킨다.

### 사용자 그룹 및 계정 생성

기존 EC2 관리자 계정으로 SSH 접속하여 다음 명령을 실행한다.

계정 및 그룹의 이름이 기존 환경과 충돌하지 않는지 먼저 확인한다.

```bash
getent group stockflow_qa

for n in 01 02 03 04 05; do
    account="stockflow_qa_${n}"

    if id "$account" >/dev/null 2>&1; then
        echo "$account: EXISTS"
    else
        echo "$account: NOT FOUND"
    fi
done
```

전용 사용자 그룹을 생성한다.

```bash
sudo groupadd stockflow_qa
```

조원용 계정 4개와 예비 계정 1개를 생성한다.

```bash
(
    set -e

    for n in 01 02 03 04 05; do
        account="stockflow_qa_${n}"

        sudo useradd \
            --create-home \
            --home-dir "/home/$account" \
            --gid stockflow_qa \
            --shell /usr/sbin/nologin \
            "$account"

        sudo chmod 700 "/home/$account"

        echo "$account: CREATED"
    done
)
```

Linux 계정의 비밀번호는 설정하지 않는다. 관리자 및 Docker 관련 권한 그룹에도 추가하지 않는다.

### SSH 디렉터리 생성

추후 전달받을 공개 키를 등록하기 위해 계정별 `.ssh` 디렉터리를 생성한다.

```bash
(
    set -e

    for n in 01 02 03 04 05; do
        account="stockflow_qa_${n}"

        sudo install -d \
            -m 700 \
            -o "$account" \
            -g stockflow_qa \
            "/home/$account/.ssh"

        echo "$account: SSH DIRECTORY READY"
    done
)
```

`authorized_keys` 파일은 조원으로부터 공개 키를 전달받은 시점에 생성한다. SSH 제한 정책이 구성되고 검증되기 전에는 조원의 공개 키를 등록하지 않는다.

### 계정 설정 검증

```bash
for n in 01 02 03 04 05; do
    id "stockflow_qa_${n}"
    sudo passwd -S "stockflow_qa_${n}"
done

getent passwd \
    stockflow_qa_01 \
    stockflow_qa_02 \
    stockflow_qa_03 \
    stockflow_qa_04 \
    stockflow_qa_05 | cut -d: -f1,6,7

sudo stat -c '%a %U:%G %n' \
    /home/stockflow_qa_*/ \
    /home/stockflow_qa_*/.ssh/
```

### 검증 결과

예비 계정은 공개 키로 인증에 성공했다. 조원용 계정의 소속 그룹, 홈 디렉터리 소유권 및 권한은 계정별 공개 키 등록 전에 확인한다.

### 참고 자료

- [Ubuntu 24.04 - useradd](https://manpages.ubuntu.com/manpages/noble/man8/useradd.8.html)
- [Ubuntu 24.04 - sshd_config](https://manpages.ubuntu.com/manpages/noble/man5/sshd_config.5.html)

## 05. SSH 터널링 전용 접근 정책 구성

`stockflow_qa` 그룹에 속한 사용자가 지정된 RDS의 MySQL 포트로만 SSH 터널링할 수 있도록 제한한다.

기존 관리자 계정 및 SSH 기본 설정은 유지한다.

### 기존 관리자 설정 저장

설정 파일을 작성하기 전에 같은 관리자 세션에서 기준 설정을 저장한다.

```bash
baseline=$(mktemp /tmp/stockflow-ssh-baseline.XXXXXX)

sudo sshd -T \
    -C user=ubuntu,host=localhost,addr=127.0.0.1 \
    > "$baseline"
```

### SSH 제한 정책 파일 생성

EC2 관리자 SSH 터미널에서 다음 파일을 생성한다.

```bash
sudo nano /etc/ssh/sshd_config.d/90-stockflow-qa.conf
```

설정 내용은 다음과 같다. `<RDS_ENDPOINT>`는 실제 시연 환경의 RDS 엔드포인트로 교체한다.

```text
# Stockflow 공통 수동 테스트용 SSH 접근 정책
Match Group stockflow_qa

    # 공개 키 인증만 허용
    AuthenticationMethods publickey
    PubkeyAuthentication yes
    PasswordAuthentication no
    KbdInteractiveAuthentication no

    # RDS MySQL에 대한 로컬 TCP 포워딩만 허용
    DisableForwarding no
    AllowTcpForwarding local
    PermitOpen <RDS_ENDPOINT>:3306
    PermitListen none

    # 셸, 명령어 실행, SFTP 세션 차단
    MaxSessions 0
    PermitTTY no

    # 기타 포워딩 및 사용자 초기화 스크립트 차단
    AllowStreamLocalForwarding no
    AllowAgentForwarding no
    X11Forwarding no
    PermitTunnel no
    PermitUserRC no
```

```bash
sudo chown root:root /etc/ssh/sshd_config.d/90-stockflow-qa.conf
sudo chmod 644 /etc/ssh/sshd_config.d/90-stockflow-qa.conf
```

`MaxSessions 0`은 셸, 명령어 실행 및 SFTP 세션을 차단하면서 포트 포워딩을 허용한다. `PermitOpen`은 TCP 포워딩 목적지를 지정된 RDS의 3306 포트로 제한한다.

### 설정 검증

설정 파일 작성 후 문법을 검증한다.

```bash
sudo sshd -t
```

QA 계정별 유효 설정을 확인한다.

```bash
for n in 01 02 03 04 05; do
    account="stockflow_qa_${n}"

    echo "=== $account ==="

    sudo sshd -T \
        -C "user=$account,host=localhost,addr=127.0.0.1" \
        | grep -E '^(authenticationmethods|allowtcpforwarding|permitopen|maxsessions) '
done
```

관리자 계정의 유효 설정이 변경되지 않았는지 비교한다.

```bash
sudo sshd -T \
    -C user=ubuntu,host=localhost,addr=127.0.0.1 \
    | diff -u "$baseline" -
```

차이가 없고 QA 계정별 제한 정책이 정상적으로 적용된 경우에만 SSH 서비스를 재로드한다.

### 설정 반영

```bash
sudo sshd -t && sudo systemctl reload ssh.service

systemctl is-active ssh.service
```

기존 관리자 SSH 연결을 유지한 상태에서 별도의 터미널을 열어 관리자 신규 접속이 가능한지 확인한다.

검증 완료 후 임시 파일을 삭제한다.

```bash
rm -- "$baseline"
```

### 원상 복구

설정 반영 이후 문제가 발생하면 기존 관리자 SSH 연결을 유지한다. QA 계정에 공개 키를 이미 등록했다면 [접근 회수 절차](#08-테스트-종료-후-접근-회수)의 SSH 키 회수와 QA SSH 연결 종료를 먼저 수행하고, QA 계정의 신규 공개 키 인증이 차단됐는지 확인한다. 그 후 추가한 설정 파일을 제거하고 서비스를 재로드한다. 재로드 후 별도 터미널에서 관리자 신규 접속을 확인한다.

```bash
sudo rm /etc/ssh/sshd_config.d/90-stockflow-qa.conf

sudo sshd -t && sudo systemctl reload ssh.service
```

### 검증 결과

예비 계정의 정책 적용과 포워딩 제한은 06절에서 검증했다. 조원용 계정의 유효 설정은 공개 키 등록 전에 다시 확인한다.

### 참고 자료

- [Ubuntu 24.04 - sshd_config](https://manpages.ubuntu.com/manpages/noble/man5/sshd_config.5.html)
- [Ubuntu 24.04 - sshd](https://manpages.ubuntu.com/manpages/noble/man8/sshd.8.html)

## 06. 자체 접속 테스트 및 기존 환경 영향 검증

예비 계정 `stockflow_qa_05`를 이용하여 조원용 SSH 터널링 환경의 실제 동작을 검증한다.

조원용 Wiki의 [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)에 따라 SSH 키 생성부터 MySQL Workbench 접속까지 수행하고, 허용된 데이터베이스 접근 범위와 SSH 제한 정책을 검증한다.

### 검증 환경

| 항목 | 구성 |
|---|---|
| SSH 계정 | stockflow_qa_05 |
| MySQL 계정 | stockflow_qa_05 |
| 데이터베이스 | stockflow |
| 접속 도구 | MySQL Workbench |
| 접속 방식 | Standard TCP/IP over SSH |
| SSH 키 알고리즘 | RSA 3072비트 |
| SSH 키 형식 | PEM |
| SSH 키 passphrase | 미설정 |
| MySQL SSL | Require and Verify CA |
| AWS 보안 그룹 | 기존 설정 유지 |

### 06-1. 검증용 SSH 키 생성

로컬 PowerShell에서 검증용 SSH 키를 생성한다.

```powershell
$key = "$HOME\.ssh\stockflow_qa_05_verify"

ssh-keygen -t rsa -b 3072 -m PEM `
    -f $key `
    -C "stockflow-qa-05-verification"
```

Passphrase 입력을 요구하면 아무것도 입력하지 않고 Enter를 두 번 누른다.

생성된 공개 키의 내용과 지문을 확인한다.

```powershell
Get-Content "$key.pub"
ssh-keygen -lf "$key.pub"
```

최초 검증에서는 passphrase를 설정했으나 MySQL Workbench의 SSH 인증 과정에서 문제가 발생했다. Passphrase 제거 후 정상 접속을 확인했으며, 재현 절차에는 수정된 방침을 반영한다.

상세 내용은 트러블슈팅의 「MySQL Workbench의 SSH 개인 키 인증 실패」를 참고한다.

### 06-2. 검증용 공개 키 등록

EC2 관리자 SSH 터미널에서 다음 명령을 실행한다.

```bash
(
    set -e

    account="stockflow_qa_05"
    target="/home/$account/.ssh/authorized_keys"

    # 기존 공개 키 덮어쓰기 방지
    sudo test ! -e "$target"

    # 공개 키를 임시 파일에 저장
    temp_key=$(mktemp)
    trap 'rm -f -- "$temp_key"' EXIT

    read -r -p "SSH public key: " public_key
    printf '%s\n' "$public_key" > "$temp_key"

    # 공개 키 형식 및 지문 확인
    ssh-keygen -lf "$temp_key"

    # 공개 키 등록
    sudo install \
        -m 600 \
        -o "$account" \
        -g stockflow_qa \
        "$temp_key" \
        "$target"
)
```

`SSH public key:`가 표시되면 로컬 PC에서 생성한 공개 키 전체를 입력한다.

### 06-3. 공개 키 등록 상태 확인

```bash
sudo stat -c '%a %U:%G %n' \
    /home/stockflow_qa_05/.ssh/authorized_keys

sudo ssh-keygen -lf \
    /home/stockflow_qa_05/.ssh/authorized_keys
```

다음 항목을 확인한다.

- 파일 소유자: `stockflow_qa_05:stockflow_qa`
- 파일 권한: `600`
- 로컬 공개 키와 EC2 등록 공개 키의 SHA256 지문 일치

공개 키 등록 이후 SSH 서비스 재로드는 필요하지 않다.

### 06-4. MySQL Workbench 접속 검증

조원용 Wiki에 따라 검증용 커넥션을 생성한다.

| 설정 항목 | 입력값 |
|---|---|
| Connection Name | Stockflow - QA Verification |
| Connection Method | Standard TCP/IP over SSH |
| SSH Hostname | EC2 주소:22 |
| SSH Username | stockflow_qa_05 |
| SSH Password | 미입력 |
| SSH Key File | stockflow_qa_05_verify 개인 키 경로 |
| MySQL Hostname | RDS 엔드포인트 |
| MySQL Server Port | 3306 |
| Username | stockflow_qa_05 |
| Password | Bitwarden에 보관한 비밀번호 |
| Default Schema | stockflow |
| Use SSL | Require and Verify CA |
| SSL CA File | ap-southeast-2-bundle.pem |

최초 접속 과정에서 SSH 인증 실패가 발생했다.

원인 조사 과정에서 SSH 제한 정책 파일이 존재하지 않는 문제를 발견하여 설정 파일을 재작성하고 SSH 서비스에 반영했다.

이후 검증용 SSH 개인 키의 passphrase를 제거하여 MySQL Workbench 접속에 성공했다.

상세 내용은 다음 트러블슈팅 항목을 참고한다.

- SSH 제한 정책 파일 누락
- MySQL Workbench의 SSH 개인 키 인증 실패

2026-12-10, MySQL Workbench의 내장 SSH 터널링을 이용한 RDS 접속에 성공했다.

### 06-5. MySQL 인증 및 권한 검증

검증용 MySQL Workbench 커넥션에서 다음 SQL을 실행한다.

```sql
SELECT CURRENT_USER()
     , DATABASE();

SHOW SESSION STATUS LIKE 'Ssl_cipher';

SHOW GRANTS;
```

실행 결과:

```text
CURRENT_USER(): stockflow_qa_05@%
Ssl_cipher: TLS_AES_256_GCM_SHA384
```

부여된 권한은 다음과 같다.

```sql
GRANT USAGE ON *.* TO `stockflow_qa_05`@`%`;

GRANT SELECT, INSERT, UPDATE, DELETE
ON `stockflow`.* TO `stockflow_qa_05`@`%`;
```

QA 계정의 인증, TLS 암호화 연결 및 CRUD 권한 부여가 정상임을 확인했다。

DDL 및 권한 관리 권한은 부여되지 않았다.

기본 스키마 선택 여부는 별도로 확인한다.

### 06-6. CRUD 동작 검증

기존 업무 데이터에 영향을 주지 않도록 `owner` 테이블에 검증용 레코드를 생성하고, 동일한 트랜잭션에서 조회·수정·삭제를 수행한다.

검증용 MySQL Workbench 커넥션에서 다음 SQL을 실행한다.

```sql
START TRANSACTION;

-- 기존 계정과 충돌하지 않는 이메일 생성
SET @qa_email = CONCAT('qa130-', UUID(), '@example.test');

-- 검증용 레코드 등록
INSERT INTO stockflow.owner (
    email
  , signup_method
  , password_hash
  , display_name
  , created_at
  , updated_at
) VALUES (
    @qa_email
  , 'GOOGLE'
  , NULL
  , 'QA 권한 검증'
  , NOW(6)
  , NOW(6)
);

SET @qa_id = LAST_INSERT_ID();

-- 등록 결과 조회
SELECT id
     , email
     , display_name
  FROM stockflow.owner
 WHERE id = @qa_id
   AND email = @qa_email;

-- 검증용 레코드 수정
UPDATE stockflow.owner
   SET display_name = 'QA 권한 검증 - 수정'
     , updated_at = NOW(6)
 WHERE id = @qa_id
   AND email = @qa_email;

SELECT ROW_COUNT() AS updated_count;

-- 수정 결과 조회
SELECT id
     , display_name
  FROM stockflow.owner
 WHERE id = @qa_id
   AND email = @qa_email;

-- 검증용 레코드 삭제
DELETE
  FROM stockflow.owner
 WHERE id = @qa_id
   AND email = @qa_email;

SELECT ROW_COUNT() AS deleted_count;

-- 삭제 결과 확인
SELECT COUNT(*) AS remaining_count
  FROM stockflow.owner
 WHERE id = @qa_id
   AND email = @qa_email;

ROLLBACK;
```

모든 SQL은 동일한 세션에서 실행한다. 실행 중 오류가 발생하면 후속 SQL을 중단하고 `ROLLBACK`을 실행한다.

트랜잭션을 롤백하므로 검증용 데이터는 영구적으로 저장되지 않는다. 단, AUTO_INCREMENT 번호는 소비될 수 있다.

### 06-7. DDL 실행 차단 검증

CRUD 검증 트랜잭션이 종료된 이후 다음 SQL을 실행한다.

```sql
CREATE TABLE stockflow.qa130_privilege_probe (
    id BIGINT NOT NULL PRIMARY KEY
);
```

기대 결과:

```text
Error Code: 1142.
CREATE command denied to user ...
```

테이블이 생성된다면 권한 설정을 재점검하고, 관리자 계정으로 해당 검증용 테이블만 제거한다.

기존 업무 테이블을 대상으로 ALTER, DROP, TRUNCATE 등의 명령은 실행하지 않는다. 해당 권한의 미부여 여부는 `SHOW GRANTS` 결과로 확인한다.

### 06-8. SSH 명령어 및 셸 접근 차단 검증

로컬 PowerShell에서 검증용 SSH 개인 키를 사용한다.

```powershell
$key = "$HOME\.ssh\stockflow_qa_05_verify"
$ec2Host = Read-Host "EC2 접속 주소"
$qaHost = "stockflow_qa_05@$ec2Host"
```

원격 명령어 실행을 시도한다.

```powershell
ssh -i $key -o IdentitiesOnly=yes $qaHost whoami
```

일반적인 SSH 셸 접속도 시도한다.

```powershell
ssh -i $key -o IdentitiesOnly=yes $qaHost
```

공개 키 인증 이후 SSH 세션 생성이 거절되어야 한다.

### 06-9. SFTP 접근 차단 검증

```powershell
sftp -i $key -o IdentitiesOnly=yes $qaHost
```

SFTP 세션 생성이 거절되어야 하며, `sftp>` 프롬프트가 표시되어서는 안 된다.

### 06-10. 허용되지 않은 TCP 포워딩 차단 검증

지정된 RDS 이외의 목적지에 접근할 수 없는지 확인한다.

```powershell
# Redis 접근 시도
ssh -i $key -o IdentitiesOnly=yes `
    -W 127.0.0.1:6379 $qaHost

# Spring Boot 백엔드 접근 시도
ssh -i $key -o IdentitiesOnly=yes `
    -W 127.0.0.1:8080 $qaHost
```

기대 결과:

```text
channel 0: open failed: administratively prohibited: open failed
stdio forwarding failed
```

`administratively prohibited` 메시지를 통해 SSH 접근 정책에 의해 포워딩이 차단되었음을 확인한다.

단순한 연결 거절(Connection refused)이나 공개 키 인증 실패는 포워딩 제한 정책이 정상적으로 동작했다는 근거로 사용하지 않는다.

### 06-11. 기존 환경 영향 검증

다음 항목을 확인한다.

- 기존 관리자 `ubuntu` 계정의 SSH 신규 접속
- 기존 관리자용 MySQL Workbench 커넥션 접속
- 데모 HTTPS 응답
- SSM 관리형 노드 Online 상태

로컬 PowerShell에서 데모 HTTPS 응답을 확인한다.

```powershell
$origin = Read-Host "시연 환경 HTTPS 주소"

curl.exe -sS -o NUL `
    -w "/login: %{http_code}\n" `
    "$origin/login"

curl.exe -sS -o NUL `
    -w "/api/auth/me: %{http_code} %{content_type}\n" `
    "$origin/api/auth/me"
```

기대 결과:

```text
/login: 200
/api/auth/me: 401 application/json
```

자체 검증에서는 별도의 CI/CD 배포를 수행하지 않았다. SSH 제한 정책 적용 이후의 데모 배포 워크플로 결과 확인은 대기 상태다.

### 06-12. 검증 환경 정리

모든 검증이 완료되면 검증용 Workbench 연결 및 SSH 연결을 종료한다.

EC2 관리자 SSH 터미널에서 제거 대상 공개 키의 지문을 확인한다.

```bash
sudo ssh-keygen -lf \
    /home/stockflow_qa_05/.ssh/authorized_keys
```

검증용 공개 키만 등록되어 있음을 확인한 후 제거한다.

```bash
sudo rm /home/stockflow_qa_05/.ssh/authorized_keys

sudo test ! -e /home/stockflow_qa_05/.ssh/authorized_keys \
    && echo "Verification key removed"
```

로컬 PowerShell에서 동일한 개인 키를 사용한 신규 SSH 인증이 실패하는지 확인한다.

```powershell
ssh -i $key -o IdentitiesOnly=yes $qaHost
```

기대 결과:

```text
Permission denied (publickey).
```

검증용 Workbench 커넥션과 로컬 SSH 키를 제거한다.

```powershell
Remove-Item -LiteralPath $key, "$key.pub"
```

예비 Linux 계정 및 MySQL 계정은 삭제하지 않는다. Bitwarden에 보관한 MySQL 비밀번호도 유지한다.

### 검증 결과

| 검증 항목 | 기대 결과 | 실제 결과 |
|---|---|---|
| SSH 공개 키 등록 | 성공 | 성공 |
| 공개 키 지문 일치 | 일치 | 일치 |
| SSH 제한 정책 유효 설정 | 정상 | 정상 |
| SSH 공개 키 인증 | 성공 | 성공 |
| MySQL Workbench 접속 | 성공 | 성공 |
| MySQL TLS 암호화 | 활성화 | TLS_AES_256_GCM_SHA384 |
| MySQL 인증 계정 | stockflow_qa_05@% | 일치 |
| CRUD 권한 부여 | 허용 | 정상 |
| DDL 및 권한 관리 권한 | 미부여 | 정상 |
| 기본 스키마 | stockflow | stockflow |
| SELECT 동작 | 성공 | 성공 |
| INSERT 동작 | 성공 | 성공 |
| UPDATE 동작 | 성공 | 성공 |
| DELETE 동작 | 성공 | 성공 |
| DDL 실행 | 차단 | 차단 |
| SSH 명령어 실행 | 차단 | 차단 |
| SSH 셸 접근 | 차단 | 차단 |
| SFTP 접근 | 차단 | 차단 |
| Redis TCP 포워딩 | 차단 | 차단 |
| 백엔드 TCP 포워딩 | 차단 | 차단 |
| 기존 관리자 SSH | 정상 | 정상 |
| 기존 관리자 DB 접속 | 정상 | 정상 |
| 데모 HTTPS | 정상 | 정상 |
| SSM 관리형 노드 | Online | Online |
| 검증용 공개 키 제거 | 성공 | 성공 |
| 공개 키 제거 후 신규 인증 | 차단 | 차단 |
| 검증용 로컬 환경 정리 | 완료 | 완료 |

### 후속 조치

조원용 Wiki에 자체 검증에 성공한 SSH 키 설정을 반영했다.

공통 수동 테스트 전용 SSH 키는 RSA 3072비트 PEM 형식을 사용하고 passphrase를 설정하지 않는다. 개인 키는 각자의 PC에만 보관하며, 테스트 종료 후 SSH 접근 권한을 회수한다.

### 참고 자료

- [MySQL Workbench - Standard TCP/IP over SSH](https://dev.mysql.com/doc/workbench/en/wb-mysql-connections-methods-ssh.html)
- [MySQL Bug #97838](https://bugs.mysql.com/bug.php?id=97838)
- [Ubuntu 24.04 - sshd_config](https://manpages.ubuntu.com/manpages/noble/man5/sshd_config.5.html)







## 07. 조원별 검증

예비 계정의 자체 검증은 조원별 검증 결과에 포함하지 않는다. 인프라 담당자는 [공개 키 등록](issue-130-ssh-key-registration.md)과 [비밀번호 전달](issue-130-password-delivery.md)을 마친 뒤, 조원이 허용된 네트워크에서 Workbench로 본인 계정에 접속해 TLS와 지정 테스트 데이터의 CRUD를 확인하면 결과를 기록한다. DB 관리자는 각 조원용 계정의 `REQUIRE SSL`과 CRUD 이외 권한 미부여 여부도 확인한다.

| 계정 | 접속 정보·비밀번호 전달 | Workbench 접속·TLS | CRUD | 서버 측 TLS·권한 |
|---|---|---|---|---|
| `stockflow_qa_01` | 대기 | 대기 | 대기 | 대기 |
| `stockflow_qa_02` | 대기 | 대기 | 대기 | 대기 |
| `stockflow_qa_03` | 대기 | 대기 | 대기 | 대기 |
| `stockflow_qa_04` | 대기 | 대기 | 대기 | 대기 |

종료 PR에는 조원별 결과와 SSH 정책 적용 후 기존 데모 및 배포 CI/CD 검증 결과를 기록한다. 증빙을 추가할 때 실제 접속 주소와 인증 정보는 가린다.

## 08. 테스트 종료 후 접근 회수

인프라 담당자는 공통 수동 테스트가 끝나면 최종 시연용 데이터 초기화 전에 조원용 계정과 예비 계정의 접근을 회수한다.

1. 발급 목록과 공개 키 지문을 대조해 대상 QA 계정의 등록 키를 제거한다. EC2에서는 QA 용도로 추가한 SSH 인바운드 규칙만 제거하고 기존 관리자 및 다른 용도로 유지해야 하는 규칙은 보존한다.
2. RDS 관리자 연결에서 대상 QA MySQL 계정을 `ALTER USER ... ACCOUNT LOCK`으로 잠근다. SSH 터널과 MySQL 세션 중 회수 대상 계정으로 남은 연결을 식별해 종료한다. 관리자와 앱의 세션은 유지한다.
3. 기존 QA 키로 신규 SSH 인증이 거절되고, 대상 MySQL 계정이 잠겨 있으며 남은 QA 연결이 없는지 확인한다. 점검 결과와 회수 시각을 기록하고 해당 계정의 비밀번호 및 남아 있는 Send를 정리한다.

## 트러블슈팅

### SSH 제한 정책 파일 누락

**증상**

QA 계정의 SSH 유효 설정을 확인한 결과, STEP 05에서 구성한 제한 정책이 적용되지 않았다.

```text
maxsessions 10
x11forwarding yes
permittty yes
allowtcpforwarding yes
allowagentforwarding yes
authenticationmethods any
permitopen any
```

**원인**

`/etc/ssh/sshd_config.d/90-stockflow-qa.conf` 파일이 존재하지 않아 기본 SSH 접근 정책이 적용되고 있었다.

설정 파일이 누락된 경위는 확인되지 않았다.

**해결 방법**

SSH 제한 정책 파일을 다시 작성하고 `sshd -t` 및 `sshd -T -C` 명령으로 설정 문법과 QA 계정의 유효 설정을 검증한 뒤 SSH 서비스를 재로드했다.

**재검증 결과**

```text
SSH configuration: OK
maxsessions 0
x11forwarding no
permittty no
allowtcpforwarding local
allowagentforwarding no
authenticationmethods publickey
```

`permitopen` 역시 지정된 RDS 엔드포인트의 3306 포트로 제한되었음을 확인했다.

### MySQL Workbench의 SSH 개인 키 인증 실패

**증상**

MySQL Workbench에서 Standard TCP/IP over SSH 방식으로 접속할 때 다음 오류가 발생했다.

```text
Could not connect the SSH Tunnel

Access denied for 'none'.
Authentication that can continue: publickey
```

**원인 분석**

로컬 공개 키와 EC2에 등록된 공개 키의 SHA256 지문이 일치함을 확인했다.

OpenSSH 클라이언트를 이용한 공개 키 인증에도 성공했으므로 서버 측 공개 키 등록 및 Linux 계정 잠금 상태는 문제가 아니었다.

Workbench 로그에서는 다음 메시지가 확인되었다.

```text
libssh 0.9.5
Trying to decode privkey passphrase=true
User authentication failed.
```

Passphrase가 설정된 SSH 개인 키의 처리 과정에서 문제가 발생한 것으로 판단했다. 다만 Workbench 또는 libssh 자체의 결함인지, passphrase 입력 및 처리 문제인지는 확정하지 못했다.

**해결 방법**

로컬 PowerShell에서 검증용 SSH 개인 키의 passphrase를 제거했다.

```powershell
$key = "$HOME\.ssh\stockflow_qa_05_verify"

ssh-keygen -p -m PEM -f $key
```

기존 passphrase를 입력한 후 새로운 passphrase는 빈 값으로 설정했다.

기존 키 페어를 유지하므로 EC2의 공개 키를 다시 등록할 필요는 없었다.

**재검증 결과**

2026-12-10, passphrase 제거 후 MySQL Workbench의 SSH 터널링 및 RDS 접속에 성공했다.

**후속 조치**

조원용 Wiki에 임시 QA 전용 SSH 키의 passphrase 미설정 절차를 반영했다.

해당 방침은 임시 QA 전용 키에만 적용하며, 기존 관리자용 SSH 키에는 적용하지 않는다.

**참고 자료**

- [MySQL Bug #97838](https://bugs.mysql.com/bug.php?id=97838)
