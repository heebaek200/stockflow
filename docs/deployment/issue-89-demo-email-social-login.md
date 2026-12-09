# #89 시연 환경 가입 메일과 소셜 로그인

[이슈 #89](https://github.com/heebaek200/stockflow/issues/89) · [AWS 첫 배포 기록](issue-83-aws-demo-first-deploy.md) · [CI/CD 검증 기록](issue-84-aws-demo-cicd.md)

가입 이메일 수신과 회원가입을 먼저 검증한다. 시연 계정으로 로그인한 뒤 인증된 `GET /api/auth/me`와 `GET /api/stores`에서 각각 `200`과 해당 계정·점포 목록을 확인한다. Google·네이버는 각 공급자의 허용 조건에 맞춰 시연 HTTPS 콜백을 구성하고 복귀를 검증한다.

실환경 설정은 시연 EC2의 `~/stockflow-demo/backend.env`에서 관리한다. SMTP·OAuth 설정값, 이메일 인증 코드와 세션 정보는 문서와 캡처에 포함하지 않는다. [운영 매뉴얼](aws-demo-operations.md)

시연 계정 및 자격 증명 담당자는 #89 배포 담당자다. 직접 가입은 시연 전용 점주 계정을 사용하고, 소셜 로그인은 Google 테스트 계정과 네이버 앱 등록자 또는 등록된 테스터 계정을 사용한다. SMTP·OAuth 자격 증명은 `backend.env`, Actions의 시연 주소는 저장소 시크릿 `DEMO_HTTPS_ORIGIN`에서 관리한다.

## 01. 시연 서버 SMTP 설정 상태 확인

EC2 SSH 터미널에서 발신 설정의 존재 여부만 조회한다. 애플리케이션은 SMTP 인증과 STARTTLS를 사용한다. #83 당시 기동용 예시는 `MAIL_HOST`가 루프백 주소이고 발신자는 테스트 주소였다.

```bash
cd ~/stockflow-demo && sudo awk -F= '
  BEGIN { count = split("MAIL_HOST MAIL_PORT MAIL_USERNAME MAIL_PASSWORD MAIL_FROM", keys, " ") }
  $1 ~ /^(MAIL_HOST|MAIL_PORT|MAIL_USERNAME|MAIL_PASSWORD|MAIL_FROM)$/ {
    key = $1
    value = substr($0, length(key) + 2)
    sub(/\r$/, "", value)
    state[key] = (value == "" ? "empty" : "set")
    if (key == "MAIL_HOST" && value ~ /^(localhost|127[.]0[.]0[.]1|::1)$/) state[key] = "loopback"
    if (key == "MAIL_FROM" && value ~ /@example[.]test$/) state[key] = "test address"
    if (key == "MAIL_PORT" && value == "587") state[key] = "587"
  }
  END {
    for (i = 1; i <= count; i++)
      print keys[i] ": " ((keys[i] in state) ? state[keys[i]] : "missing")
  }
' backend.env
```

2026-12-08 시연 EC2에서 확인한 출력이다.

```text
MAIL_HOST: loopback
MAIL_PORT: missing
MAIL_USERNAME: missing
MAIL_PASSWORD: missing
MAIL_FROM: test address
```

포트를 생략하면 애플리케이션 기본값 `587`을 사용한다. 실발송에 필요한 외부 SMTP 호스트, 인증 정보, 발신 주소가 설정되지 않았다. 발송은 아직 검증하지 않았다.

## 02. SMTP 발신 계정 확인

시연용 Gmail 계정을 사용할 수 있다면 `smtp.gmail.com:587`에 STARTTLS로 접속하고 앱 비밀번호로 인증한다. 발신 계정으로 Google 앱 비밀번호 페이지를 열어 생성 양식이 표시되는지 확인한다. 앱 비밀번호를 사용하려면 2단계 인증이 필요하며 계정 정책에 따라 생성 옵션이 제한될 수 있다. [Gmail SMTP 설정](https://support.google.com/mail/answer/7104828) · [Google 앱 비밀번호 도움말](https://support.google.com/accounts/answer/185833)

2026-12-08 제공된 캡처에서 앱 이름 입력란과 만들기 버튼을 확인했다. 증빙은 생성 양식만 잘라 `docs/qa/infrastructure/issue-89/step-02-mail-sender-readiness.png`에 저장한다. 기존 앱 항목과 사용 이력은 캡처 범위에서 뺀다.

## 03. SMTP 발신 설정 입력

1. 시연 발신 계정에서 `stockflow-demo-smtp`라는 앱 비밀번호를 생성한다.
2. EC2 SSH 터미널에서 환경 파일을 백업한 뒤 편집한다.

   ```bash
   cd ~/stockflow-demo &&
     sudo install -m 0600 -- backend.env "backend.env.before-smtp.$(date -u +%Y%m%dT%H%M%SZ)" &&
     sudo nano backend.env
   ```

3. 아래 다섯 키를 각각 한 번만 정의한다. 두 이메일 값은 발신 Gmail 주소로, 비밀번호 값은 생성 화면의 앱 비밀번호에서 구분 공백을 제거한 값으로 바꾼다. Compose의 `format: raw`에 맞춰 값에 따옴표를 붙이지 않는다.

   ```dotenv
   MAIL_HOST=smtp.gmail.com
   MAIL_PORT=587
   MAIL_USERNAME=<발신 Gmail 주소>
   MAIL_PASSWORD=<앱 비밀번호>
   MAIL_FROM=<발신 Gmail 주소>
   ```

4. 01절의 상태 조회를 다시 실행한다. `MAIL_PORT: 587`과 나머지 네 항목의 `set`을 확인한다. 증빙에는 상태 출력만 담는다. 컨테이너 재생성은 마지막 정상 배포의 이미지 override를 확인한 뒤 진행한다. [#84 백엔드 컨테이너 재생성](issue-84-aws-demo-cicd.md#recreate-backend)

2026-12-08 시연 EC2에서 설정 파일의 상태를 다시 확인했다.

```text
MAIL_HOST: set
MAIL_PORT: 587
MAIL_USERNAME: set
MAIL_PASSWORD: set
MAIL_FROM: set
```

## 04. 현재 배포 이미지로 백엔드 재생성

시연 이용자가 없는 시간에 진행한다. 마지막 정상 배포의 Actions Summary에 나온 `Recovery directory`에 `/backend.yaml`을 붙인 절대 경로를 EC2 SSH 터미널에서 입력한다. 이후 수동 복구 이력이 있으면 그때 적용한 override를 사용한다. [#84 백엔드 컨테이너 재생성](issue-84-aws-demo-cicd.md#recreate-backend)

```bash
read -r -p 'Compose override 경로: ' image_override &&
  sudo flock -n /var/lock/stockflow-demo-deploy.lock bash -s -- "$image_override" <<'BASH'
set -euo pipefail
cd /home/ubuntu/stockflow-demo
compose=(docker compose -f compose.yaml -f "$1")
current=$(docker compose ps -q backend)
image=$(docker inspect --format '{{.Config.Image}}' "$current")
image_id=$(docker inspect --format '{{.Image}}' "$current")
planned=$("${compose[@]}" config --images backend)
if [[ "$planned" != "$image" || $(docker image inspect --format '{{.Id}}' "$planned") != "$image_id" ]]; then
  echo '중단: override 이미지가 현재 백엔드 이미지와 일치하지 않습니다.' >&2
  exit 1
fi
echo '재생성 전 이미지 일치'

"${compose[@]}" up -d --no-deps --pull never --force-recreate backend
recreated=$("${compose[@]}" ps -q backend)
if [[ "$recreated" == "$current" || $(docker inspect --format '{{.Image}}' "$recreated") != "$image_id" ]]; then
  echo '중단: 백엔드 재생성 또는 이미지 유지 확인 실패' >&2
  exit 1
fi
echo '백엔드 재생성 완료, 이미지 동일'

for ((attempt = 0; attempt < 30; attempt++)); do
  status=$(curl --silent --output /dev/null --write-out '%{http_code}' --max-time 2 \
    http://127.0.0.1:8080/api/auth/me) || status=000
  if [[ "$status" == 401 ]]; then
    echo '/api/auth/me: 401'
    exit 0
  fi
  sleep 2
done
printf '백엔드 응답 확인 실패. 마지막 HTTP 상태 %s\n' "$status" >&2
exit 1
BASH
```

2026-12-08 시연 EC2에서 현재 이미지로 백엔드가 재생성됐고, 로컬 미인증 요청이 `401`을 반환했다. 서버 경로를 제외한 상태 출력을 증빙으로 남긴다.

```text
재생성 전 이미지 일치
백엔드 재생성 완료, 이미지 동일
/api/auth/me: 401
```

## 05. 가입 메일 수신 및 점주 계정 생성 확인

1. 시연 HTTPS 주소의 `/signup`을 열고 시연 환경에 아직 가입하지 않은 수신용 주소를 입력한 뒤 **확인 코드 받기**를 누른다.
2. 해당 메일함에서 **StockFlow 이메일 확인** 메시지를 확인한다. 받은편지함에 없으면 스팸함도 확인한다. 메일에 표시된 유효시간 안에 가입 화면에 코드를 입력하고 **코드 확인**을 누른다.
3. 가입 화면에 이름과 비밀번호를 입력하고 **가입**을 눌러 **가입 완료** 화면을 확인한다. 이 계정은 후속 로그인과 인증 API 검증에 사용한다.
4. 메일 제목이 보이는 `step-05a-smtp-mail-received.png`를 `docs/qa/infrastructure/issue-89/`에 남긴다. 이메일 주소와 인증 코드를 가린다. 가입 완료 화면은 최종 시연 주소에서 다시 확인한 26절에 남긴다.

코드 요청이 실패하거나 메일을 받지 못하면 가입을 중단하고 화면의 오류 문구 또는 수신 여부를 기록한다.

2026-12-08 기존 IPv4 환경에서 가입 확인 메일 수신과 점주 가입 완료를 확인했다. [인증 코드와 발신 주소를 가린 수신 캡처](../qa/infrastructure/issue-89/step-05a-smtp-mail-received.png)

## 06. 점주 로그인과 현재 계정 조회 확인

1. 시연 사이트의 로그인 화면을 열고 브라우저 개발자 도구의 **Network** 탭에서 **Preserve log**를 켠다.
2. **점주**를 선택하고 05절에서 생성한 계정으로 로그인한다. 내 계정 화면이 열리고 로그인한 점주 계정이 표시되는지 확인한다.
3. **Network** 목록에서 `me`로 필터링한다. `GET /api/auth/me`가 `200`인지 확인한다. 증빙 파일 `step-06-owner-login.png`에는 계정 화면과 Network 요청 목록을 담는다. 계정 정보와 시연 IP를 가리고 요청 상세 패널은 닫는다. [현재 계정 조회 계약](../api-design.md#get-apiauthme)

2026-12-08 내 계정 화면과 `GET /api/auth/me` 응답의 `status: 200`, `code: SUCCESS`, `role: OWNER`를 확인했다. [계정 ID와 표시 이름을 가린 로그인 캡처](../qa/infrastructure/issue-89/step-06-owner-login.png)

## 07. 점주 소유 점포 목록 API 확인

배포된 프런트엔드에는 점포 목록 화면이 없으므로 로그인한 시연 사이트의 **Console**에서 아래 조회를 실행한다. 앱의 탭 간 세션 공유를 사용하며 출력에는 HTTP 상태, 응답 코드, 목록 건수만 남긴다. [점포 목록 조회 계약](../api-design.md#get-apistores)

```javascript
await (async () => {
  const channel = new BroadcastChannel('stockflow.auth.cookie');
  let timeout;
  try {
    const accessToken = await new Promise((resolve, reject) => {
      timeout = setTimeout(() => reject(new Error('점주 계정으로 다시 로그인해 주세요.')), 5000);
      channel.onmessage = ({ data }) => {
        if (data?.kind === 'token' && data.session?.accessToken) resolve(data.session.accessToken);
      };
      channel.postMessage({ kind: 'request' });
    });
    const response = await fetch('/api/stores', {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    const body = await response.json();
    console.log('GET /api/stores', response.status, body.code, 'totalElements:', body.data?.totalElements);
  } finally {
    clearTimeout(timeout);
    channel.close();
  }
})();
```

2026-12-08 시연 환경에서 신규 점주 계정으로 점포 목록을 조회했다. 소유 점포가 없는 계정의 예상 응답을 확인했다.

```text
GET /api/stores 200 SUCCESS totalElements: 0
```

## 08. 네이버 콜백 등록 가능 여부 확인

Google 웹 OAuth는 공개 IPv4를 콜백 호스트로 허용하지 않는다. Google 실연동은 DNS를 관리할 수 있는 도메인 또는 서브도메인에 시연 HTTPS를 연결한 뒤 진행한다. [Google 리디렉션 URI 검증 규칙](https://developers.google.com/identity/protocols/oauth2/web-server#uri-validation)

네이버 개발자센터의 **Application → 애플리케이션 등록**에서 시연용 앱에 **네이버 로그인**을 추가하고 **PC 웹** 환경에 아래 주소를 입력한다. 기존 시연 전용 앱이 있다면 그 앱의 **API 설정**을 사용한다. 등록한 콜백은 백엔드의 `APP_ORIGIN`에서 생성되는 콜백과 일치해야 한다. [네이버 애플리케이션 등록 안내](https://developers.naver.com/docs/common/openapiguide/appregister.md)

**제공 정보 선택**에서 **연락처 이메일 주소**만 **추가**로 선택한다. 이용자 식별자는 기본 제공된다. 신규 소셜 가입에 이메일이 제공되지 않으면 StockFlow 이메일 인증으로 이어지며, 이름이 없으면 `점주`를 사용한다. [네이버 프로필 항목 선택적 제공](https://developers.naver.com/docs/login/devguide/devguide.md)

| 필드 | 시연 값 |
| --- | --- |
| 서비스 URL | `https://<탄력적 IPv4>` |
| 네이버 로그인 Callback URL | `https://<탄력적 IPv4>/api/auth/social/naver/callback` |

2026-12-08 네이버 개발자센터에서 `Stockflow - demo` 앱이 생성되고 설정 화면으로 돌아왔음을 작업자가 확인했다. 등록 결과는 텍스트로 남긴다. 저장된 URL의 재확인과 실제 콜백 검증은 다음 단계에서 진행한다.

## 09. 네이버 자격 증명 입력

1. 네이버 개발자센터에서 `Stockflow - demo`의 API 설정을 다시 열어 서비스 URL과 콜백 URL이 08절의 값으로 저장됐는지 확인한다. 검증에는 앱 등록자 또는 멤버 관리에 추가된 테스터 계정을 사용한다. [네이버 개발 중 앱 테스트](https://developers.naver.com/docs/login/verify/verify.md)
2. EC2 SSH 터미널에서 현재 환경 파일을 백업한 뒤 편집한다.

   ```bash
   cd ~/stockflow-demo &&
     sudo install -m 0600 -- backend.env "backend.env.before-naver.$(date -u +%Y%m%dT%H%M%SZ)" &&
     sudo nano backend.env
   ```

3. `NAVER_CLIENT_ID`와 `NAVER_CLIENT_SECRET`을 각각 한 번만 정의하고 `Stockflow - demo`의 값을 입력한다. 값은 따옴표로 감싸지 않는다. 기존 `APP_ORIGIN`이 등록한 서비스 URL과 일치하는지 확인한다.
4. 저장한 뒤 키의 상태만 조회한다.

   ```bash
   cd ~/stockflow-demo && sudo awk -F= '
     $1 ~ /^(NAVER_CLIENT_ID|NAVER_CLIENT_SECRET)$/ {
       count[$1]++
       value = substr($0, length($1) + 2)
       sub(/\r$/, "", value)
       if (value ~ /[^[:space:]]/) present[$1] = 1
     }
     END {
       split("NAVER_CLIENT_ID NAVER_CLIENT_SECRET", keys, " ")
       for (i = 1; i <= 2; i++) {
         key = keys[i]
         state = count[key] > 1 ? "duplicate" : (present[key] ? "set" : "missing or empty")
         print key ": " state
       }
     }
   ' backend.env
   ```

2026-12-08 시연 EC2의 환경 파일에서 두 설정 키에 값이 있음을 확인했다. 자격 증명의 유효성은 콜백 검증에서 확인한다.

```text
NAVER_CLIENT_ID: set
NAVER_CLIENT_SECRET: set
```

## 10. 시연 Nginx 로그 설정 확인

#83의 로컬 검증에서는 업스트림 오류가 발생하면 Nginx 오류 로그에 쿼리와 Referer가 남았다. 실제 콜백을 호출하기 전에 EC2 SSH 터미널에서 접근 로그 형식, 오류 로그 지시문, API 경로 선언을 확인한다. [#83 로그 검증 결과](issue-83-aws-demo-first-deploy.md#nginx-로그)

```bash
(
  set -o pipefail
  sudo nginx -T 2>&1 | awk '
    /^# configuration file / { file = $0; in_format = 0; next }
    /^[[:space:]]*#/ { next }
    in_format || $1 ~ /^(log_format|access_log|error_log)$/ || ($1 == "location" && /\/api/) {
      if (file != last_file) { print file; last_file = file }
      print
      in_format = (in_format || $1 == "log_format") && $0 !~ /;/
    }
  '
)
```

2026-12-08 `/etc/nginx/nginx.conf`의 `access_log /var/log/nginx/access.log;`와 `error_log /var/log/nginx/error.log;`를 확인했다. 시연 HTTPS 설정에는 `/api/` 프록시만 확인됐다. 형식을 생략한 접근 로그는 `$request`와 `$http_referer`를 포함하는 `combined` 형식을 사용한다. [Nginx 접근 로그 문서](https://nginx.org/en/docs/http/ngx_http_log_module.html)

## 11. 시연 HTTPS의 OAuth 로그 설정 적용

1. EC2 SSH 터미널에서 시연 HTTPS 설정을 백업하고, #83 접근 로그 형식을 Nginx에 추가한다.

   ```bash
   sudo cp -a -- /etc/nginx/conf.d/stockflow-demo.conf \
     "/etc/nginx/stockflow-demo.conf.before-oauth.$(date -u +%Y%m%dT%H%M%SZ)" &&
     sudo tee /etc/nginx/conf.d/00-stockflow-logging.conf >/dev/null <<'NGINX'
   log_format stockflow_safe
       '[$time_local] "$request_method $uri $server_protocol" '
       '$status $body_bytes_sent $request_time';
   NGINX
   ```

2. `sudo nano /etc/nginx/conf.d/stockflow-demo.conf`를 실행한다. HTTPS `server {}` 안에서 기존 `location /api/ {` 바로 위에 아래를 추가한다. 인증서 설정과 기존 `/api/` 블록은 유지한다. 기존 `/api/` 프록시의 업스트림이나 전달 헤더가 예시와 다르면 콜백 블록에도 실서버 값을 사용한다.

   ```nginx
   access_log /var/log/nginx/stockflow-access.log stockflow_safe;

   location ~ ^/api/auth/social/(google|naver)/callback$ {
       error_log /dev/null;
       proxy_pass http://127.0.0.1:8080;
       proxy_set_header Host $host;
       proxy_set_header X-Forwarded-Proto $scheme;
   }
   ```

3. 구문 검사 성공 후에만 다시 로드한다.

   ```bash
   sudo nginx -t && sudo systemctl reload nginx && sudo systemctl is-active nginx
   ```

`nginx -t` 성공과 `active`를 확인한다. 검사 실패 시 다시 로드하지 않고 오류를 확인한다. 적용 후 되돌려야 하면 백업을 원래 위치로 복사하고 `nginx -t` 후 다시 로드한다. 추가한 로그 형식은 다른 설정에서 참조하지 않는 경우 제거할 수 있다.

StockFlow HTTPS 접근 로그는 쿼리와 Referer 없이 경로·상태·처리 시간을 남긴다. 정확히 일치하는 두 OAuth 콜백의 Nginx 오류 상세는 저장하지 않는다. 다른 경로의 오류 로그는 유지된다. [Nginx 오류 로그 지시문](https://nginx.org/en/docs/ngx_core_module.html#error_log)

2026-12-08 시연 EC2에서 `nginx -t`가 통과했고 다시 로드한 뒤 `active`를 확인했다.

## 12. 가상 콜백으로 로그 확인

시연 EC2에서 실행한다. HTTPS 인증서와 시연 호스트 검증을 유지하면서 로컬 Nginx로 연결한다. 임의의 가상 코드·상태·Referer만 보내며 응답 본문과 헤더는 출력하지 않는다.

```bash
(
  set -euo pipefail
  read -rs -p '시연 HTTPS 호스트(IPv4 또는 DuckDNS, https:// 제외): ' demo_host
  printf '\n'
  [[ "$demo_host" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ || "$demo_host" =~ ^[a-z0-9-]+\.duckdns\.org$ ]]
  origin="https://$demo_host"
  marker="stockflow-oauth-probe-$(openssl rand -hex 8)"
  safe_log=/var/log/nginx/stockflow-access.log
  before=$(sudo stat -c '%s' "$safe_log")
  request=(curl --silent --max-time 8 --noproxy '*' --connect-to '::127.0.0.1:'
    --output /dev/null --write-out '%{http_code}')

  login_status=$("${request[@]}" "$origin/login")
  me_status=$("${request[@]}" "$origin/api/auth/me")
  printf '/login: %s\n/api/auth/me: %s\n' "$login_status" "$me_status"
  [[ "$login_status" == 200 && "$me_status" == 401 ]]

  for provider in google naver; do
    path="/api/auth/social/$provider/callback"
    status=$("${request[@]}" --referer "https://example.invalid/$marker" \
      "$origin$path?code=$marker&state=$marker")
    printf '%s: %s\n' "$path" "$status"
    sudo tail -c "+$((before + 1))" "$safe_log" | awk -v path="$path" -v status="$status" '
      $4 == path && $6 == status { found = 1 }
      END { exit !found }
    '
  done
  printf '%s\n' '두 콜백의 경로와 상태가 접근 로그에 기록됨'

  scan_status=0
  sudo grep -Fl -- "$marker" "$safe_log" /var/log/nginx/access.log /var/log/nginx/error.log \
    >/dev/null || scan_status=$?
  case "$scan_status" in
    1) echo '가상 값 노출: 없음' ;;
    0) echo '가상 값 노출: 발견' >&2; exit 1 ;;
    *) echo '로그 조회 실패' >&2; exit 1 ;;
  esac
)
```

상태 출력만 남긴다. 가상 콜백은 유효한 OAuth 세션이 없으므로 로그인 성공 여부를 판정하지 않는다. 이 절차에서 백엔드 연결 실패로 인한 `502`를 의도적으로 만들지 않으므로 해당 장애 경로는 별도 검증 대상이다.

2026-12-08 시연 EC2에서 다음 결과를 확인했다.

```text
/login: 200
/api/auth/me: 401
/api/auth/social/google/callback: 500
/api/auth/social/naver/callback: 500
두 콜백의 경로와 상태가 접근 로그에 기록됨
가상 값 노출: 없음
```

배포 버전의 `SocialSafetyFilter`는 공급자 등록이 없으면 콜백 검증 전에 `500 INTERNAL_ERROR`를 반환한다. 네이버 값은 `backend.env`에 입력했으며, 실행 중인 백엔드에 반영하는 재생성은 아직 진행하지 않았다. 현재 `500`은 이 상태와 일치한다.

## 13. 네이버 설정 반영 및 가상 콜백 재검증

1. [04절의 현재 이미지 유지 절차](#04-현재-배포-이미지로-백엔드-재생성)를 같은 Compose override로 다시 실행한다. 이미지 유지와 `/api/auth/me: 401`을 확인한다.
2. 시연 EC2에서 백엔드 컨테이너에 적용된 상태만 조회한다.

   ```bash
   cd ~/stockflow-demo && sudo docker compose exec -T backend sh -c '
     if [ -n "${NAVER_CLIENT_ID:-}" ] && [ -n "${NAVER_CLIENT_SECRET:-}" ]; then
       echo "NAVER client: set"
     else
       echo "NAVER client: missing or empty"
       exit 1
     fi
   '
   ```

3. [12절의 가상 콜백 검사](#12-가상-콜백으로-로그-확인)를 다시 실행한다. 시작 쿠키가 없는 네이버 콜백은 실패 화면으로 `303`을 반환할 것으로 예상된다. Google은 설정 전이므로 `500`이 예상된다. 네이버가 계속 `500`이거나 가상 값 노출이 발견되면 실제 로그인 검증 전에 해당 결과를 확인한다.

2026-12-08 네이버 설정 반영 후 가상 콜백을 다시 확인했다. 네이버가 `500`에서 `303`으로 바뀌었으며, 검사한 Nginx 로그에서 가상 값이 발견되지 않았다. Google은 미설정 상태다.

```text
/login: 200
/api/auth/me: 401
/api/auth/social/google/callback: 500
/api/auth/social/naver/callback: 303
두 콜백의 경로와 상태가 접근 로그에 기록됨
가상 값 노출: 없음
```

## 14. 실제 네이버 로그인 확인

1. 새 시크릿 창에서 시연 HTTPS `/login`을 열고 점주 로그인 화면의 **네이버 로그인**을 선택한다.
2. 앱 등록자 또는 등록된 테스터 아이디로 네이버에서 인증한다. 첫 연결에서는 동의 화면에 `Stockflow - demo`가 표시되는지 확인하고, 연락처 이메일이 표시되면 제공에 동의한다. 이메일 제공 없이 돌아와 StockFlow 이메일 확인 화면이 열리면 확인 코드를 받아 가입을 마친다.
3. 같은 탭에서 StockFlow로 돌아온 뒤 **내 계정**이 열리고 계정 유형이 **점주**인지 확인한다. 오류가 발생하면 화면 문구만 남긴다. [소셜 로그인 계약](../api-design.md#get-apiauthsocialprovidercallback)
4. 성공 화면을 남길 때는 시연 IP와 계정 정보를 가리고, 콜백 주소와 요청 상세는 제외한다.

2026-12-08 기존 IPv4에서 네이버 로그인 후 **내 계정**으로 돌아왔고 계정 유형과 표시 이름이 **점주**로 표시됐다. 증빙 화면은 DuckDNS에서 다시 확인한 22절에 남겼다.

## 15. Google OAuth 프로젝트 생성 및 콜백 저장 확인

1. Google Cloud에서 `OAuth-Stockflow` 프로젝트를 만들고 선택한다. **Google Auth Platform → Branding(브랜딩) → 시작하기**에서 앱 이름 `StockFlow Demo`, 지원 이메일, 연락 이메일을 설정한다. 시연 계정으로 시험할 수 있도록 **외부(External)** 유형을 선택하고 앱을 테스트 상태로 둔다. [Google 동의 화면 설정](https://developers.google.com/workspace/guides/configure-oauth-consent)
2. DuckDNS에서 사용할 무료 서브도메인 이름을 확보한다. [DuckDNS 안내](https://www.duckdns.org/why.jsp)
3. **Google Auth Platform → Clients(클라이언트) → 클라이언트 만들기**에서 유형을 **웹 애플리케이션**, 이름을 `StockFlow Demo Web`으로 설정한다. **승인된 리디렉션 URI**에 확보한 호스트를 사용해 `https://<이름>.duckdns.org/api/auth/social/google/callback`을 추가한다. 백엔드가 콜백을 처리하므로 이 검사에서는 승인된 JavaScript 원본을 비운다. [Google OAuth 클라이언트 만들기](https://developers.google.com/workspace/guides/create-credentials)
4. 클라이언트를 만든 뒤 설정을 다시 열어 콜백 주소가 그대로 저장됐는지 확인한다. 캡처를 남기면 URI 행이나 오류 문구만 담는다. 프로젝트 ID, 계정 이메일, Client ID와 Client Secret은 가린다.

2026-12-09 Google 콘솔 캡처에서 `StockFlow Demo Web` 클라이언트 생성과 DuckDNS 콜백 URI 저장을 확인했다. 승인된 JavaScript 원본에도 같은 호스트가 추가되어 있었다. [Google 콜백 설정 캡처](../qa/infrastructure/issue-89/step-15-google-callback-saved.png)

## 16. DuckDNS를 시연 탄력적 IPv4에 연결

팀이 DuckDNS 도입에 동의했다. [팀 공유 안내문](issue-89-duckdns-team-notice.md) · [설계 결정](../decision-log.md#2026-12-09-aws-시연-주소에-duckdns-적용)

1. DuckDNS에 로그인해 Google 콘솔에 입력한 것과 같은 이름을 등록한다. 해당 항목의 IPv4에 EC2 탄력적 IPv4를 직접 입력하고 업데이트한다. 시연 서버에 IPv6를 사용하지 않으면 IPv6는 비워 둔다. [DuckDNS IPv4 설정](https://www.duckdns.org/spec.jsp)
2. 로컬 PowerShell에서 아래 블록 전체를 한 번에 실행한다. 호스트명은 `https://` 없이 입력하고, IPv4는 점으로 나뉜 주소만 입력한다.

   ```powershell
   & {
     $demoHost = (Read-Host 'DuckDNS 호스트명(https:// 제외)').Trim()
     if ($demoHost -notmatch '^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.duckdns\.org$') {
       throw 'DuckDNS 호스트명만 입력하세요. 예: example.duckdns.org'
     }

     $demoElasticIp = (Read-Host 'EC2 탄력적 IPv4(주소 숫자만)').Trim()
     [ipaddress]$parsedIp = $null
     if ($demoElasticIp -notmatch '^(?:[0-9]{1,3}\.){3}[0-9]{1,3}$' -or
         -not [ipaddress]::TryParse($demoElasticIp, [ref]$parsedIp) -or
         $demoElasticIp -ne $parsedIp.IPAddressToString) {
       throw 'IPv4 주소만 입력하세요. 예: 192.0.2.10'
     }

     $resolved = @(Resolve-DnsName -Name $demoHost -Type A -Server '1.1.1.1' -DnsOnly -ErrorAction Stop |
       Where-Object Type -eq A | Select-Object -ExpandProperty IPAddress)
     if ($resolved.Count -ne 1 -or $resolved[0] -ne $demoElasticIp) {
       throw 'DuckDNS 공개 A 레코드가 시연 탄력적 IPv4와 일치하지 않습니다.'
     }
     'DuckDNS A record: matches EC2 Elastic IPv4'
   }
   ```

최초 확인 시 공개 리졸버에서 호스트를 찾지 못했다. 이후 공개 A 레코드 한 건이 조회됐다. 작업자의 첫 비교에서는 호스트와 IPv4에 URI 스킴이 붙어 조회에 실패했고, 마지막 문구를 별도 실행해 성공처럼 표시됐다. 수정한 명령은 주소 형식을 먼저 확인하고 일치할 때만 성공 문구를 출력한다.

작업자가 공개 A 레코드와 EC2 탄력적 IPv4의 일치를 확인했다. [DuckDNS IPv4 업데이트 캡처](../qa/infrastructure/issue-89/step-16-duckdns-a-record.png)

```text
DuckDNS A record: matches EC2 Elastic IPv4
```

## 17. DuckDNS 호스트용 TLS 인증서 발급

시연 EC2 SSH에서 #83의 HTTP-01 검증 경로 `/var/www/acme`를 사용한다. Certbot의 시험 발급이 통과하면 새 인증서 이름 `stockflow-demo-domain`으로 실제 발급한다. 기존 IP 인증서와 Nginx 설정은 그대로 둔다. [Let’s Encrypt HTTP-01](https://letsencrypt.org/docs/challenge-types/#http-01-challenge) · [Certbot 명령 안내](https://eff-certbot.readthedocs.io/en/stable/man/certbot.html)

```bash
(
  set -euo pipefail
  read -r -p 'DuckDNS 호스트명(https:// 제외): ' demo_host
  [[ "$demo_host" =~ ^[a-z0-9-]+\.duckdns\.org$ ]]
  sudo /snap/bin/certbot certonly --dry-run --webroot -w /var/www/acme \
    -d "$demo_host" --cert-name stockflow-demo-domain
  sudo /snap/bin/certbot certonly --webroot -w /var/www/acme \
    -d "$demo_host" --cert-name stockflow-demo-domain
  sudo test -s /etc/letsencrypt/live/stockflow-demo-domain/fullchain.pem
  sudo test -s /etc/letsencrypt/live/stockflow-demo-domain/privkey.pem
  sudo openssl x509 -in /etc/letsencrypt/live/stockflow-demo-domain/fullchain.pem -noout -enddate
  echo 'DuckDNS TLS certificate: issued'
)
```

`DuckDNS TLS certificate: issued`와 만료일 `notAfter`를 남긴다. 시험 발급이 실패하면 오류 문구에서 호스트와 IP를 가린 뒤 기록한다. Nginx에 인증서를 연결하고 갱신을 검증하는 절차는 발급 결과를 확인한 뒤 진행한다.

### 17-A. HTTP-01 검증 요청의 `404` 재현

Let’s Encrypt가 시연 IPv4의 HTTP 서버에 도달했지만 DuckDNS 호스트명의 `/.well-known/acme-challenge/` 요청에 `404`가 반환됐다. 시험 발급이 실패해 실제 인증서 발급은 실행되지 않았다. [Nginx의 Host별 서버 선택](https://nginx.org/en/docs/http/request_processing.html)

시연 EC2 SSH에서 같은 임시 파일을 IP와 DuckDNS `Host` 헤더로 각각 요청한다. 요청은 로컬 Nginx의 포트 `80`으로 보내며 응답 코드와 본문 일치 여부만 출력한다. 임시 확인 파일은 끝나면 삭제한다.

```bash
(
  set -euo pipefail
  read -r -p 'DuckDNS 호스트명(https:// 제외): ' demo_host
  read -rs -p 'EC2 탄력적 IPv4(주소 숫자만): ' elastic_ip
  printf '\n'
  [[ "$demo_host" =~ ^[a-z0-9-]+\.duckdns\.org$ ]]
  [[ "$elastic_ip" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]]

  probe=$(sudo mktemp /var/www/acme/.well-known/acme-challenge/stockflow-probe.XXXXXXXX)
  trap 'sudo rm -f -- "$probe"' EXIT
  marker=stockflow-acme-ok
  printf '%s' "$marker" | sudo tee "$probe" >/dev/null
  sudo chmod 0644 "$probe"

  check_host() {
    local host=$1 label=$2 response status
    response=$(curl --silent --show-error --max-time 8 --noproxy '*' \
      -H "Host: $host" --write-out $'\n%{http_code}' \
      "http://127.0.0.1/.well-known/acme-challenge/${probe##*/}")
    status=${response##*$'\n'}
    if [[ "$response" == "$marker"$'\n200' ]]; then
      printf '%s: HTTP %s, body match\n' "$label" "$status"
    else
      printf '%s: HTTP %s, body differs\n' "$label" "$status"
    fi
  }

  check_host "$elastic_ip" 'EC2 IPv4 Host'
  check_host "$demo_host" 'DuckDNS Host'
)
```

같은 임시 파일에서 호스트 헤더만 바꿔 아래 응답을 확인했다. IP로는 검증 파일을 읽을 수 있어, DuckDNS 호스트가 같은 HTTP 검증 서버를 사용하도록 지정한다.

```text
EC2 IPv4 Host: HTTP 200, body match
DuckDNS Host: HTTP 404, body differs
```

### 17-B. HTTP ACME 서버에 DuckDNS 호스트 추가

1. 시연 EC2에서 다음 명령으로 Nginx가 읽는 ACME 경로가 어느 파일에 정의됐는지 확인한다.

   ```bash
   (
     set -o pipefail
     sudo nginx -T 2>&1 | awk '
       /^# configuration file / { file = $4; sub(/:$/, "", file) }
       $1 == "location" && /\/\.well-known\/acme-challenge\// { print file }
     '
   )
   ```

2. 출력이 `/etc/nginx/conf.d/stockflow-acme.conf` 한 줄이면 파일을 백업하고 편집한다. 다른 경로가 나오거나 여러 줄이면 어떤 서버가 기존 IP 요청을 처리하는지 먼저 확인한다.

   ```bash
   sudo cp -a -- /etc/nginx/conf.d/stockflow-acme.conf \
     "/etc/nginx/stockflow-acme.conf.before-duckdns.$(date -u +%Y%m%dT%H%M%SZ)" &&
     sudo nano /etc/nginx/conf.d/stockflow-acme.conf
   ```

3. `listen 80`과 `location ^~ /.well-known/acme-challenge/`가 있는 같은 `server {}` 블록의 `server_name`에 DuckDNS 이름을 추가한다. 기존 IP 뒤, 세미콜론 바로 앞에 공백 하나로 구분해 넣는다. ACME 경로, 일반 HTTP 응답, HTTPS 설정은 유지한다.

   ```nginx
   server_name <기존 IPv4> <DuckDNS 호스트명>;
   ```

4. `sudo nginx -t`의 성공과 서버 이름 충돌 경고가 없음을 확인한 뒤 `sudo systemctl reload nginx`를 실행한다. 17-A를 다시 실행해 두 호스트 모두 `HTTP 200, body match`가 나오는지 확인한다. DNS 호스트가 여전히 `404`이면 Certbot을 다시 실행하기 전에 실제 서버 블록을 점검한다.

재검사에서 Nginx가 두 호스트에 같은 검증 파일을 제공하는 것을 확인했다.

```text
EC2 IPv4 Host: HTTP 200, body match
DuckDNS Host: HTTP 200, body match
```

### 17-C. 인증서 발급 재시도

[17절의 Certbot 명령](#17-duckdns-호스트용-tls-인증서-발급)으로 다시 실행해 HTTP-01 시험과 실제 발급을 통과했다. 새 인증서 만료일은 2027-03-09 05:45:01 UTC다.

```text
notAfter=Mar  9 05:45:01 2027 GMT
DuckDNS TLS certificate: issued
```

## 18. DuckDNS HTTPS 서버 연결 및 두 주소 확인

1. EC2 SSH에서 기존 HTTPS 설정을 임시 파일로 복사한다. 이 복사본을 편집하는 동안 Nginx는 기존 설정을 사용한다. [Nginx의 호스트별 HTTPS 서버](https://nginx.org/en/docs/http/configuring_https_servers.html#name_based_https_servers)

   ```bash
   sudo install -m 0644 -- /etc/nginx/conf.d/stockflow-demo.conf /etc/nginx/stockflow-https-domain.pending &&
     sudo nano /etc/nginx/stockflow-https-domain.pending
   ```

2. 복사본의 `listen`은 `listen 443 ssl;`만 남긴다. 기존 IP 및 루프백 리스너는 원본 파일에 유지한다. 복사본의 `server_name`에 DuckDNS 호스트명 하나만 넣고 인증서 경로를 아래처럼 바꾼다. 프런트엔드 경로, API 프록시, 11절의 접근·콜백 로그 설정은 복사본에도 유지한다.

   ```nginx
   listen 443 ssl;
   server_name <DuckDNS 호스트명>;
   ssl_certificate /etc/letsencrypt/live/stockflow-demo-domain/fullchain.pem;
   ssl_certificate_key /etc/letsencrypt/live/stockflow-demo-domain/privkey.pem;
   ```

3. 새 설정을 설치하고 검사 후 다시 로드한다. 기존 IP 설정이 먼저 로드되도록 새 파일명은 `stockflow-https-domain.conf`로 둔다.

   ```bash
   sudo test ! -e /etc/nginx/conf.d/stockflow-https-domain.conf &&
     sudo install -m 0644 -- /etc/nginx/stockflow-https-domain.pending /etc/nginx/conf.d/stockflow-https-domain.conf &&
     sudo nginx -t && sudo systemctl reload nginx && sudo systemctl is-active nginx
   ```

   새 설정 검사나 재로드가 실패하면 새 파일만 `/etc/nginx/stockflow-https-domain.disabled`로 옮기고 `sudo nginx -t` 통과 후 다시 로드한다.

4. 로컬 PowerShell에서 두 주소에 TLS 검증을 유지한 채 상태를 조회한다. 각 입력에는 `https://`로 시작하는 주소만 넣고 끝에 슬래시를 붙이지 않는다.

   ```powershell
   $duckDnsOrigin = Read-Host 'DuckDNS HTTPS 주소'
   $ipOrigin = Read-Host '기존 IP HTTPS 주소'
   curl.exe -sS -o NUL -w 'DuckDNS /login: %{http_code}\n' "$duckDnsOrigin/login"
   curl.exe -sS -o NUL -w 'DuckDNS /api/auth/me: %{http_code}\n' "$duckDnsOrigin/api/auth/me"
   curl.exe -sS -o NUL -w 'IPv4 /login: %{http_code}\n' "$ipOrigin/login"
   curl.exe -sS -o NUL -w 'IPv4 /api/auth/me: %{http_code}\n' "$ipOrigin/api/auth/me"
   ```

외부 PC에서 TLS 검증을 유지한 상태로 두 주소의 `/login`은 `200`을 확인했다. 미인증 `/api/auth/me`는 DuckDNS에서 `502`, 기존 IP에서 `200`을 반환해 기대한 `401`과 달랐다.

```text
DuckDNS /login: 200
DuckDNS /api/auth/me: 502
IPv4 /login: 200
IPv4 /api/auth/me: 200
```

### 18-A. 백엔드와 두 HTTPS API 응답 비교

EC2 SSH에서 백엔드 컨테이너 상태, 직접 호출, 로컬 Nginx를 거친 두 HTTPS 요청을 비교한다. HTTPS는 호스트와 인증서 검증을 유지한다. 응답 본문과 인증 헤더는 출력하지 않는다.

```bash
(
  cd ~/stockflow-demo || exit 1
  read -r -p 'DuckDNS 호스트명(https:// 제외): ' demo_host
  read -rs -p 'EC2 탄력적 IPv4(주소 숫자만): ' elastic_ip
  printf '\n'
  [[ "$demo_host" =~ ^[a-z0-9-]+\.duckdns\.org$ && "$elastic_ip" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]] || exit 1

  sudo docker compose ps --all --format '{{.Service}}: {{.State}}' backend
  request=(curl --silent --max-time 8 --noproxy '*' --output /dev/null)
  "${request[@]}" --write-out 'Backend direct: %{http_code} %{content_type}\n' \
    http://127.0.0.1:8080/api/auth/me
  "${request[@]}" --connect-to '::127.0.0.1:' \
    --write-out 'DuckDNS HTTPS: %{http_code} %{content_type}\n' "https://$demo_host/api/auth/me"
  "${request[@]}" --connect-to '::127.0.0.1:' \
    --write-out 'IPv4 HTTPS: %{http_code} %{content_type}\n' "https://$elastic_ip/api/auth/me"
)
```

EC2에서 실행한 비교 결과는 다음과 같다. 백엔드가 중지되어 로컬 API에서 HTTP 응답을 받지 못했다. 두 HTTPS 주소의 API는 `502`로 일치했고, 앞서 외부 PC에서 본 IPv4 API의 `200`은 이 검사에서 재현되지 않았다.

```text
backend: exited
Backend direct: 000
DuckDNS HTTPS: 502 text/html
IPv4 HTTPS: 502 text/html
```

### 18-B. 기존 백엔드 컨테이너 시작

1. AWS 콘솔에서 시연 RDS가 `Available`인지 확인한다. 중지 상태라면 시작해 `Available`이 될 때까지 기다린다. 진행 중인 Demo deployment가 없는 상태에서 다음 명령을 실행한다. [시연 환경 복구 순서](aws-demo-operations.md#출근-직후--서비스-복구)
2. EC2 SSH에서 중지된 백엔드의 종료 코드와 OOM 여부를 남긴 뒤, Redis의 `PONG`을 확인하고 기존 백엔드 컨테이너를 시작한다. 이미지는 교체하지 않는다.

   ```bash
   (
     set -euo pipefail
     cd ~/stockflow-demo
     backend_id=$(sudo docker compose ps --all -q backend)
     sudo docker inspect --format 'Backend before start: {{.State.Status}}, exit={{.State.ExitCode}}, OOM={{.State.OOMKilled}}' "$backend_id"

     sudo docker compose start redis
     redis_status=$(sudo docker compose exec -T redis redis-cli PING)
     printf 'Redis: %s\n' "$redis_status"
     [[ "$redis_status" == PONG ]]

     sudo docker compose start backend
     for ((attempt = 0; attempt < 30; attempt++)); do
       status=$(curl --silent --noproxy '*' --max-time 2 --output /dev/null --write-out '%{http_code}' \
         http://127.0.0.1:8080/api/auth/me) || status=000
       if [[ "$status" == 401 ]]; then
         echo 'Backend direct: 401'
         exit 0
       fi
       sleep 2
     done
     printf 'Backend direct: %s (확인 실패)\n' "$status" >&2
     sudo docker compose ps --all --format '{{.Service}}: {{.State}}' backend
     exit 1
   )
   ```

3. 직접 요청이 `401`이면 18-A를 다시 실행해서 DuckDNS와 기존 IP의 미인증 API도 각각 `401`인지 확인한다. 직접 요청이 여전히 실패하면 종료 코드와 최종 상태로 기동 원인을 조사한다.

재확인 시 백엔드는 시작 명령을 실행하기 전에 이미 `running`이었다. Redis와 백엔드 응답을 확인했고, EC2에서 로컬 Nginx를 경유한 DuckDNS 및 기존 IPv4 요청도 동일한 API 응답을 반환했다. 앞선 중지 원인은 확인되지 않았다.

```text
Backend before start: running, exit=0, OOM=false
Redis: PONG
Backend direct: 401 application/json
DuckDNS HTTPS: 401 application/json
IPv4 HTTPS: 401 application/json
```

## 19. DuckDNS 인증서 갱신과 공개 HTTPS 확인

1. EC2 SSH에서 기존 갱신 훅과 타이머가 활성 상태인지 확인하고 새 인증서에 대해서만 모의 갱신을 실행한다. 성공한 모의 갱신에서는 기존 훅으로 Nginx 설정 검사와 재로드를 시험한다. 현재 인증서는 교체되지 않는다. [Certbot 갱신 옵션](https://eff-certbot.readthedocs.io/en/stable/man/certbot.html)

   ```bash
   sudo test -x /etc/letsencrypt/renewal-hooks/deploy/reload-stockflow-nginx &&
     systemctl is-active snap.certbot.renew.timer &&
     sudo /snap/bin/certbot renew --cert-name stockflow-demo-domain --dry-run --run-deploy-hooks &&
     systemctl is-active nginx
   ```

2. 외부 PC에서 [18절의 HTTPS 확인 명령](#18-duckdns-https-서버-연결-및-두-주소-확인)을 다시 실행한다. 두 주소에서 각각 `/login 200`과 미인증 `/api/auth/me 401`을 확인한다.

외부 PC에서 TLS 검증을 유지한 상태로 두 주소의 공개 응답을 확인했다.

```text
DuckDNS /login: 200
DuckDNS /api/auth/me: 401
IPv4 /login: 200
IPv4 /api/auth/me: 401
```

작업자가 Certbot 타이머, DuckDNS 인증서의 모의 갱신, Nginx 동작을 확인했다. 갱신 증빙은 사용자 확인으로 기록한다.

## 20. 기존 네이버 앱에 DuckDNS 콜백 추가

네이버 개발자센터의 **Stockflow - demo → API 설정 → PC 웹**에서 작업자가 서비스 URL 입력란 한 개를 확인했다. 기존 앱에 DuckDNS 콜백을 추가할 수 있으면 먼저 저장한다. 네이버는 PC 웹의 콜백 URL을 최대 다섯 개 등록할 수 있다. [네이버 PC 웹 설정 안내](https://developers.naver.com/docs/common/openapiguide/appregister.md#pc-%EC%9B%B9)

| 항목 | 전환 후 값 |
| --- | --- |
| 서비스 URL | `https://<시연 호스트>` |
| 네이버 로그인 Callback URL | `https://<시연 호스트>/api/auth/social/naver/callback` |

작업자가 콜백을 별도로 추가할 수 있다고 확인했다. 기존 IP 콜백과 서비스 URL을 유지한 채 DuckDNS 콜백을 저장하고, 설정을 다시 열어 새 값이 남아 있는지 확인한다.

서비스 URL은 EC2의 `APP_ORIGIN`을 DuckDNS로 변경하는 작업과 같은 시간대에 교체한다. 백엔드는 `APP_ORIGIN`을 기준으로 Google·네이버 콜백을 생성한다. 전환 후 DuckDNS를 기준으로 실제 로그인 복귀를 확인한다. 문제가 생기면 서비스 URL과 `APP_ORIGIN`을 기존 IP로 함께 복구한다.

## 21. DuckDNS 주소로 백엔드 설정 전환

1. 네이버 콜백 목록에서 DuckDNS 주소가 저장됐는지 확인한다. Google의 `StockFlow Demo Web` 클라이언트 ID와 보안 비밀번호를 준비한다. 시연 이용자와 실행 중인 Demo deployment가 없는 시간에 진행한다.
2. EC2 SSH에서 기존 환경 파일을 백업하고 편집한다. 세 키는 각각 한 번만 정의하며 값에 따옴표를 붙이지 않는다.

   ```bash
   cd ~/stockflow-demo &&
     backup="backend.env.before-duckdns.$(date -u +%Y%m%dT%H%M%SZ)" &&
     sudo install -m 0600 -- backend.env "$backup" &&
     printf 'Backup file: %s\n' "$backup" &&
     sudo nano backend.env
   ```

   ```dotenv
   APP_ORIGIN=https://<시연 호스트>
   GOOGLE_CLIENT_ID=<StockFlow Demo Web의 Client ID>
   GOOGLE_CLIENT_SECRET=<StockFlow Demo Web의 Client Secret>
   ```

3. 네이버 PC 웹의 **서비스 URL**을 DuckDNS HTTPS 주소로 교체하고 저장한다. 설정을 다시 열어 새 서비스 URL과 DuckDNS 콜백을 확인한 뒤, [04절](#04-현재-배포-이미지로-백엔드-재생성) 명령을 같은 이미지 override로 실행한다.
4. 기존 이미지 유지와 `401`을 확인한 뒤 실행 중인 컨테이너의 설정 상태를 점검한다.

   ```bash
   read -r -p 'DuckDNS 호스트명(https:// 제외): ' demo_host &&
     cd ~/stockflow-demo && sudo docker compose exec -T backend sh -c '
       if [ "${APP_ORIGIN:-}" = "https://$1" ] &&
          [ -n "${GOOGLE_CLIENT_ID:-}" ] && [ -n "${GOOGLE_CLIENT_SECRET:-}" ]; then
         echo "DuckDNS origin and Google client: set"
       else
         echo "DuckDNS origin or Google client: check required" >&2
         exit 1
       fi
     ' sh "$demo_host"
   ```

   성공하면 이미지 유지, `/api/auth/me: 401`, `DuckDNS origin and Google client: set`만 기록한다. 네이버 저장이나 백엔드 반영에 실패하면 백업한 환경 파일을 복구하고 네이버 서비스 URL을 기존 IP로 되돌린다. 백엔드를 이미 재생성했다면 [#84 백엔드 재생성 절차](issue-84-aws-demo-cicd.md#recreate-backend)의 같은 override를 사용해 `up`에 `--force-recreate`를 추가하고 `401`을 확인한다. 실제 Google·네이버 로그인과 CI/CD 주소 전환은 확인 대기다.

기존 이미지로 백엔드 컨테이너가 재생성됐고, 누락 여부만 확인하는 점검에서 실행 중인 설정을 확인했다.

```text
재생성 전 이미지 일치
백엔드 재생성 완료, 이미지 동일
/api/auth/me: 401
DuckDNS origin and Google client: set
```

## 22. DuckDNS에서 Google·네이버 실제 로그인 확인

1. EC2에서 [12절의 가상 콜백 검사](#12-가상-콜백으로-로그-확인)를 다시 실행한다. 이번에는 DuckDNS 호스트명을 넣는다. 유효한 시작 쿠키가 없는 두 콜백은 `303`이 예상된다. `가상 값 노출: 없음`을 확인한 후 실제 로그인을 시험한다.
2. 새 시크릿 창에서 DuckDNS `/login`을 열고 **Google 로그인**을 선택한다. Google 시연 계정으로 인증하고 같은 탭으로 돌아왔을 때 **내 계정**에서 **점주**가 표시되는지 확인한다. [Google 테스트 계정 설정](https://developers.google.com/workspace/guides/configure-oauth-consent)
3. 기존 시크릿 창을 모두 닫고 새 시크릿 창에서 같은 주소의 **네이버 로그인**을 시험한다. 앱 등록자 또는 등록된 테스터로 인증한 뒤 동일한 완료 화면을 확인한다.
4. 각 완료 화면은 `docs/qa/infrastructure/issue-89/step-22a-google-login-completed.png`와 `step-22b-naver-login-completed.png`에 저장한다. 화면의 이름과 계정 식별 정보는 가린다. 로그인 오류는 공급자명과 표시 문구를 남긴다. 콜백 URL의 쿼리, 요청 헤더, 쿠키 및 토큰은 캡처 범위에서 제외한다.

DuckDNS에서 가상 콜백을 재검사했다. 두 콜백의 경로와 상태가 접근 로그에 남았고, 검사한 로그에서 가상 값은 발견되지 않았다. 이 검사는 백엔드가 정상 응답하는 상황에서 수행했다.

```text
/login: 200
/api/auth/me: 401
/api/auth/social/google/callback: 303
/api/auth/social/naver/callback: 303
두 콜백의 경로와 상태가 접근 로그에 기록됨
가상 값 노출: 없음
```

Google·네이버 로그인 후 각각 **내 계정** 화면의 점주 역할을 확인했다. [DuckDNS Google 로그인 완료](../qa/infrastructure/issue-89/step-22a-google-login-completed.png) · [DuckDNS 네이버 로그인 완료](../qa/infrastructure/issue-89/step-22b-naver-login-completed.png)

## 23. GitHub Actions의 시연 HTTPS 주소 전환

GitHub 저장소의 **Settings → Secrets and variables → Actions → Repository secrets**에서 기존 `DEMO_HTTPS_ORIGIN`을 편집한다. 값은 `https://<시연 호스트>`로 바꾼다. 경로와 끝 슬래시는 붙이지 않는다. 저장 후 목록에서 해당 시크릿의 업데이트를 확인한다. [GitHub Actions 저장소 시크릿](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets#creating-secrets-for-a-repository)

작업자가 `DEMO_HTTPS_ORIGIN` 업데이트를 완료했다. 새 주소를 사용하는 워크플로 실행은 아래 단계에서 검증한다.

## 24. DuckDNS 주소에서 시연 배포 워크플로 검증

2026-12-09 시연 배포 대상 `fe9680b8c206590a789a19df3ba4269846aab426`로 주소 전환을 검증했다. [Foundation CI](https://github.com/heebaek200/stockflow/actions/runs/48261617454) · [Demo deployment](https://github.com/heebaek200/stockflow/actions/runs/48266774740)

1. 시연 환경이 실행 중이고 사용 중인 조원이 없는 시간에 [Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)에서 **Run workflow**를 연다.
2. 브랜치는 `main`, `commit`은 Foundation CI를 통과한 배포 대상 전체 SHA, `mode`는 `deploy`로 설정하고 실행한다.
3. **Verify Foundation CI**, **Deploy and check the demo environment**와 그 안의 **Verify public HTTPS from the runner** 단계 성공을 확인한다. 이 단계는 `/login`, 미인증 `/api/auth/me`, 프런트엔드 JS·CSS를 확인한다. 전체 실행 URL 또는 `step-24-duckdns-deploy-success.png`를 남긴다.

실패하면 실행 URL과 실패한 단계 이름을 확인한다. 공개 HTTPS 단계만 실패하면 신규 배포가 EC2에 남았을 수 있으므로 실행 Summary의 상태와 복구 경로를 확인한다. [#84 수동 복구](issue-84-aws-demo-cicd.md#manual-recovery)

Foundation CI 확인, 산출물 빌드와 ECR 게시, EC2 전환이 모두 성공했다. GitHub Runner에서 첫 공개 HTTPS 검사로 `/login 200`, 미인증 `/api/auth/me 401`, JavaScript·CSS `200`을 확인했다. [공개 HTTPS 검증 잡](https://github.com/heebaek200/stockflow/actions/runs/48266774740/job/148174980497)

## 25. 배포 후 인증과 점포 조회 회귀 확인

1. DuckDNS `/login`에서 기존 이메일 점주 계정으로 로그인한다. Network의 **Preserve log**를 켜고 `GET /api/auth/me`와 점포 목록 화면 `/stores`의 `GET /api/stores`가 각각 `200`인지 확인한다. 점포를 생성하지 않은 계정은 빈 목록이 정상이다.
2. 이메일 로그인과 별개로 새 시크릿 세션에서 Google·네이버 로그인으로 각각 진입해 점주 화면까지 복귀하는지 확인한다. `fe9680b8c206590a789a19df3ba4269846aab426` 배포 이후의 인증 결과를 기록한다.
3. 상태 요약이나 `step-25-auth-regression.png`를 남긴다. 이름·이메일·계정 식별 정보는 가리고 요청 상세와 OAuth 콜백 주소는 제외한다.

2026-12-09 작업자가 아래 배포 후 확인 결과를 보고했다.

```text
이메일 로그인 성공 / 계정 조회 200 / 점포 목록 200 / Google 성공 / 네이버 성공
```

## 26. 최종 시연 주소에서 가입 메일과 신규 가입 확인

작업자가 최종 DuckDNS 주소에서 가입 메일을 수신해 이메일 인증과 신규 점주 가입을 완료했다. 캡처에서 시연 사이트의 가입 완료 화면을 확인했다. [DuckDNS 점주 가입 완료](../qa/infrastructure/issue-89/step-26-duckdns-email-signup-completed.png)

## 트러블슈팅 요약

| 증상 | 원인과 조치 | 확인 결과 |
| --- | --- | --- |
| 가입 메일 발송을 시작할 수 없음 | SMTP가 루프백과 테스트 주소를 사용했다. 시연 발신 계정의 SMTP 설정을 주입하고 같은 이미지로 백엔드를 재생성했다. | 메일 수신과 신규 가입 완료. [최종 주소 기준 검증](#26-최종-시연-주소에서-가입-메일과-신규-가입-확인) |
| 공개 IPv4에서 Google OAuth 콜백 등록 제한 | Google은 공개 IP를 웹 OAuth 콜백 호스트로 허용하지 않는다. 무료 DuckDNS 서브도메인을 기존 탄력적 IP에 연결하고 도메인 TLS와 두 공급자의 콜백을 맞췄다. | Google·네이버 실제 로그인, 배포 후 인증·점포 조회 및 공개 HTTPS 검사 성공. [실제 로그인](#22-duckdns에서-google네이버-실제-로그인-확인) |
| 가상 콜백 `500` 및 기본 접근 로그의 쿼리 노출 가능성 | 당시 실행 중인 컨테이너에 OAuth 공급자가 등록되지 않았다. 환경 파일을 반영해 재생성하고, Nginx에 쿼리를 제외하는 로그 형식과 콜백 전용 오류 로그 설정을 적용했다. | 두 콜백 `303`, 정상 백엔드 상태의 검사 로그에서 가상 값 미검출. 장애 유발 OAuth 로그 검사는 미수행. [가상 콜백 검사](#12-가상-콜백으로-로그-확인) |
| Let’s Encrypt HTTP-01 검증 `404` | 같은 검증 파일에 IPv4 `Host`는 `200`, DuckDNS는 `404`였다. 기존 ACME 서버의 `server_name`에 DuckDNS를 추가했다. | 두 호스트 `200` 및 본문 일치, 시험 발급과 실제 발급 성공. [HTTP-01 재현](#17-a-http-01-검증-요청의-404-재현) |
| 로그인 화면 `200`이지만 API `502` | EC2에서 직접 비교한 시점에 백엔드가 중지돼 있었다. RDS·Redis·백엔드 순으로 상태를 확인했다. 기존 IPv4의 최초 API `200`은 재현되지 않았고 백엔드 중지 원인은 미확인이다. | 재확인 시 백엔드는 실행 중이었으며 직접 호출과 양쪽 HTTPS API가 `401`을 반환했다. [백엔드 상태 비교](#18-a-백엔드와-두-https-api-응답-비교) |

테스트 결제 회귀는 미수행이다. 시연 DB의 마지막 기록은 PortOne `expand`·`verify` 완료 및 `contract` 미실행이다. [PortOne 전환 상태](issue-83-aws-demo-first-deploy.md)
