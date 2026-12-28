package io.github.byuntil.epoch.ledger.replay

import org.springframework.jdbc.core.simple.JdbcClient

/** 첫 조회가 끝난 뒤 [afterFirstRead]를 한 번 실행한다. */
open class HookedReplayReader(private val jdbc: JdbcClient) : ReplayReader(jdbc) {
    private var afterFirstRead: (() -> Unit)? = null
    private var transactionMode: String? = null

    open fun runAfterFirstRead(action: () -> Unit) {
        afterFirstRead = action
    }

    open fun observedTransactionMode(): String? = transactionMode

    override fun journalTotals(): Map<Long, JournalTotals> {
        transactionMode = jdbc.sql(
            "SELECT current_setting('transaction_isolation') || ', read only ' || current_setting('transaction_read_only')",
        ).query(String::class.java).single()
        return super.journalTotals().also {
            afterFirstRead?.let { action ->
                afterFirstRead = null
                action()
            }
        }
    }
}
