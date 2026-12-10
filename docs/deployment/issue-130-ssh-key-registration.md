# 데모 DB 접속용 SSH 공개 키 등록 매뉴얼

## 1. 목적

후반부 공통 수동 테스트(#74~#82)를 위해 조원별 SSH 공개 키를 등록하고 데모 DB 접속을 허용한다.

이 문서는 인프라 담당자용 운영 매뉴얼이다.

- 관련 이슈: [#130](https://github.com/heebaek200/stockflow/issues/130)
- 조원용 매뉴얼: [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)
- 인프라 구축 절차: [데모 DB 접속 환경 구축](issue-130-demo-db-access-setup.md)

## 2. 사전 준비

다음 Linux SSH 계정과 MySQL 계정은 동일한 이름으로 사전에 생성되어 있다.

- `stockflow_qa_01`
- `stockflow_qa_02`
- `stockflow_qa_03`
- `stockflow_qa_04`
- `stockflow_qa_05` (예비 계정)

조원에게 계정을 개별 할당하고 다음 정보를 전달받는다.

- SSH 공개 키 전체
- 접속 장소의 공인 IP

SSH 개인 키는 전달받지 않는다.

## 3. SSH 공개 키 등록

기존 관리자 계정 `ubuntu`로 EC2에 접속한다. 공개 키 등록과 IP 허용 전에 SSH 제한 파일이 존재하며 현재 SSH 서비스에 반영되어 있는지 확인한다.

```bash
sudo test -f /etc/ssh/sshd_config.d/90-stockflow-qa.conf
sudo sshd -t
sudo sshd -T -C 'user=<SSH_USER>,host=<CLIENT_IPV4>,addr=<CLIENT_IPV4>' \
    | grep -E '^(authenticationmethods|allowtcpforwarding|permitopen|maxsessions) '
```

`<SSH_USER>`와 `<CLIENT_IPV4>`를 발급 대상 SSH 계정명과 조원의 접속 공인 IPv4로 바꾼다. 명령이 성공하고 `authenticationmethods publickey`, `allowtcpforwarding local`, `permitopen <RDS_ENDPOINT>:3306`(지정한 RDS 한 곳), `maxsessions 0`이 모두 확인될 때만 아래 스크립트를 실행한다. 설정을 새로 작성했거나 서비스 반영 여부가 불확실하면 [SSH 정책 검증 및 반영](issue-130-demo-db-access-setup.md#05-ssh-터널링-전용-접근-정책-구성)을 먼저 수행한다.

```bash
(
    set -e

    # 등록 대상 계정 및 공개 키 입력
    read -r -p "QA account: " account

    case "$account" in
        stockflow_qa_0[1-5]) ;;
        *) echo "Invalid QA account"; exit 1 ;;
    esac

    target="/home/$account/.ssh/authorized_keys"

    # 기존 공개 키 덮어쓰기 방지
    if sudo test -e "$target"; then
        echo "Authorized keys already exists"
        exit 1
    fi

    read -r -p "SSH public key: " public_key

    # 공개 키 등록 및 최소 유효성 검증
    temp_key=$(mktemp)
    trap 'rm -f -- "$temp_key"' EXIT

    printf '%s\n' "$public_key" > "$temp_key"
    ssh-keygen -lf "$temp_key"

    sudo install -m 600 -o "$account" -g stockflow_qa \
        "$temp_key" "$target"

    echo "Public key registered: $account"
)
```

`QA account`에는 할당한 계정명을, `SSH public key`에는 조원에게 전달받은 공개 키 전체를 입력한다.

공개 키 지문과 `Public key registered` 메시지가 출력되면 등록 완료이다.

조원별로 동일한 스크립트를 실행한다. SSH 서비스 재로드는 필요하지 않다.

## 4. AWS 보안 그룹 설정

AWS 콘솔에서 Sydney 리전(ap-southeast-2)의 EC2 인스턴스 `stockflow-server-1`에 연결된 기존 SSH 허용 보안 그룹에 인바운드 규칙을 추가한다.

| 항목 | 설정값 |
|---|---|
| 유형 | SSH |
| 프로토콜 | TCP |
| 포트 | 22 |
| 소스 | 전달받은 공인 IPv4 주소/32 |
| 설명 | Stockflow QA |

이미 허용된 공인 IP는 추가하지 않는다.

기존 관리자용 인바운드 규칙 및 RDS 보안 그룹은 변경하지 않는다.

## 5. 조원에게 접속 정보 전달

EC2 관리자 SSH 터미널에서 SSH 서버 호스트 키 지문을 확인한다.

```bash
for key in /etc/ssh/ssh_host_*_key.pub; do
    sudo ssh-keygen -lf "$key"
done
```

호스트 키 지문은 모든 조원에게 동일하게 전달할 수 있으므로 최초 한 번만 확인하면 된다.

다음 양식으로 조원에게 Discord 개인 DM을 보낸다.

```text
데모 DB 접속 준비가 완료되었습니다.

EC2 주소: <EC2_IP>
RDS 엔드포인트: <RDS_ENDPOINT>
SSH 계정명: <SSH_USER>
MySQL 계정명: <DB_USER>
SSH 서버 호스트 키 지문: <KEY_TYPE_AND_SHA256_FINGERPRINT>

아래 Wiki를 참고하여 Workbench 커넥션을 설정해 주세요.
설정이 완료되면 DB 비밀번호를 요청해 주세요.

https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법
```

설정 완료를 회신받으면 [비밀번호 전달 절차](issue-130-password-delivery.md)에 따라 비밀번호만 전달한다. 이후 조원용 Wiki의 절차에 따라 접속을 확인하고 [조원별 검증 결과](issue-130-demo-db-access-setup.md#07-조원별-검증)에 기록한다.

## 6. 접속 실패 시 대응

접속 실패 시 다음 항목을 우선 확인한다.

| 증상 | 확인 사항 |
|---|---|
| SSH 연결 시간 초과 | 공인 IP 및 보안 그룹 |
| SSH 인증 실패 | 계정명, 개인 키 경로, 공개 키 등록, passphrase 설정 여부 |
| SSH 호스트 키 불일치 | EC2 주소 및 호스트 키 지문 |
| MySQL 인증 실패 | MySQL 계정명 및 비밀번호 |
| SSL 인증서 오류 | RDS CA 인증서 및 SSL 설정 |

상세 트러블슈팅 내역은 [데모 DB 접속 환경 구축](issue-130-demo-db-access-setup.md) 문서를 참고한다.

오류 해결을 위해 SSH 제한 정책이나 TLS 검증을 해제하지 않는다.
