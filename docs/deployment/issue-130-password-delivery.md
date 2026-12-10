# 데모 DB 비밀번호 전달 매뉴얼

## 1. 목적

공통 수동 테스트에 사용하는 조원별 MySQL 비밀번호를 안전하게 전달한다.

- 관련 이슈: [#130](https://github.com/heebaek200/stockflow/issues/130)
- 조원용 매뉴얼: [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)
- 선행 절차: [SSH 공개 키 등록 매뉴얼](issue-130-ssh-key-registration.md)

## 2. 비밀번호 확인

[접속 정보 전달 절차](issue-130-ssh-key-registration.md#5-조원에게-접속-정보-전달)에 따라 EC2 주소, RDS 엔드포인트, 계정명, SSH 호스트 키 지문을 개인 DM으로 먼저 전달한다. 조원이 Workbench 설정 완료를 알리면 Bitwarden Vault의 `Stockflow - Demo QA` 폴더에서 할당한 MySQL 계정의 비밀번호를 확인한다.

현장에서 직접 전달할 수 있다면 직접 전달하고, 원격 전달이 필요한 경우 Bitwarden Send를 이용한다.

## 3. Bitwarden Send 생성

Bitwarden의 Send 메뉴에서 새로운 Text Send를 생성한다.

| 항목 | 설정값 |
|---|---|
| Name | Stockflow - 할당 계정명 |
| Type | Text |
| Text | 할당한 MySQL 계정의 비밀번호만 입력 |
| Deletion date | 1 day |
| Maximum access count | 1 |
| Who can view | Anyone with the link |

나머지 옵션은 기본값을 유지한다.

저장한 후 생성된 Send 링크를 복사한다.

최대 접근 횟수가 1회이므로 생성한 링크를 직접 열어 확인하지 않는다.

## 4. 조원에게 링크 전달

생성된 Send 링크를 Discord 개인 DM으로 전달한다.

```text
먼저 안내한 MySQL 계정의 비밀번호입니다.

{Bitwarden Send 링크}

링크는 1회만 열람할 수 있으며, 24시간 후 삭제됩니다.

아래 Wiki를 참고하여 접속해 주세요.
https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법

비밀번호는 본인의 Workbench에 저장하거나 안전한 장소에 보관해 주세요.
```

## 5. 재전달 및 주의 사항

- 링크가 만료되었거나 열람 횟수를 초과한 경우 새로운 Send를 생성하여 전달한다.
- 의도하지 않은 사람이 링크를 열람했거나 비밀번호 유출이 의심되는 경우 해당 MySQL 계정의 비밀번호를 변경한다.
- 비밀번호 및 Send 링크를 GitHub, Discord 공용 채널 등에 게시하지 않는다.
- Send가 삭제되더라도 MySQL 계정의 비밀번호 자체가 만료되는 것은 아니다.
- 공통 테스트 종료 후 [접근 권한 회수 절차](issue-130-demo-db-access-setup.md#08-테스트-종료-후-접근-회수)를 따른다.

## 참고 자료

- [Bitwarden - Create a Send](https://bitwarden.com/help/create-send/)
- [Bitwarden - Send Lifespan](https://bitwarden.com/help/send-lifespan/)
