-- S02 스파이크 전용(테스트 클래스패스에만 존재). M1-2에서 실제 스키마가 생기면 제거한다.
-- 외래 키 때문에 JPA 신청이 flush되기 전에는 JDBC 전표를 넣을 수 없다.
CREATE TABLE spike_stake (
    id         bigint PRIMARY KEY,
    amount_wei numeric(38, 0) NOT NULL CHECK (amount_wei > 0)
);
CREATE TABLE spike_journal (
    stake_id   bigint PRIMARY KEY REFERENCES spike_stake (id),
    amount_wei numeric(38, 0) NOT NULL CHECK (amount_wei > 0)
);
CREATE TABLE spike_job (
    stake_id bigint PRIMARY KEY REFERENCES spike_stake (id)
);
