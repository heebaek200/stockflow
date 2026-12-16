# 데모 DB 접속 정보와 시연 계정 전달 매뉴얼

## 1. 목적

조원마다 데모 DB 접속 정보와 StockFlow 시연용 점주·점원 계정을 하나의 Bitwarden Send로 전달한다.

- 관련 이슈: [#130](https://github.com/heebaek200/stockflow/issues/130), [#88](https://github.com/heebaek200/stockflow/issues/88)
- 조원용 매뉴얼: [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)
- 선행 절차: [SSH 공개 키 등록 매뉴얼](issue-130-ssh-key-registration.md)

## 2. 접속 정보 준비

1. SSH 공개 키 등록과 공인 IP 허용이 끝나면 Bitwarden Vault의 `Stockflow - Demo QA` 폴더에서 조원에게 할당한 MySQL 계정의 비밀번호를 확인한다.
2. [계정별 매장 배정표](../qa/README.md#초기-데이터-적재)와 담당자 PC의 `~/.stockflow/demo88/logins.tsv`에서 전달할 행을 확인한다.
3. 시연 DB의 같은 MySQL 연결에서 `logins.tsv`와 함께 생성한 `accounts.sql`을 먼저 실행하고 `data.sql`을 적재하면 로그인할 수 있다. 적재 전에 전달하면 로그인 가능 시점을 함께 안내한다.

| `logins.tsv` 행 | 사용자 | 개인별 Send |
|---|---|---|
| 1~4 | 조원 4명 | `stockflow_qa_01`~`stockflow_qa_04`의 번호와 같은 행만 전달 |
| 5 | 인프라 담당자 | 전달 제외. SSH·MySQL의 `stockflow_qa_05`는 예비 계정으로 유지 |
| 6~7 | 공통 시연 | 전달 제외 |

## 3. Bitwarden Send 생성

Bitwarden의 Send 메뉴에서 조원별로 Text Send를 생성한다. 시연 계정은 해당 행의 여섯 값을 아래 순서대로 입력한다. `logins.tsv`와 `accounts.sql` 파일은 전달하지 않는다.

| 항목 | 설정값 |
|---|---|
| Name | Stockflow - 할당 계정명 |
| Type | Text |
| Text | 아래 양식에 조원별 접속 정보 입력 |
| Deletion date | 1 day |
| Maximum access count | 1 |
| Who can view | Anyone with the link |

나머지 옵션은 기본값을 유지한다.

```text
[MySQL Workbench 접속]
EC2 주소: <EC2_IP>
RDS 엔드포인트: <RDS_ENDPOINT>
SSH 계정명: <SSH_USER>
MySQL 계정명: <DB_USER>
MySQL 비밀번호: <DB_PASSWORD>

[StockFlow 시연용 로그인]
점주 이메일: <OWNER_EMAIL>
점주 비밀번호: <OWNER_PASSWORD>
대시보드 조회 점원 ID: <VIEW_STAFF_ID>
대시보드 조회 점원 비밀번호: <VIEW_STAFF_PASSWORD>
실입고 정정 점원 ID: <RECEIPT_STAFF_ID>
실입고 정정 점원 비밀번호: <RECEIPT_STAFF_PASSWORD>

재고·판매·발주 이력이 필요한 테스트에는 위 계정을 사용해 주세요.
점주로 로그인하면 신규 매장과 기존 매장을 전환할 수 있습니다.
두 점원은 기존 매장에 배정되어 있습니다.
직접 회원가입해 다른 계정으로 테스트하는 것도 환영합니다.
직접 만든 계정과 테스트 기록은 최종 시연 전 초기화 때 삭제됩니다.
```

저장한 후 생성된 Send 링크를 복사한다.

최대 접근 횟수가 1회이므로 생성한 링크를 직접 열어 확인하지 않는다.

## 4. 조원에게 링크 전달

생성된 Send 링크를 Discord 개인 DM으로 전달한다.

```text
데모 DB 접속 정보와 StockFlow 시연용 점주·점원 계정입니다.

{Bitwarden Send 링크}

링크는 1회만 열람할 수 있으며, 24시간 후 삭제됩니다.

아래 Wiki를 참고하여 접속해 주세요.
https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법

MySQL 비밀번호는 본인의 Workbench에, 시연용 로그인 정보는 개인 비밀번호 관리 도구에 보관해 주세요.
```

## 5. 재전달 및 주의 사항

- 링크가 만료되었거나 열람 횟수를 초과한 경우 새로운 Send를 생성하여 전달한다.
- 의도하지 않은 사람이 링크를 열람했거나 유출이 의심되면 해당 Send를 삭제하고 포함된 MySQL·점주·점원 비밀번호를 모두 변경한다. 유출된 비밀번호의 해시가 남은 `accounts.sql`은 적재에 사용하지 않는다.
- 비밀번호 및 Send 링크를 GitHub, Discord 공용 채널 등에 게시하지 않는다.
- Send를 삭제해도 MySQL·점주·점원 비밀번호는 계속 유효하다.
- 공통 테스트 종료 후 [접근 권한 회수 절차](issue-130-demo-db-access-setup.md#08-테스트-종료-후-접근-회수)를 따른다.

## 참고 자료

- [Bitwarden - Create a Send](https://bitwarden.com/help/create-send/)
- [Bitwarden - Send Lifespan](https://bitwarden.com/help/send-lifespan/)
