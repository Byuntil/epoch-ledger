-- 실행 계정 epoch_app은 infra/postgres/01-app-role.sh가 먼저 만든다. 없으면 이 마이그레이션은 실패한다.

-- REV_EARN은 EARN의 반대 분개에만, REVERSAL은 나머지 일반 전표의 반대 분개에 쓴다.
ALTER TABLE journal
    DROP CONSTRAINT ck_journal_kind,
    ADD CONSTRAINT ck_journal_kind CHECK (kind IN (
        'GRANT', 'CAPITAL', 'HOLD', 'UNHOLD', 'RESERVE', 'UNRESERVE', 'SEND', 'CREDIT', 'REWARD', 'LOSS',
        'QUARANTINE', 'RECLASSIFY', 'FEE', 'EARN', 'REV_EARN', 'ADJ_EARN', 'WITHDRAW', 'RELEASE', 'ADJ_RELEASE',
        'REVERSAL'
    )),
    ADD CONSTRAINT ck_journal_reversal_kind
        CHECK ((kind IN ('REVERSAL', 'REV_EARN')) = (reversal_of IS NOT NULL));

-- 묶음을 구분하는 번호다. 롤백된 번호는 비므로 연속성으로 누락을 판정하지 않는다.
CREATE SEQUENCE journal_group_id_seq AS bigint;
-- 이미 있는 전표의 번호를 다시 발급하지 않는다.
SELECT setval('journal_group_id_seq', max(group_id)) FROM journal HAVING max(group_id) IS NOT NULL;

-- 전표와 계정은 추가만 한다. balance의 UPDATE는 SELECT ... FOR UPDATE에도 필요하다.
GRANT SELECT, INSERT ON account, journal TO epoch_app;
GRANT SELECT, INSERT, UPDATE ON balance TO epoch_app;
GRANT SELECT ON member, pool TO epoch_app;
GRANT USAGE ON SEQUENCE journal_group_id_seq TO epoch_app;
