package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.AdminDatabase
import io.github.byuntil.epoch.AppRoleTestConfiguration
import io.github.byuntil.epoch.ledger.replay.HookedReplayReader
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.annotation.Transactional

@TestConfiguration(proxyBeanMethods = false)
@Import(AppRoleTestConfiguration::class)
class LedgerTestConfiguration {
    @Bean
    @Primary
    fun hookedLedgerRepository(jdbc: JdbcClient) = HookedLedgerRepository(jdbc)

    @Bean
    @Primary
    fun hookedReplayReader(jdbc: JdbcClient) = HookedReplayReader(jdbc)

    @Bean
    fun callerTransaction() = CallerTransaction()

    @Bean
    fun ledgerFixture(admin: AdminDatabase) = LedgerFixture(admin)
}

enum class HookPoint { BEFORE_ZERO_BALANCE, BEFORE_JOURNAL, AFTER_JOURNAL }

/** 저장소의 정해진 지점에서 실패하거나 멈추게 한다. 훅은 등록한 스레드에서만 동작한다. */
open class HookedLedgerRepository(jdbc: JdbcClient) : LedgerRepository(jdbc) {
    private val hook = ThreadLocal<(HookPoint) -> Unit>()

    open fun <T> withHook(action: (HookPoint) -> Unit, block: () -> T): T {
        hook.set(action)
        try {
            return block()
        } finally {
            hook.remove()
        }
    }

    override fun insertZeroBalance(accountId: AccountId) {
        fire(HookPoint.BEFORE_ZERO_BALANCE)
        super.insertZeroBalance(accountId)
    }

    override fun insertJournal(journal: NewJournal): Journal? {
        fire(HookPoint.BEFORE_JOURNAL)
        return super.insertJournal(journal)?.also { fire(HookPoint.AFTER_JOURNAL) }
    }

    private fun fire(point: HookPoint) {
        hook.get()?.invoke(point)
    }
}

/** 원장을 호출하는 상위 업무 트랜잭션. 앱 전체 롤백 정책은 M2에서 정하므로 rollbackFor를 직접 선언한다. */
open class CallerTransaction {
    @Transactional(rollbackFor = [Exception::class])
    open fun <T> run(block: () -> T): T = block()
}

class InjectedRuntimeFailure : RuntimeException("injected runtime failure")

/** Java의 검사 예외에 해당한다. */
class InjectedCheckedFailure : Exception("injected checked failure")
