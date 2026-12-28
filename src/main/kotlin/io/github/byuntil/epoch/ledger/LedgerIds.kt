package io.github.byuntil.epoch.ledger

@JvmInline
value class AccountId(val value: Long) {
    init {
        require(value > 0) { "AccountId는 0보다 커야 한다: $value" }
    }
}

@JvmInline
value class JournalId(val value: Long) {
    init {
        require(value > 0) { "JournalId는 0보다 커야 한다: $value" }
    }
}

@JvmInline
value class JournalGroupId(val value: Long) {
    init {
        require(value > 0) { "JournalGroupId는 0보다 커야 한다: $value" }
    }
}
