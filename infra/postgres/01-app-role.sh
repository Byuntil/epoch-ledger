#!/bin/sh
# 애플리케이션 실행 계정을 만든다. 마이그레이션 계정으로 DB를 처음 구성할 때 한 번 실행한다.
# postgres 공식 이미지는 /docker-entrypoint-initdb.d에 둔 이 파일을 최초 기동 때 실행한다.
# 테이블 권한은 V3 마이그레이션이 부여하므로 Flyway보다 먼저 실행해야 한다.
set -eu
: "${EPOCH_APP_PASSWORD:?EPOCH_APP_PASSWORD가 필요하다}"

# 비밀번호를 명령행 인자로 넘기면 프로세스 목록에 보인다.
psql -v ON_ERROR_STOP=1 \
    --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv password EPOCH_APP_PASSWORD
CREATE ROLE epoch_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS
    PASSWORD :'password';
SQL
