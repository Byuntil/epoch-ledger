-- 금액은 최소 단위 정수(ETH는 wei)다. numeric(38, 0)은 1.5를 2로 반올림해 저장하므로 스케일을 정하지 않는다.
-- 10^38은 double precision으로 계산되어 경계값 비교가 틀어지므로 numeric 상수 1e38을 쓴다.
CREATE DOMAIN money_wei AS numeric
    CONSTRAINT ck_money_wei CHECK (VALUE >= 0 AND VALUE < 1e38 AND VALUE = trunc(VALUE));

CREATE DOMAIN signed_money_wei AS numeric
    CONSTRAINT ck_signed_money_wei CHECK (VALUE > -1e38 AND VALUE < 1e38 AND VALUE = trunc(VALUE));

CREATE TABLE member (
    id         bigint GENERATED ALWAYS AS IDENTITY,
    subject    text        NOT NULL,
    role       text        NOT NULL,
    status     text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_member PRIMARY KEY (id),
    CONSTRAINT uq_member_subject UNIQUE (subject)
);

CREATE TABLE pool (
    id          bigint GENERATED ALWAYS AS IDENTITY,
    network     text        NOT NULL,
    phase       text        NOT NULL,
    capacity    money_wei   NOT NULL,
    collected   money_wei   NOT NULL,
    closes_at   timestamptz NOT NULL,
    sealed_at   timestamptz,
    policy      text        NOT NULL,
    event_key   text,
    hold_reason text,
    version     bigint      NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_pool PRIMARY KEY (id),
    -- account의 복합 외래키가 참조한다. 풀 계정과 풀의 네트워크가 같음을 DB가 보장한다.
    CONSTRAINT uq_pool_id_network UNIQUE (id, network),
    CONSTRAINT ck_pool_network CHECK (network IN ('SIM', 'HOODI')),
    CONSTRAINT ck_pool_phase CHECK (phase IN (
        'OPEN', 'SEALED', 'ACTIVATING', 'ACTIVE', 'EXIT_REQUESTED', 'EXITED', 'RETURNABLE', 'CLOSED',
        'EXPIRING', 'EXPIRED'
    )),
    -- 풀 하나는 32 ETH 검증인 하나에 대응한다.
    CONSTRAINT ck_pool_capacity CHECK (capacity = 32000000000000000000),
    CONSTRAINT ck_pool_collected CHECK (collected <= capacity)
);

CREATE INDEX ix_pool_phase_closes_at ON pool (phase, closes_at, id);

CREATE TABLE account (
    id          bigint GENERATED ALWAYS AS IDENTITY,
    network     text        NOT NULL,
    asset       text        NOT NULL,
    kind        text        NOT NULL,
    normal_side text        NOT NULL,
    member_id   bigint,
    pool_id     bigint,
    owner_key   text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_account PRIMARY KEY (id),
    CONSTRAINT uq_account_owner UNIQUE (network, asset, kind, owner_key),
    -- journal의 복합 외래키가 참조한다. 전표와 계정의 네트워크·자산이 같음을 DB가 보장한다.
    CONSTRAINT uq_account_id_network_asset UNIQUE (id, network, asset),
    CONSTRAINT fk_account_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT fk_account_pool FOREIGN KEY (pool_id, network) REFERENCES pool (id, network),
    CONSTRAINT ck_account_network CHECK (network IN ('SIM', 'HOODI')),
    CONSTRAINT ck_account_asset CHECK (asset IN ('ETH', 'KRW')),
    CONSTRAINT ck_account_kind CHECK (kind IN (
        'ASSET_WALLET', 'ASSET_IN_TRANSIT', 'ASSET_VALIDATOR', 'EXPENSE_LOSS',
        'LIABILITY_AVAILABLE', 'LIABILITY_RESERVED', 'LIABILITY_HELD', 'LIABILITY_REWARD_CLAIM',
        'LIABILITY_UNDISTRIBUTED', 'LIABILITY_QUARANTINE_POOL', 'LIABILITY_QUARANTINE_HOUSE',
        'EQUITY_CAPITAL', 'REVENUE_FEE'
    )),
    CONSTRAINT ck_account_normal_side CHECK (
        normal_side = CASE
            WHEN kind IN ('ASSET_WALLET', 'ASSET_IN_TRANSIT', 'ASSET_VALIDATOR', 'EXPENSE_LOSS') THEN 'DEBIT'
            ELSE 'CREDIT'
        END
    ),
    -- CHECK는 결과가 NULL이면 통과한다. 소유자 누락을 막으려면 NULL 여부를 먼저 검사해야 한다.
    CONSTRAINT ck_account_owner CHECK (
        CASE
            WHEN kind IN ('ASSET_WALLET', 'EXPENSE_LOSS', 'LIABILITY_QUARANTINE_HOUSE', 'EQUITY_CAPITAL', 'REVENUE_FEE')
                THEN member_id IS NULL AND pool_id IS NULL AND owner_key = 'HOUSE'
            WHEN kind IN ('LIABILITY_AVAILABLE', 'LIABILITY_RESERVED')
                THEN member_id IS NOT NULL AND pool_id IS NULL AND owner_key = 'USER:' || member_id::text
            WHEN kind IN ('ASSET_IN_TRANSIT', 'ASSET_VALIDATOR', 'LIABILITY_UNDISTRIBUTED', 'LIABILITY_QUARANTINE_POOL')
                THEN member_id IS NULL AND pool_id IS NOT NULL AND owner_key = 'POOL:' || pool_id::text
            WHEN kind IN ('LIABILITY_HELD', 'LIABILITY_REWARD_CLAIM')
                THEN member_id IS NOT NULL AND pool_id IS NOT NULL
                    AND owner_key = 'POOL:' || pool_id::text || ':USER:' || member_id::text
            ELSE false
        END
    )
);

CREATE INDEX ix_account_member_network ON account (member_id, network);

CREATE TABLE balance (
    account_id bigint      NOT NULL,
    amount     money_wei   NOT NULL,
    version    bigint      NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_balance PRIMARY KEY (account_id),
    CONSTRAINT fk_balance_account FOREIGN KEY (account_id) REFERENCES account (id)
) WITH (fillfactor = 70);

-- 한 행이 차변과 대변을 함께 가지므로 한쪽만 저장될 수 없다.
CREATE TABLE journal (
    id           bigint GENERATED ALWAYS AS IDENTITY,
    network      text        NOT NULL,
    asset        text        NOT NULL,
    business_key text        NOT NULL,
    group_id     bigint      NOT NULL,
    kind         text        NOT NULL,
    debit_id     bigint      NOT NULL,
    credit_id    bigint      NOT NULL,
    amount       money_wei   NOT NULL,
    occurred_at  timestamptz NOT NULL,
    posted_at    timestamptz NOT NULL DEFAULT now(),
    reversal_of  bigint,
    source_ref   text        NOT NULL,
    CONSTRAINT pk_journal PRIMARY KEY (id),
    CONSTRAINT uq_journal_business_key UNIQUE (network, business_key),
    CONSTRAINT fk_journal_debit_account
        FOREIGN KEY (debit_id, network, asset) REFERENCES account (id, network, asset),
    CONSTRAINT fk_journal_credit_account
        FOREIGN KEY (credit_id, network, asset) REFERENCES account (id, network, asset),
    CONSTRAINT fk_journal_reversal_of FOREIGN KEY (reversal_of) REFERENCES journal (id),
    CONSTRAINT ck_journal_kind CHECK (kind IN (
        'GRANT', 'CAPITAL', 'HOLD', 'UNHOLD', 'RESERVE', 'UNRESERVE', 'SEND', 'CREDIT', 'REWARD', 'LOSS',
        'QUARANTINE', 'RECLASSIFY', 'FEE', 'EARN', 'REV_EARN', 'ADJ_EARN', 'WITHDRAW', 'RELEASE', 'ADJ_RELEASE'
    )),
    CONSTRAINT ck_journal_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_journal_distinct_accounts CHECK (debit_id <> credit_id),
    CONSTRAINT ck_journal_not_self_reversal CHECK (reversal_of IS NULL OR reversal_of <> id)
);

CREATE UNIQUE INDEX uq_journal_reversal_of ON journal (reversal_of) WHERE reversal_of IS NOT NULL;
CREATE INDEX ix_journal_debit_posted ON journal (debit_id, posted_at, id);
CREATE INDEX ix_journal_credit_posted ON journal (credit_id, posted_at, id);
CREATE INDEX ix_journal_group ON journal (group_id);

CREATE TABLE risk_budget (
    network                     text        NOT NULL,
    capital                     money_wei   NOT NULL,
    loss                        money_wei   NOT NULL,
    held                        boolean     NOT NULL,
    wallet_unconfirmed_count    bigint      NOT NULL,
    latest_network_recon_status text        NOT NULL,
    gate_version                bigint      NOT NULL DEFAULT 0,
    version                     bigint      NOT NULL DEFAULT 0,
    created_at                  timestamptz NOT NULL DEFAULT now(),
    updated_at                  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_risk_budget PRIMARY KEY (network),
    CONSTRAINT ck_risk_budget_network CHECK (network IN ('SIM', 'HOODI')),
    CONSTRAINT ck_risk_budget_wallet_unconfirmed_count CHECK (wallet_unconfirmed_count >= 0),
    CONSTRAINT ck_risk_budget_recon_status CHECK (latest_network_recon_status IN ('PASS', 'FAIL', 'UNKNOWN'))
);

-- audit_id(M1-4), run_id(M4), discrepancy_id(M5)의 외래키는 대상 테이블을 만드는 마이그레이션에서 추가한다.
-- 세 외래키가 모두 생기기 전에는 운영 코드가 settlement_adjustment와 adjustment_item에 쓰지 않는다.
CREATE TABLE settlement_adjustment (
    id                   bigint GENERATED ALWAYS AS IDENTITY,
    pool_id              bigint      NOT NULL,
    day                  date        NOT NULL,
    run_id               bigint      NOT NULL,
    discrepancy_id       bigint,
    expected_run_version bigint      NOT NULL,
    release_status       text        NOT NULL,
    reason               text        NOT NULL,
    status               text        NOT NULL,
    actor                text        NOT NULL,
    audit_id             bigint      NOT NULL,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_settlement_adjustment PRIMARY KEY (id),
    CONSTRAINT fk_settlement_adjustment_pool FOREIGN KEY (pool_id) REFERENCES pool (id),
    CONSTRAINT ck_settlement_adjustment_expected_run_version CHECK (expected_run_version >= 0),
    CONSTRAINT ck_settlement_adjustment_release_status
        CHECK (release_status IN ('NOT_NEEDED', 'PENDING_RECON', 'RELEASED', 'HOLD'))
);

CREATE UNIQUE INDEX uq_settlement_adjustment_discrepancy
    ON settlement_adjustment (discrepancy_id) WHERE discrepancy_id IS NOT NULL;

CREATE TABLE adjustment_item (
    adjustment_id       bigint           NOT NULL,
    member_id           bigint           NOT NULL,
    delta_amount        signed_money_wei NOT NULL,
    reversal_journal_id bigint,
    new_journal_id      bigint,
    created_at          timestamptz      NOT NULL DEFAULT now(),
    CONSTRAINT pk_adjustment_item PRIMARY KEY (adjustment_id, member_id),
    CONSTRAINT fk_adjustment_item_adjustment FOREIGN KEY (adjustment_id) REFERENCES settlement_adjustment (id),
    CONSTRAINT fk_adjustment_item_member FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT fk_adjustment_item_reversal_journal FOREIGN KEY (reversal_journal_id) REFERENCES journal (id),
    CONSTRAINT fk_adjustment_item_new_journal FOREIGN KEY (new_journal_id) REFERENCES journal (id),
    CONSTRAINT ck_adjustment_item_delta_nonzero CHECK (delta_amount <> 0),
    -- 한쪽이 NULL이면 비교 결과도 NULL이라 통과한다. 둘 다 있을 때만 서로 달라야 한다.
    CONSTRAINT ck_adjustment_item_distinct_journals CHECK (reversal_journal_id <> new_journal_id)
);

CREATE UNIQUE INDEX uq_adjustment_item_reversal_journal
    ON adjustment_item (reversal_journal_id) WHERE reversal_journal_id IS NOT NULL;
CREATE UNIQUE INDEX uq_adjustment_item_new_journal
    ON adjustment_item (new_journal_id) WHERE new_journal_id IS NOT NULL;
