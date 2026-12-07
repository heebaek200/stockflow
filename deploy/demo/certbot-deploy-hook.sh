#!/bin/sh
# 성공적으로 갱신한 인증서를 Nginx가 읽도록 설정을 검사하고 다시 로드한다.
set -eu
/usr/sbin/nginx -t
/usr/bin/systemctl reload nginx
