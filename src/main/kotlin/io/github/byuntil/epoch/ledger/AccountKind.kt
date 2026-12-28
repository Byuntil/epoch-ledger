package io.github.byuntil.epoch.ledger

enum class Side { DEBIT, CREDIT }

/** 계정 종류별 정상 방향과 소유자. DB의 ck_account_normal_side, ck_account_owner와 같은 규칙이다. */
enum class AccountKind(val normalSide: Side, val ownedByMember: Boolean, val ownedByPool: Boolean) {
    ASSET_WALLET(Side.DEBIT, ownedByMember = false, ownedByPool = false),
    ASSET_IN_TRANSIT(Side.DEBIT, ownedByMember = false, ownedByPool = true),
    ASSET_VALIDATOR(Side.DEBIT, ownedByMember = false, ownedByPool = true),
    EXPENSE_LOSS(Side.DEBIT, ownedByMember = false, ownedByPool = false),
    LIABILITY_AVAILABLE(Side.CREDIT, ownedByMember = true, ownedByPool = false),
    LIABILITY_RESERVED(Side.CREDIT, ownedByMember = true, ownedByPool = false),
    LIABILITY_HELD(Side.CREDIT, ownedByMember = true, ownedByPool = true),
    LIABILITY_REWARD_CLAIM(Side.CREDIT, ownedByMember = true, ownedByPool = true),
    LIABILITY_UNDISTRIBUTED(Side.CREDIT, ownedByMember = false, ownedByPool = true),
    LIABILITY_QUARANTINE_POOL(Side.CREDIT, ownedByMember = false, ownedByPool = true),
    LIABILITY_QUARANTINE_HOUSE(Side.CREDIT, ownedByMember = false, ownedByPool = false),
    EQUITY_CAPITAL(Side.CREDIT, ownedByMember = false, ownedByPool = false),
    REVENUE_FEE(Side.CREDIT, ownedByMember = false, ownedByPool = false),
}
