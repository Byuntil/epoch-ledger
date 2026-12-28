package io.github.byuntil.epoch.ledger

// DB의 ck_journal_kind와 같은 값이다. REV_EARN과 REVERSAL은 반대 분개에만 쓴다.
enum class JournalKind {
    GRANT,
    CAPITAL,
    HOLD,
    UNHOLD,
    RESERVE,
    UNRESERVE,
    SEND,
    CREDIT,
    REWARD,
    LOSS,
    QUARANTINE,
    RECLASSIFY,
    FEE,
    EARN,
    ADJ_EARN,
    WITHDRAW,
    RELEASE,
    ADJ_RELEASE,
    REV_EARN,
    REVERSAL,
}
